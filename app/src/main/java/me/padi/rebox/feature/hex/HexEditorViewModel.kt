package me.padi.rebox.feature.hex

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class HexEditorViewModel(private val repository: HexFileRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(HexEditorUiState())
    val uiState: StateFlow<HexEditorUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<HexEdit>()
    private val redoStack = ArrayDeque<HexEdit>()
    private val loadingPages = mutableSetOf<Triple<String, Long, Long>>()
    private val fileMutex = Mutex()
    private var clipboardBytes = ByteArray(0)
    private var searchPattern: ByteArray? = null
    private var searchJob: Job? = null
    private var openJob: Job? = null
    private var openGeneration = 0L

    fun open(uri: Uri) {
        openJob?.cancel()
        val generation = ++openGeneration
        openJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, message = null) }
            repository.open(uri)
                .onSuccess { document ->
                    if (generation != openGeneration) return@onSuccess
                    undoStack.clear()
                    redoStack.clear()
                    clipboardBytes = ByteArray(0)
                    searchPattern = null
                    _uiState.value = HexEditorUiState(document = document)
                }
                .onFailure { error ->
                    if (generation != openGeneration) return@onFailure
                    _uiState.update {
                        it.copy(isLoading = false, error = error.message ?: "无法读取文件")
                    }
                }
        }
    }

    fun reset() {
        val uri = _uiState.value.document?.uri
        openGeneration++
        openJob?.cancel()
        searchJob?.cancel()
        loadingPages.clear()
        undoStack.clear()
        redoStack.clear()
        clipboardBytes = ByteArray(0)
        searchPattern = null
        _uiState.value = HexEditorUiState()
        if (uri != null) viewModelScope.launch { repository.close(uri) }
    }

    fun ensurePages(firstPage: Long, lastPage: Long) {
        val document = _uiState.value.document ?: return
        val revision = document.revision
        val first = firstPage.coerceAtLeast(0L)
        val last = lastPage.coerceAtLeast(first)
        for (page in first..last) {
            if (document.pageByteCount(page) <= 0) continue
            val key = Triple(document.uri.toString(), revision, page)
            if (document.loadedPages.containsKey(page) || !loadingPages.add(key)) continue
            viewModelScope.launch {
                try {
                    repository.readPage(document.uri, page)
                        .onSuccess { bytes -> addLoadedPage(document.uri, revision, page, bytes) }
                        .onFailure { error ->
                            if (_uiState.value.document?.uri == document.uri) {
                                _uiState.update { it.copy(error = error.message ?: "无法读取文件分页") }
                            }
                        }
                } finally {
                    loadingPages.remove(key)
                }
            }
        }
    }

    fun selectByte(offset: Long, side: CursorSide) {
        val document = _uiState.value.document ?: return
        if (offset !in 0 until document.size || document.byteAt(offset) == null) return
        _uiState.update { state ->
            if (state.selectionMode) {
                val anchor = state.selectionAnchor ?: offset
                state.copy(
                    selectedOffset = offset,
                    cursorSide = side,
                    selectionAnchor = anchor,
                    selectionEnd = offset
                )
            } else {
                state.copy(
                    selectedOffset = offset,
                    cursorSide = side,
                    selectionAnchor = null,
                    selectionEnd = null
                )
            }
        }
    }

    fun beginSelection(offset: Long) {
        val document = _uiState.value.document ?: return
        if (offset !in 0 until document.size || document.byteAt(offset) == null) return
        _uiState.update {
            it.copy(
                selectionMode = true,
                selectedOffset = offset,
                selectionAnchor = offset,
                selectionEnd = offset
            )
        }
    }

    fun toggleSelectionMode() {
        _uiState.update { state ->
            val enabling = !state.selectionMode
            state.copy(
                selectionMode = enabling,
                selectionAnchor = if (enabling) state.selectedOffset else null,
                selectionEnd = if (enabling) state.selectedOffset else null
            )
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectionMode = false, selectionAnchor = null, selectionEnd = null) }
    }

    fun copySelection() {
        val state = _uiState.value
        val document = state.document ?: return
        val range = state.selectedRange
        val start = range?.first ?: state.selectedOffset ?: return
        val endExclusive = (range?.last ?: start) + 1
        val length = endExclusive - start
        if (length > MAX_CLIPBOARD_BYTES) {
            _uiState.update { it.copy(error = "选中范围过大，暂不支持复制到内存") }
            return
        }
        viewModelScope.launch {
            repository.readRange(document.uri, start, length.toInt())
                .onSuccess { bytes ->
                    clipboardBytes = bytes
                    _uiState.update {
                        it.copy(clipboardByteCount = bytes.size, message = "已复制 ${bytes.size} 个字节")
                    }
                }
                .onFailure { error -> _uiState.update { it.copy(error = error.message ?: "复制失败") } }
        }
    }

    fun pasteClipboard() {
        if (clipboardBytes.isEmpty()) return
        val state = _uiState.value
        val document = state.document ?: return
        val range = state.selectedRange
        val start = range?.first ?: state.selectedOffset ?: return
        val endExclusive = (range?.last ?: (start - 1)) + 1
        replaceRange(
            document = document,
            start = start,
            endExclusive = endExclusive,
            replacement = clipboardBytes.copyOf(),
            selectedOffset = start,
            message = "已粘贴 ${clipboardBytes.size} 个字节"
        )
    }

    fun deleteSelection() {
        val state = _uiState.value
        val document = state.document ?: return
        val range = state.selectedRange
        val start = range?.first ?: state.selectedOffset ?: return
        val end = range?.last ?: start
        val nextOffset = if (document.size - (end - start + 1) <= 0L) null else start
        replaceRange(
            document = document,
            start = start,
            endExclusive = end + 1,
            replacement = ByteArray(0),
            selectedOffset = nextOffset,
            message = "已删除 ${end - start + 1} 个字节"
        )
    }

    fun insertBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val state = _uiState.value
        val document = state.document ?: return
        val start = state.selectedRange?.first
            ?: state.selectedOffset?.let { offset ->
                if (state.cursorSide == CursorSide.AFTER) offset + 1 else offset
            }
            ?: return
        replaceRange(
            document = document,
            start = start,
            endExclusive = start,
            replacement = bytes,
            selectedOffset = start,
            message = "已插入 ${bytes.size} 个字节"
        )
    }

    fun insertBytesFromText(input: String) {
        val bytes = parseHexBytes(input)
        if (bytes == null) {
            _uiState.update { it.copy(error = "请输入偶数位十六进制字符") }
        } else {
            insertBytes(bytes)
        }
    }

    fun search(mode: SearchMode, input: String) {
        val pattern = parseSearchBytes(mode, input) ?: run {
            _uiState.update { it.copy(error = "搜索内容格式无效") }
            return
        }
        if (pattern.isEmpty()) return
        searchPattern = pattern.copyOf()
        _uiState.update { it.copy(searchQuery = SearchQuery(mode, input.trim())) }
        searchNext()
    }

    fun searchNext() {
        val document = _uiState.value.document ?: return
        val pattern = searchPattern ?: run {
            _uiState.update { it.copy(error = "请先输入搜索内容") }
            return
        }
        val current = _uiState.value.selectedOffset
        val start = current?.let { (it + maxOf(1, pattern.size).toLong()).coerceAtMost(document.size) } ?: 0L
        startSearch(document, pattern, start, forward = true)
    }

    fun searchPrevious() {
        val document = _uiState.value.document ?: return
        val pattern = searchPattern ?: run {
            _uiState.update { it.copy(error = "请先输入搜索内容") }
            return
        }
        val current = _uiState.value.selectedOffset
        val start = current?.minus(1) ?: document.size - pattern.size
        startSearch(document, pattern, start, forward = false)
    }

    private fun startSearch(document: HexDocument, pattern: ByteArray, start: Long, forward: Boolean) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val first = repository.search(document.uri, pattern, start, forward).getOrNull()
            val result = first ?: repository.search(
                document.uri,
                pattern,
                if (forward) 0L else document.size - pattern.size,
                forward
            ).getOrNull()
            if (_uiState.value.document?.uri == document.uri) selectSearchResult(result, pattern)
        }
    }

    fun jumpTo(offset: Long) {
        val document = _uiState.value.document ?: return
        if (offset !in 0 until document.size) {
            _uiState.update { it.copy(error = "偏移超出文件范围") }
            return
        }
        _uiState.update {
            it.copy(
                selectedOffset = offset,
                selectionMode = false,
                selectionAnchor = null,
                selectionEnd = null,
                cursorSide = CursorSide.BEFORE,
                jumpOffset = offset,
                jumpRequestId = it.jumpRequestId + 1
            )
        }
    }

    fun jumpToText(input: String) {
        val text = input.trim()
        val value = if (text.startsWith("0x", ignoreCase = true)) {
            text.substring(2).toLongOrNull(16)
        } else {
            text.toLongOrNull(10)
        }
        if (value == null || value < 0L) {
            _uiState.update { it.copy(error = "请输入有效的文件偏移") }
        } else {
            jumpTo(value)
        }
    }

    fun consumeJump() {
        _uiState.update { it.copy(jumpOffset = null) }
    }

    fun inputNibble(nibble: Char) {
        val state = _uiState.value
        val offset = state.selectedOffset ?: return
        val document = state.document ?: return
        val current = document.byteAt(offset) ?: return
        val value = Character.digit(nibble, 16)
        if (value < 0) return
        val updatedValue = if (state.cursorSide == CursorSide.BEFORE) {
            (value shl 4) or (current and 0x0F)
        } else {
            (current and 0xF0) or value
        }
        editByte(offset, updatedValue)
        if (state.cursorSide == CursorSide.AFTER) {
            val nextOffset = (offset + 1).takeIf { it < document.size }
            _uiState.update { it.copy(selectedOffset = nextOffset, cursorSide = CursorSide.BEFORE) }
        } else {
            _uiState.update { it.copy(cursorSide = CursorSide.AFTER) }
        }
    }

    fun editByte(offset: Long, value: Int) {
        val document = _uiState.value.document ?: return
        val before = document.byteAt(offset) ?: return
        val after = value.toByte()
        if (before.toByte() == after) return
        viewModelScope.launch {
            fileMutex.withLock {
                repository.replaceRange(document.uri, offset, offset + 1, byteArrayOf(after))
                    .onSuccess {
                        undoStack.addLast(HexEdit.ByteChange(offset, before.toByte(), after))
                        redoStack.clear()
                        markDirty(document.uri)
                        ensurePages(document.pageIndex(offset), document.pageIndex(offset))
                    }
                    .onFailure { error -> _uiState.update { it.copy(error = error.message ?: "编辑失败") } }
            }
        }
    }

    fun undo() {
        val edit = undoStack.removeLastOrNull() as? HexEdit.ByteChange ?: return
        val document = _uiState.value.document ?: return
        viewModelScope.launch {
            fileMutex.withLock {
                repository.replaceRange(document.uri, edit.offset, edit.offset + 1, byteArrayOf(edit.before))
                    .onSuccess {
                        redoStack.addLast(edit)
                        markDirty(document.uri)
                        ensurePages(document.pageIndex(edit.offset), document.pageIndex(edit.offset))
                    }
                    .onFailure { error ->
                        undoStack.addLast(edit)
                        _uiState.update { state -> state.copy(error = error.message ?: "撤销失败") }
                    }
            }
        }
    }

    fun redo() {
        val edit = redoStack.removeLastOrNull() as? HexEdit.ByteChange ?: return
        val document = _uiState.value.document ?: return
        viewModelScope.launch {
            fileMutex.withLock {
                repository.replaceRange(document.uri, edit.offset, edit.offset + 1, byteArrayOf(edit.after))
                    .onSuccess {
                        undoStack.addLast(edit)
                        markDirty(document.uri)
                        ensurePages(document.pageIndex(edit.offset), document.pageIndex(edit.offset))
                    }
                    .onFailure { error ->
                        redoStack.addLast(edit)
                        _uiState.update { state -> state.copy(error = error.message ?: "重做失败") }
                    }
            }
        }
    }

    fun save() {
        val document = _uiState.value.document ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            repository.save(document.uri)
                .onSuccess {
                    _uiState.update {
                        it.copy(isSaving = false, document = document.copy(isDirty = false), message = "文件已保存")
                    }
                }
                .onFailure { error -> _uiState.update { it.copy(isSaving = false, error = error.message ?: "保存失败") } }
        }
    }

    fun saveAs(uri: Uri) {
        val document = _uiState.value.document ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            repository.saveAs(document.uri, uri)
                .onSuccess {
                    val name = repository.displayName(uri)
                        ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
                        ?: document.name
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            document = document.copy(uri = uri, name = name, loadedPages = emptyMap(), isDirty = false),
                            message = "文件已另存为"
                        )
                    }
                }
                .onFailure { error -> _uiState.update { it.copy(isSaving = false, error = error.message ?: "保存失败") } }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null, error = null) }
    }

    private fun replaceRange(
        document: HexDocument,
        start: Long,
        endExclusive: Long,
        replacement: ByteArray,
        selectedOffset: Long?,
        message: String
    ) {
        viewModelScope.launch {
            fileMutex.withLock {
                repository.replaceRange(document.uri, start, endExclusive, replacement)
                    .onSuccess { newSize ->
                        val validOffset = selectedOffset?.takeIf { it < newSize }
                        _uiState.update { state ->
                            state.copy(
                                document = state.document?.copy(
                                    size = newSize,
                                    loadedPages = emptyMap(),
                                    isDirty = true,
                                    revision = (state.document?.revision ?: 0L) + 1L
                                ),
                                selectedOffset = validOffset,
                                selectionMode = false,
                                selectionAnchor = null,
                                selectionEnd = null,
                                cursorSide = CursorSide.BEFORE,
                                message = message
                            )
                        }
                        if (validOffset != null) ensurePages(validOffset / HexDocument.PAGE_SIZE, validOffset / HexDocument.PAGE_SIZE)
                    }
                    .onFailure { error -> _uiState.update { it.copy(error = error.message ?: "编辑失败") } }
            }
        }
    }

    private fun markDirty(uri: Uri) {
        _uiState.update { state ->
            val document = state.document ?: return@update state
            if (document.uri != uri) state else state.copy(
                document = document.copy(
                    loadedPages = emptyMap(),
                    isDirty = true,
                    revision = document.revision + 1L
                ),
                undoDepth = undoStack.size,
                redoDepth = redoStack.size
            )
        }
    }

    private fun addLoadedPage(uri: Uri, revision: Long, pageIndex: Long, bytes: ByteArray) {
        _uiState.update { state ->
            val document = state.document ?: return@update state
            if (document.uri != uri || document.revision != revision) return@update state
            val pages = LinkedHashMap(document.loadedPages)
            pages[pageIndex] = bytes
            while (pages.size > HexDocument.MAX_CACHED_PAGES) pages.remove(pages.keys.first())
            state.copy(document = document.copy(loadedPages = pages))
        }
    }

    private fun selectSearchResult(index: Long?, pattern: ByteArray) {
        if (index == null) {
            _uiState.update { it.copy(message = "没有找到匹配字节") }
            return
        }
        _uiState.update {
            it.copy(
                selectedOffset = index,
                selectionMode = true,
                selectionAnchor = index,
                selectionEnd = index + pattern.size - 1,
                cursorSide = CursorSide.BEFORE,
                jumpOffset = index,
                jumpRequestId = it.jumpRequestId + 1,
                message = "找到匹配字节"
            )
        }
    }

    private fun parseHexBytes(input: String): ByteArray? {
        val cleaned = input.replace(Regex("[\\s,;:_-]+"), "")
        if (cleaned.isEmpty() || cleaned.length % 2 != 0 || cleaned.length / 2 > MAX_SEARCH_PATTERN_BYTES) return null
        val result = ByteArray(cleaned.length / 2)
        for (index in result.indices) {
            val high = Character.digit(cleaned[index * 2], 16)
            val low = Character.digit(cleaned[index * 2 + 1], 16)
            if (high < 0 || low < 0) return null
            result[index] = ((high shl 4) or low).toByte()
        }
        return result
    }

    private fun parseSearchBytes(mode: SearchMode, input: String): ByteArray? {
        return when (mode) {
            SearchMode.HEX -> parseHexBytes(input)
            SearchMode.UTF8 -> input.toByteArray(Charsets.UTF_8).takeIf { it.isNotEmpty() }
            SearchMode.BINARY -> parseNumericBytes(input, 2, 8)
            SearchMode.OCTAL -> parseNumericBytes(input, 8, 3)
            SearchMode.DECIMAL -> parseNumericBytes(input, 10, 3)
        }
    }

    private fun parseNumericBytes(input: String, radix: Int, groupSize: Int): ByteArray? {
        val normalized = input.trim()
        if (normalized.isEmpty()) return null
        val tokens = if (normalized.any { it.isWhitespace() || it == ',' || it == ';' }) {
            normalized.split(Regex("[\\s,;]+"))
        } else if (radix == 2 && normalized.length % groupSize == 0) {
            normalized.chunked(groupSize)
        } else {
            listOf(normalized)
        }
        val values = tokens.map { token ->
            val clean = token.removePrefix("0b").removePrefix("0o").removePrefix("0d")
            clean.toIntOrNull(radix)?.takeIf { it in 0..255 }
        }
        if (values.any { it == null } || values.isEmpty()) return null
        return ByteArray(values.size) { index -> values[index]!!.toByte() }
    }

    private companion object {
        const val MAX_CLIPBOARD_BYTES = 1024L * 1024L
        const val MAX_SEARCH_PATTERN_BYTES = 1024 * 1024
    }
}

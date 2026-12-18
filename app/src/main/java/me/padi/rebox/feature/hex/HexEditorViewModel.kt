package me.padi.rebox.feature.hex

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class HexEditorViewModel(private val repository: HexFileRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(HexEditorUiState())
    val uiState: StateFlow<HexEditorUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<HexEdit>()
    private val redoStack = ArrayDeque<HexEdit>()
    private var clipboardBytes: ByteArray = ByteArray(0)
    private var searchPattern: ByteArray? = null

    fun open(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, message = null) }
            repository.open(uri)
                .onSuccess { document ->
                    undoStack.clear()
                    redoStack.clear()
                    clipboardBytes = ByteArray(0)
                    searchPattern = null
                    _uiState.value = HexEditorUiState(document = document)
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(isLoading = false, error = error.message ?: "无法读取文件")
                    }
                }
        }
    }

    fun selectByte(offset: Int, side: CursorSide) {
        val document = _uiState.value.document ?: return
        if (offset !in document.bytes.indices) return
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

    fun beginSelection(offset: Int) {
        val document = _uiState.value.document ?: return
        if (offset !in document.bytes.indices) return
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
        val document = _uiState.value.document ?: return
        val range = _uiState.value.selectedRange
        val start = range?.first ?: _uiState.value.selectedOffset ?: return
        val end = range?.last ?: start
        clipboardBytes = document.bytes.copyOfRange(start, end + 1)
        _uiState.update { it.copy(clipboardByteCount = clipboardBytes.size, message = "已复制 ${clipboardBytes.size} 个字节") }
    }

    fun pasteClipboard() {
        if (clipboardBytes.isEmpty()) return
        val state = _uiState.value
        val document = state.document ?: return
        val range = state.selectedRange
        val start = range?.first ?: state.selectedOffset ?: return
        val endExclusive = (range?.last ?: (start - 1)) + 1
        val result = ByteArray(document.bytes.size - (endExclusive - start) + clipboardBytes.size)
        document.bytes.copyInto(result, 0, 0, start)
        clipboardBytes.copyInto(result, start)
        document.bytes.copyInto(result, start + clipboardBytes.size, endExclusive, document.bytes.size)
        replaceBytes(result)
        _uiState.update {
            it.copy(
                selectedOffset = start,
                selectionMode = false,
                selectionAnchor = null,
                selectionEnd = null,
                cursorSide = CursorSide.BEFORE,
                message = "已粘贴 ${clipboardBytes.size} 个字节"
            )
        }
    }

    fun deleteSelection() {
        val state = _uiState.value
        val document = state.document ?: return
        val range = state.selectedRange
        val start = range?.first ?: state.selectedOffset ?: return
        val end = range?.last ?: start
        val result = ByteArray(document.bytes.size - (end - start + 1))
        document.bytes.copyInto(result, 0, 0, start)
        document.bytes.copyInto(result, start, end + 1, document.bytes.size)
        replaceBytes(result)
        val nextOffset = if (result.isEmpty()) null else start.coerceAtMost(result.lastIndex)
        _uiState.update {
            it.copy(
                selectedOffset = nextOffset,
                selectionMode = false,
                selectionAnchor = null,
                selectionEnd = null,
                cursorSide = CursorSide.BEFORE,
                message = "已删除 ${end - start + 1} 个字节"
            )
        }
    }

    fun insertBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val document = _uiState.value.document ?: return
        val state = _uiState.value
        val start = state.selectedRange?.first
            ?: state.selectedOffset?.let { offset ->
                if (state.cursorSide == CursorSide.AFTER) offset + 1 else offset
            }
            ?: return
        val result = ByteArray(document.bytes.size + bytes.size)
        document.bytes.copyInto(result, 0, 0, start)
        bytes.copyInto(result, start)
        document.bytes.copyInto(result, start + bytes.size, start, document.bytes.size)
        replaceBytes(result)
        _uiState.update {
            it.copy(
                selectedOffset = start,
                selectionMode = false,
                selectionAnchor = null,
                selectionEnd = null,
                cursorSide = CursorSide.BEFORE,
                message = "已插入 ${bytes.size} 个字节"
            )
        }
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
        val startAt = current?.let { it + maxOf(1, pattern.size) } ?: 0
        val index = findBytes(document.bytes, pattern, startAt)
            .takeIf { it >= 0 }
            ?: findBytes(document.bytes, pattern, 0)
        selectSearchResult(index, pattern)
    }

    fun searchPrevious() {
        val document = _uiState.value.document ?: return
        val pattern = searchPattern ?: run {
            _uiState.update { it.copy(error = "请先输入搜索内容") }
            return
        }
        val current = _uiState.value.selectedOffset
        val startAt = current?.minus(1) ?: document.bytes.lastIndex
        val index = findBytesBackward(document.bytes, pattern, startAt)
            .takeIf { it >= 0 }
            ?: findBytesBackward(document.bytes, pattern, document.bytes.lastIndex)
        selectSearchResult(index, pattern)
    }

    fun jumpTo(offset: Int) {
        val document = _uiState.value.document ?: return
        if (offset !in document.bytes.indices) {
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
        if (value == null || value !in 0..Int.MAX_VALUE.toLong()) {
            _uiState.update { it.copy(error = "请输入有效的文件偏移") }
        } else {
            jumpTo(value.toInt())
        }
    }

    fun consumeJump() {
        _uiState.update { it.copy(jumpOffset = null) }
    }

    fun inputNibble(nibble: Char) {
        val state = _uiState.value
        val offset = state.selectedOffset ?: return
        val document = state.document ?: return
        val value = Character.digit(nibble, 16)
        if (value < 0) return
        val current = document.bytes[offset].toInt() and 0xFF
        val updatedValue = if (state.cursorSide == CursorSide.BEFORE) {
            (value shl 4) or (current and 0x0F)
        } else {
            (current and 0xF0) or value
        }
        editByte(offset, updatedValue)
        if (state.cursorSide == CursorSide.AFTER) {
            val nextOffset = (offset + 1).coerceAtMost(document.bytes.lastIndex)
            _uiState.update { it.copy(selectedOffset = nextOffset, cursorSide = CursorSide.BEFORE) }
        } else {
            _uiState.update { it.copy(cursorSide = CursorSide.AFTER) }
        }
    }

    fun editByte(offset: Int, value: Int) {
        val document = _uiState.value.document ?: return
        if (offset !in document.bytes.indices) return
        val nextValue = value.toByte()
        val before = document.bytes[offset]
        if (before == nextValue) return
        val updated = document.bytes.copyOf()
        updated[offset] = nextValue
        undoStack.addLast(HexEdit.ByteChange(offset, before, nextValue))
        redoStack.clear()
        updateDocumentBytes(updated)
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val edit = undoStack.removeLast()
        val document = _uiState.value.document ?: return
        val updated = when (edit) {
            is HexEdit.ByteChange -> document.bytes.copyOf().also { it[edit.offset] = edit.before }
            is HexEdit.Replace -> edit.before.copyOf()
        }
        redoStack.addLast(edit)
        updateDocumentBytes(updated)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val edit = redoStack.removeLast()
        val document = _uiState.value.document ?: return
        val updated = when (edit) {
            is HexEdit.ByteChange -> document.bytes.copyOf().also { it[edit.offset] = edit.after }
            is HexEdit.Replace -> edit.after.copyOf()
        }
        undoStack.addLast(edit)
        updateDocumentBytes(updated)
    }

    fun save() {
        val document = _uiState.value.document ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            repository.save(document.uri, document.bytes)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            document = document.copy(originalBytes = document.bytes.copyOf()),
                            message = "文件已保存"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { it.copy(isSaving = false, error = error.message ?: "保存失败") }
                }
        }
    }

    fun saveAs(uri: Uri) {
        val document = _uiState.value.document ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            repository.saveAs(uri, document.bytes)
                .onSuccess {
                    val name = repository.displayName(uri)
                        ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
                        ?: document.name
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            document = document.copy(uri = uri, name = name, originalBytes = document.bytes.copyOf()),
                            message = "文件已另存为"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { it.copy(isSaving = false, error = error.message ?: "保存失败") }
                }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null, error = null) }
    }

    private fun updateDocumentBytes(bytes: ByteArray) {
        _uiState.update { state ->
            state.copy(
                document = state.document?.copy(bytes = bytes),
                undoDepth = undoStack.size,
                redoDepth = redoStack.size
            )
        }
    }

    private fun replaceBytes(bytes: ByteArray) {
        val document = _uiState.value.document ?: return
        undoStack.addLast(HexEdit.Replace(document.bytes.copyOf(), bytes.copyOf()))
        redoStack.clear()
        updateDocumentBytes(bytes)
    }

    private fun parseHexBytes(input: String): ByteArray? {
        val cleaned = input.replace(Regex("[\\s,;:_-]+"), "")
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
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

    private fun selectSearchResult(index: Int, pattern: ByteArray) {
        if (index < 0) {
            _uiState.update { it.copy(message = "没有找到匹配字节") }
            return
        }
        _uiState.update {
            it.copy(
                selectedOffset = index,
                selectionMode = true,
                selectionAnchor = index,
                selectionEnd = index + pattern.lastIndex,
                cursorSide = CursorSide.BEFORE,
                jumpOffset = index,
                jumpRequestId = it.jumpRequestId + 1,
                message = "找到匹配字节"
            )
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

    private fun findBytes(bytes: ByteArray, pattern: ByteArray, start: Int): Int {
        if (pattern.size > bytes.size) return -1
        val first = start.coerceAtLeast(0)
        for (offset in first..(bytes.size - pattern.size)) {
            if (bytes.regionMatches(offset, pattern, 0, pattern.size)) return offset
        }
        return -1
    }

    private fun findBytesBackward(bytes: ByteArray, pattern: ByteArray, start: Int): Int {
        if (pattern.size > bytes.size) return -1
        val last = minOf(start, bytes.size - pattern.size)
        if (last < 0) return -1
        for (offset in last downTo 0) {
            if (bytes.regionMatches(offset, pattern, 0, pattern.size)) return offset
        }
        return -1
    }
}

private fun ByteArray.regionMatches(
    offset: Int,
    other: ByteArray,
    otherOffset: Int,
    length: Int
): Boolean {
    for (index in 0 until length) {
        if (this[offset + index] != other[otherOffset + index]) return false
    }
    return true
}

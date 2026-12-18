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

    private val undoStack = ArrayDeque<ByteEdit>()
    private val redoStack = ArrayDeque<ByteEdit>()

    fun open(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, message = null) }
            repository.open(uri)
                .onSuccess { document ->
                    undoStack.clear()
                    redoStack.clear()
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
        undoStack.addLast(ByteEdit(offset, before, nextValue))
        redoStack.clear()
        updateDocumentBytes(updated)
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val edit = undoStack.removeLast()
        val document = _uiState.value.document ?: return
        val updated = document.bytes.copyOf()
        updated[edit.offset] = edit.before
        redoStack.addLast(edit)
        updateDocumentBytes(updated)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val edit = redoStack.removeLast()
        val document = _uiState.value.document ?: return
        val updated = document.bytes.copyOf()
        updated[edit.offset] = edit.after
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
}

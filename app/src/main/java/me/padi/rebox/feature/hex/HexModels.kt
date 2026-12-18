package me.padi.rebox.feature.hex

import android.net.Uri

data class HexDocument(
    val uri: Uri,
    val name: String,
    val bytes: ByteArray,
    val originalBytes: ByteArray
) {
    val isDirty: Boolean
        get() = !bytes.contentEquals(originalBytes)
}

enum class CursorSide {
    BEFORE,
    AFTER
}

data class ByteEdit(val offset: Int, val before: Byte, val after: Byte)

data class HexEditorUiState(
    val document: HexDocument? = null,
    val selectedOffset: Int? = null,
    val cursorSide: CursorSide = CursorSide.BEFORE,
    val selectionAnchor: Int? = null,
    val selectionEnd: Int? = null,
    val selectionMode: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val undoDepth: Int = 0,
    val redoDepth: Int = 0
) {
    val selectedRange: IntRange?
        get() {
            val start = selectionAnchor ?: return null
            val end = selectionEnd ?: return null
            return minOf(start, end)..maxOf(start, end)
        }
}

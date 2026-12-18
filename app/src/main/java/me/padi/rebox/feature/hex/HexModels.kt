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

enum class SearchMode {
    HEX,
    BINARY,
    OCTAL,
    DECIMAL,
    UTF8
}

data class SearchQuery(
    val mode: SearchMode,
    val input: String
)

sealed interface HexEdit {
    data class ByteChange(val offset: Int, val before: Byte, val after: Byte) : HexEdit
    data class Replace(val before: ByteArray, val after: ByteArray) : HexEdit
}

data class HexEditorUiState(
    val document: HexDocument? = null,
    val selectedOffset: Int? = null,
    val cursorSide: CursorSide = CursorSide.BEFORE,
    val selectionAnchor: Int? = null,
    val selectionEnd: Int? = null,
    val selectionMode: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val clipboardByteCount: Int = 0,
    val searchQuery: SearchQuery? = null,
    val jumpOffset: Int? = null,
    val jumpRequestId: Int = 0,
    val message: String? = null,
    val error: String? = null,
    val undoDepth: Int = 0,
    val redoDepth: Int = 0
) {
    val hasSearchQuery: Boolean
        get() = searchQuery != null

    val selectedRange: IntRange?
        get() {
            val start = selectionAnchor ?: return null
            val end = selectionEnd ?: return null
            return minOf(start, end)..maxOf(start, end)
        }
}

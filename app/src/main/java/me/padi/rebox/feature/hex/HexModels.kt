package me.padi.rebox.feature.hex

import android.net.Uri

data class HexDocument(
    val uri: Uri,
    val name: String,
    val size: Long,
    val loadedPages: Map<Long, ByteArray> = emptyMap(),
    val isDirty: Boolean = false,
    val revision: Long = 0L
) {
    fun pageIndex(offset: Long): Long = offset / PAGE_SIZE

    fun byteAt(offset: Long): Int? {
        if (offset !in 0 until size) return null
        val page = loadedPages[pageIndex(offset)] ?: return null
        val index = (offset % PAGE_SIZE).toInt()
        return page.getOrNull(index)?.toInt()?.and(0xFF)
    }

    fun pageByteCount(pageIndex: Long): Int {
        val start = pageIndex * PAGE_SIZE
        return (size - start).coerceIn(0L, PAGE_SIZE).toInt()
    }

    companion object {
        const val PAGE_SIZE = 64L * 1024L
        const val MAX_CACHED_PAGES = 64
    }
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
    data class ByteChange(val offset: Long, val before: Byte, val after: Byte) : HexEdit
}

data class HexEditorUiState(
    val document: HexDocument? = null,
    val selectedOffset: Long? = null,
    val cursorSide: CursorSide = CursorSide.BEFORE,
    val selectionAnchor: Long? = null,
    val selectionEnd: Long? = null,
    val selectionMode: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val clipboardByteCount: Int = 0,
    val searchQuery: SearchQuery? = null,
    val jumpOffset: Long? = null,
    val jumpRequestId: Int = 0,
    val message: String? = null,
    val error: String? = null,
    val undoDepth: Int = 0,
    val redoDepth: Int = 0
) {
    val hasSearchQuery: Boolean
        get() = searchQuery != null

    val selectedRange: LongRange?
        get() {
            val start = selectionAnchor ?: return null
            val end = selectionEnd ?: return null
            return minOf(start, end)..maxOf(start, end)
        }
}

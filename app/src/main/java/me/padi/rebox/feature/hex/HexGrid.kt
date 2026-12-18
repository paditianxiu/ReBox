package me.padi.rebox.feature.hex

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt

private const val BYTES_PER_ROW = 8
private const val ROWS_PER_PAGE = (HexDocument.PAGE_SIZE / BYTES_PER_ROW).toLong()
private const val HEX_DIGITS = "0123456789ABCDEF"
private val HexLabels = Array(256) { "${HEX_DIGITS[it ushr 4]}${HEX_DIGITS[it and 0x0F]}" }
private val ColumnLabels = Array(BYTES_PER_ROW) { it.toString() }
private val AsciiLabels = Array(256) { value ->
    if (value in 0x20..0x7E) value.toChar().toString() else "·"
}

/**
 * The grid is intentionally a vertical-only lazy list. Each visible row is one Canvas item,
 * which avoids composing sixteen Text nodes and sixteen pointer nodes for every row.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HexGrid(
    modifier: Modifier,
    state: HexEditorUiState,
    onTapByte: (Long, CursorSide) -> Unit,
    onLongPressByte: (Long) -> Unit,
    onNibble: (Char) -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onDelete: () -> Unit,
    onInsert: () -> Unit,
    onJumpConsumed: () -> Unit,
    onEnsurePages: (Long, Long) -> Unit
) {
    val document = state.document ?: return
    val rowCount = ((document.size + BYTES_PER_ROW - 1) / BYTES_PER_ROW)
        .coerceAtMost(Int.MAX_VALUE.toLong())
        .toInt()
    val listState = rememberLazyListState(
        cacheWindow = remember {
            LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.25f)
        }
    )
    val style = rememberHexCanvasStyle()
    val palette = rememberHexCanvasPalette()

    LaunchedEffect(document.uri) {
        listState.scrollToItem(0)
    }
    LaunchedEffect(state.jumpRequestId) {
        state.jumpOffset?.let { offset ->
            // A direct jump avoids animating through thousands of rows and blocking the UI.
            listState.scrollToItem((offset / BYTES_PER_ROW).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            onJumpConsumed()
        }
    }
    LaunchedEffect(listState, document.uri, document.size) {
        snapshotFlow {
            val first = listState.firstVisibleItemIndex.toLong()
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.toLong() ?: first
            first / ROWS_PER_PAGE to last / ROWS_PER_PAGE + 1L
        }.distinctUntilChanged().collectLatest { (firstPage, lastPage) ->
            onEnsurePages(firstPage, lastPage)
        }
    }

    Column(modifier) {
        HexHeader(style = style, palette = palette)
        Box(Modifier.weight(1f)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(bottom = 2.dp)
            ) {
                items(
                    count = rowCount,
                    key = { it },
                    contentType = { "hex-row" }
                ) { row ->
                    HexRow(
                        document = document,
                        row = row,
                        state = state,
                        style = style,
                        palette = palette,
                        onTapByte = onTapByte,
                        onLongPressByte = onLongPressByte
                    )
                }
            }
        }
        HexKeyboardBar(
            state = state,
            onNibble = onNibble,
            onCopy = onCopy,
            onPaste = onPaste,
            onDelete = onDelete,
            onInsert = onInsert
        )
    }
}

private data class HexCanvasPalette(
    val evenRow: Color,
    val oddRow: Color,
    val divider: Color,
    val address: Int,
    val text: Int,
    val selected: Color,
    val selectedText: Int,
    val cursor: Color,
    val headerText: Int
)

@Composable
private fun rememberHexCanvasPalette(): HexCanvasPalette {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme) {
        HexCanvasPalette(
            evenRow = scheme.surface,
            oddRow = scheme.surfaceVariant.copy(alpha = 0.28f),
            divider = scheme.outlineVariant.copy(alpha = 0.7f),
            address = scheme.onSurfaceVariant.toArgb(),
            text = scheme.onSurface.toArgb(),
            selected = scheme.secondaryContainer,
            selectedText = scheme.onSecondaryContainer.toArgb(),
            cursor = scheme.primary,
            headerText = scheme.primary.toArgb()
        )
    }
}

private class HexCanvasStyle(density: Density) {
    val rowHeight = with(density) { 38.dp }
    val headerHeight = with(density) { 30.dp }
    val rowHeightPx = with(density) { 38.dp.toPx() }
    val outerPaddingPx = with(density) { 8.dp.toPx() }
    val addressWidthPx = with(density) { 72.dp.toPx() }
    val dividerWidthPx = with(density) { 1.dp.toPx().coerceAtLeast(1f) }
    val textSizePx = with(density) { 17.sp.toPx() }
    val headerTextSizePx = with(density) { 12.sp.toPx() }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
        textSize = textSizePx
    }
    val addressPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
        textSize = textSizePx
    }
    val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSize = headerTextSizePx
    }
    private var cachedGeometryWidth = -1
    private var cachedGeometry: HexGridGeometry? = null

    fun baseline(paint: Paint, height: Float): Float {
        val metrics = paint.fontMetrics
        return (height - metrics.ascent - metrics.descent) / 2f
    }

    fun geometry(width: Int): HexGridGeometry {
        cachedGeometry?.takeIf { cachedGeometryWidth == width }?.let { return it }
        val contentWidth = (width - outerPaddingPx * 2f).coerceAtLeast(0f)
        val weightedWidth = (contentWidth - addressWidthPx - dividerWidthPx).coerceAtLeast(0f)
        val hexWidth = weightedWidth * 0.7f
        val asciiWidth = weightedWidth - hexWidth
        val contentLeft = outerPaddingPx
        val hexLeft = contentLeft + addressWidthPx
        val asciiLeft = hexLeft + hexWidth + dividerWidthPx
        return HexGridGeometry(
            contentLeft = contentLeft,
            addressWidth = addressWidthPx,
            hexLeft = hexLeft,
            hexWidth = hexWidth,
            asciiLeft = asciiLeft,
            asciiWidth = asciiWidth,
            dividerWidth = dividerWidthPx,
            rowHeight = rowHeightPx
        ).also {
            cachedGeometryWidth = width
            cachedGeometry = it
        }
    }
}

@Composable
private fun rememberHexCanvasStyle(): HexCanvasStyle {
    val density = LocalDensity.current
    return remember(density) { HexCanvasStyle(density) }
}

private data class HexGridGeometry(
    val contentLeft: Float,
    val addressWidth: Float,
    val hexLeft: Float,
    val hexWidth: Float,
    val asciiLeft: Float,
    val asciiWidth: Float,
    val dividerWidth: Float,
    val rowHeight: Float
) {
    val hexCellWidth: Float = (hexWidth / BYTES_PER_ROW.coerceAtLeast(1)).coerceAtLeast(1f)
    val asciiCellWidth: Float = (asciiWidth / BYTES_PER_ROW.coerceAtLeast(1)).coerceAtLeast(1f)

    fun hitTest(x: Float, y: Float, available: Int): HexGridHit? {
        if (y !in 0f..rowHeight || available <= 0) return null
        if (x >= hexLeft && x < hexLeft + hexWidth) {
            val column = ((x - hexLeft) / hexCellWidth).toInt().coerceIn(0, BYTES_PER_ROW - 1)
            val offset = column.coerceAtMost(available - 1)
            val cellLeft = hexLeft + column * hexCellWidth
            val side = if (x - cellLeft < hexCellWidth / 2f) CursorSide.BEFORE else CursorSide.AFTER
            return HexGridHit(offset, side)
        }
        if (x >= asciiLeft && x < asciiLeft + asciiWidth) {
            val column = ((x - asciiLeft) / asciiCellWidth).toInt().coerceIn(0, BYTES_PER_ROW - 1)
            return HexGridHit(column.coerceAtMost(available - 1), CursorSide.AFTER)
        }
        return null
    }
}

private data class HexGridHit(val offset: Int, val side: CursorSide)

@Composable
private fun HexHeader(style: HexCanvasStyle, palette: HexCanvasPalette) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(style.headerHeight)
    ) {
        val geometry = style.geometry(size.width.roundToInt())
        val canvas = drawContext.canvas.nativeCanvas
        drawRect(palette.evenRow, Offset.Zero, Size(size.width, size.height))
        drawRect(
            palette.divider,
            Offset(geometry.hexLeft + geometry.hexWidth, 0f),
            Size(geometry.dividerWidth, size.height)
        )
        drawRect(
            palette.divider,
            Offset(geometry.hexLeft + geometry.hexWidth * 0.5f, 0f),
            Size(geometry.dividerWidth, size.height)
        )
        style.headerPaint.color = palette.headerText
        val baseline = style.baseline(style.headerPaint, size.height)
        for (column in 0 until BYTES_PER_ROW) {
            canvas.drawText(
                ColumnLabels[column],
                geometry.hexLeft + (column + 0.5f) * geometry.hexCellWidth,
                baseline,
                style.headerPaint
            )
            canvas.drawText(
                ColumnLabels[column],
                geometry.asciiLeft + (column + 0.5f) * geometry.asciiCellWidth,
                baseline,
                style.headerPaint
            )
        }
        style.headerPaint.color = palette.headerText
        canvas.drawText("偏移", geometry.contentLeft + geometry.addressWidth / 2f, baseline, style.headerPaint)
    }
    HorizontalDivider(color = palette.divider)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HexRow(
    document: HexDocument,
    row: Int,
    state: HexEditorUiState,
    style: HexCanvasStyle,
    palette: HexCanvasPalette,
    onTapByte: (Long, CursorSide) -> Unit,
    onLongPressByte: (Long) -> Unit
) {
    val start = row.toLong() * BYTES_PER_ROW
    val end = minOf(start + BYTES_PER_ROW, document.size)
    val available = (start until end).count { document.byteAt(it) != null }
    val range = state.selectedRange
    val selectedOffset = state.selectedOffset
    val cursorSide = state.cursorSide
    val tap by rememberUpdatedState(onTapByte)
    val longPress by rememberUpdatedState(onLongPressByte)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(style.rowHeight)
            .pointerInput(start, end, document.loadedPages) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val geometry = style.geometry(size.width)
                    val hit = geometry.hitTest(down.position.x, down.position.y, available)
                        ?: return@awaitEachGesture
                    down.consume()
                    val completed = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        val up = waitForUpOrCancellation()
                        if (up != null) {
                            up.consume()
                            val upHit = geometry.hitTest(up.position.x, up.position.y, available)
                            if (upHit == hit) tap(start + hit.offset, hit.side)
                        }
                        true
                    }
                    if (completed == null) {
                        longPress(start + hit.offset)
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                }
            }
    ) {
        val geometry = style.geometry(size.width.roundToInt())
        val canvas = drawContext.canvas.nativeCanvas
        drawRect(
            if (row % 2 == 0) palette.evenRow else palette.oddRow,
            Offset.Zero,
            Size(size.width, size.height)
        )
        drawRect(
            palette.divider,
            Offset(geometry.hexLeft + geometry.hexWidth, 0f),
            Size(geometry.dividerWidth, size.height)
        )
        drawRect(
            palette.divider,
            Offset(geometry.hexLeft + geometry.hexWidth * 0.5f, 0f),
            Size(geometry.dividerWidth, size.height)
        )
        style.addressPaint.color = palette.address
        canvas.drawText(
            formatOffset(start),
            geometry.contentLeft + geometry.addressWidth / 2f,
            style.baseline(style.addressPaint, size.height),
            style.addressPaint
        )
        val textBaseline = style.baseline(style.textPaint, size.height)

        for (column in 0 until BYTES_PER_ROW) {
            val offset = start + column
            if (offset >= end) continue
            val value = document.byteAt(offset)
            val selected = range?.contains(offset) == true || (range == null && selectedOffset == offset)
            val hexLeft = geometry.hexLeft + column * geometry.hexCellWidth
            val asciiLeft = geometry.asciiLeft + column * geometry.asciiCellWidth
            if (selected) {
                drawRoundRect(
                    palette.selected,
                    Offset(hexLeft + 1f, 1f),
                    Size((geometry.hexCellWidth - 2f).coerceAtLeast(0f), size.height - 2f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f)
                )
                drawRoundRect(
                    palette.selected,
                    Offset(asciiLeft + 1f, 1f),
                    Size((geometry.asciiCellWidth - 2f).coerceAtLeast(0f), size.height - 2f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f)
                )
            }
            if (value == null) {
                drawRoundRect(
                    palette.oddRow,
                    Offset(hexLeft + 2f, 2f),
                    Size((geometry.hexCellWidth - 4f).coerceAtLeast(0f), size.height - 4f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f)
                )
                drawRoundRect(
                    palette.oddRow,
                    Offset(asciiLeft + 2f, 2f),
                    Size((geometry.asciiCellWidth - 4f).coerceAtLeast(0f), size.height - 4f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f)
                )
                continue
            }
            style.textPaint.color = if (selected) palette.selectedText else palette.text
            canvas.drawText(
                HexLabels[value],
                hexLeft + geometry.hexCellWidth / 2f,
                textBaseline,
                style.textPaint
            )
            canvas.drawText(
                AsciiLabels[value],
                asciiLeft + geometry.asciiCellWidth / 2f,
                textBaseline,
                style.textPaint
            )
            if (selected && range == null) {
                val cursorX = if (cursorSide == CursorSide.BEFORE) hexLeft + 2f else hexLeft + geometry.hexCellWidth - 2f
                drawRoundRect(
                    palette.cursor,
                    Offset(cursorX, 7f),
                    Size(2f, size.height - 14f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(1f, 1f)
                )
            }
        }
    }
}
@Composable
private fun HexKeyboardBar(
    state: HexEditorUiState,
    onNibble: (Char) -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onDelete: () -> Unit,
    onInsert: () -> Unit
) {
    val document = state.document ?: return
    val hasSelection = state.selectedOffset != null
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        Column {
            Text(
                "点按字节即可编辑，长按进入范围选择。",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    enabled = hasSelection && !state.isSaving,
                    onClick = onCopy,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("复制", modifier = Modifier.padding(start = 4.dp))
                }
                FilledTonalButton(
                    enabled = state.clipboardByteCount > 0 && !state.isSaving,
                    onClick = onPaste,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("粘贴", modifier = Modifier.padding(start = 4.dp))
                }
                FilledTonalButton(
                    enabled = hasSelection && !state.isSaving,
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("删除", modifier = Modifier.padding(start = 4.dp))
                }
                FilledTonalButton(
                    enabled = hasSelection && !state.isSaving,
                    onClick = onInsert,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("插入", modifier = Modifier.padding(start = 4.dp))
                }
            }
            Row(Modifier.fillMaxWidth().height(43.dp)) {
                listOf('0', '1', '2', '3', '4', '5', '6', '7').forEach { nibble ->
                    TextButton(
                        enabled = state.selectedOffset != null && !state.isSaving,
                        onClick = { onNibble(nibble) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(nibble.toString(), fontFamily = FontFamily.Monospace, fontSize = 17.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(43.dp)) {
                listOf('8', '9', 'A', 'B', 'C', 'D', 'E', 'F').forEach { nibble ->
                    TextButton(
                        enabled = state.selectedOffset != null && !state.isSaving,
                        onClick = { onNibble(nibble) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(nibble.toString(), fontFamily = FontFamily.Monospace, fontSize = 17.sp)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            val selection = state.selectedRange
            val selectedOffset = state.selectedOffset
            val status = when {
                selection != null && selection.first != selection.last -> {
                    "Sel: %Xh – %Xh   Len: %Xh   Size: %Xh [HEX]".format(
                        selection.first,
                        selection.last,
                        selection.last - selection.first + 1,
                        document.size
                    )
                }
                selectedOffset != null -> {
                    val value = document.byteAt(selectedOffset)
                    val valueText = value?.let { "%02Xh".format(it) } ?: "--"
                    "Val: $valueText   Pos: %Xh   Size: %Xh [HEX]".format(selectedOffset, document.size)
                }
                else -> "选择一个字节开始编辑"
            }
            Text(
                status,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                textAlign = TextAlign.End,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatOffset(value: Long): String = value.toString(16).uppercase().padStart(4, '0')

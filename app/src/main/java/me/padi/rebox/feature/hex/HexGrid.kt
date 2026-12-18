package me.padi.rebox.feature.hex

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val BYTES_PER_ROW = 8

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HexGrid(
    modifier: Modifier,
    state: HexEditorUiState,
    onTapByte: (Int, CursorSide) -> Unit,
    onLongPressByte: (Int) -> Unit,
    onNibble: (Char) -> Unit
) {
    val document = state.document ?: return
    val rowCount = ((document.bytes.size.toLong() + BYTES_PER_ROW - 1) / BYTES_PER_ROW).toInt()
    val listState = rememberLazyListState(
        cacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.25f) }
    )

    LaunchedEffect(document.uri) {
        listState.scrollToItem(0)
    }

    Column(modifier) {
        HexHeader()
        LazyColumn(
            modifier = Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            items(
                count = rowCount,
                key = { it },
                contentType = { "hex-row" }
            ) { row ->
                HexRow(
                    bytes = document.bytes,
                    row = row,
                    state = state,
                    onTapByte = onTapByte,
                    onLongPressByte = onLongPressByte
                )
            }
        }
        HexKeyboardBar(state = state, onNibble = onNibble)
    }
}

@Composable
private fun HexHeader() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(72.dp)) {
            Text(
                "偏移",
                color = MaterialTheme.colorScheme.primary,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Row(Modifier.weight(0.7f)) {
            repeat(BYTES_PER_ROW) { column ->
                Box(Modifier.weight(1f)) {
                    Text(
                        column.toString(),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.primary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
        VerticalDivider(
            modifier = Modifier.height(22.dp).padding(vertical = 2.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        )
        Row(Modifier.weight(0.3f)) {
            repeat(BYTES_PER_ROW) { column ->
                Box(Modifier.weight(1f)) {
                    Text(
                        column.toString(),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.primary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HexRow(
    bytes: ByteArray,
    row: Int,
    state: HexEditorUiState,
    onTapByte: (Int, CursorSide) -> Unit,
    onLongPressByte: (Int) -> Unit
) {
    val start = row * BYTES_PER_ROW
    val end = minOf(start + BYTES_PER_ROW, bytes.size)
    val range = state.selectedRange
    val rowBackground = if (row % 2 == 0) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBackground)
            .padding(horizontal = 8.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(72.dp)) {
            Text(
                "%04X".format(start),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp
            )
        }
        Row(Modifier.weight(0.7f)) {
            repeat(BYTES_PER_ROW) { column ->
                val offset = start + column
                val exists = offset < end
                val isSelected = exists && (
                    range?.contains(offset) == true ||
                        (range == null && state.selectedOffset == offset)
                    )
                val isCursor = exists && state.selectedOffset == offset && range == null
                ByteCell(

                    value = if (exists) bytes[offset].toInt() and 0xFF else 0,
                    exists = exists,
                    isSelected = isSelected,
                    isCursor = isCursor,
                    cursorSide = state.cursorSide,
                    onBeforeTap = { if (exists) onTapByte(offset, CursorSide.BEFORE) },
                    onAfterTap = { if (exists) onTapByte(offset, CursorSide.AFTER) },
                    onLongPress = { if (exists) onLongPressByte(offset) }
                )
            }
        }
        VerticalDivider(
            modifier = Modifier.height(38.dp).padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        )
        Row(Modifier.weight(0.3f)) {
            repeat(BYTES_PER_ROW) { column ->
                val offset = start + column
                val exists = offset < end
                val isSelected = exists && (
                    range?.contains(offset) == true ||
                        (range == null && state.selectedOffset == offset)
                    )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .combinedClickable(
                            onClick = { if (exists) onTapByte(offset, CursorSide.AFTER) },
                            onLongClick = { if (exists) onLongPressByte(offset) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (exists) printableAscii(bytes[offset]) else " ",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 17.sp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.ByteCell(
    value: Int,
    exists: Boolean,
    isSelected: Boolean,
    isCursor: Boolean,
    cursorSide: CursorSide,
    onBeforeTap: () -> Unit,
    onAfterTap: () -> Unit,
    onLongPress: () -> Unit
) {
    Box(
        modifier = Modifier
            .weight(1f)
            .height(38.dp)
            .padding(horizontal = 1.dp)
            .background(
                when {
                    isSelected -> MaterialTheme.colorScheme.secondaryContainer
                    else -> Color.Transparent
                },
                RoundedCornerShape(4.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (exists) {
            Text(
                "%02X".format(value),
                color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                fontFamily = FontFamily.Monospace,
                fontSize = 17.sp
            )
            Row(Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .combinedClickable(onClick = onBeforeTap, onLongClick = onLongPress)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .combinedClickable(onClick = onAfterTap, onLongClick = onLongPress)
                )
            }
            if (isCursor) {
                Box(
                    modifier = Modifier
                        .align(if (cursorSide == CursorSide.BEFORE) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 2.dp)
                        .width(2.dp)
                        .height(24.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(1.dp))
                )
            }
        }
    }
}

@Composable
private fun HexKeyboardBar(state: HexEditorUiState, onNibble: (Char) -> Unit) {
    val bytes = state.document?.bytes ?: return
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        Column {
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
                        bytes.size
                    )
                }
                selectedOffset != null -> {
                    val value = bytes[selectedOffset].toInt() and 0xFF
                    "Val: %02Xh   Pos: %Xh   Size: %Xh [HEX]".format(value, selectedOffset, bytes.size)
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

private fun printableAscii(byte: Byte): String {
    val value = byte.toInt() and 0xFF
    return if (value in 0x20..0x7E) value.toChar().toString() else "·"
}

package me.padi.rebox.feature.hex

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun HexSearchPanel(
    visible: Boolean,
    mode: SearchMode,
    input: String,
    navigationEnabled: Boolean,
    onModeChange: (SearchMode) -> Unit,
    onInputChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSearch: () -> Unit,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
        exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "搜索",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭搜索")
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SearchMode.values().forEach { searchMode ->
                        FilterChip(
                            selected = mode == searchMode,
                            onClick = { onModeChange(searchMode) },
                            label = { Text(searchMode.label()) }
                        )
                    }
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(mode.hint()) },
                    singleLine = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        enabled = navigationEnabled,
                        onClick = onPrevious
                    ) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = null)
                        Text("上一个")
                    }
                    TextButton(
                        enabled = navigationEnabled,
                        onClick = onNext
                    ) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                        Text("下一个")
                    }
                    Button(
                        onClick = onSearch,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("搜索")
                    }
                }
            }
        }
    }
}

internal fun SearchMode.label(): String = when (this) {
    SearchMode.HEX -> "Hex"
    SearchMode.BINARY -> "Bin"
    SearchMode.OCTAL -> "Oct"
    SearchMode.DECIMAL -> "Dec"
    SearchMode.UTF8 -> "UTF-8"
}

internal fun SearchMode.hint(): String = when (this) {
    SearchMode.HEX -> "例如 FF D8 FF"
    SearchMode.BINARY -> "例如 11111111 00000001"
    SearchMode.OCTAL -> "例如 377 001"
    SearchMode.DECIMAL -> "例如 255 0 127"
    SearchMode.UTF8 -> "输入文本"
}

package me.padi.rebox.feature.so

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.padi.rebox.feature.hex.OpenDocumentForEdit
import org.koin.compose.viewmodel.koinActivityViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SoInspectorScreen(onBack: () -> Unit) {
    val viewModel = koinActivityViewModel<SoInspectorViewModel>()
    val state by viewModel.uiState.collectAsState()
    val launcher = rememberLauncherForActivityResult(OpenDocumentForEdit()) { uri ->
        uri?.let(viewModel::open)
    }

    LaunchedEffect(Unit) {
        viewModel.clear()
    }
    BackHandler { viewModel.clear(); onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { viewModel.clear(); onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回首页")
                    }
                },
                title = {
                    Column {
                        Text("ELF / SO 文件解析")
                        state.fileName?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { launcher.launch(arrayOf("application/octet-stream", "application/x-sharedlib", "*/*")) }) {
                        Icon(Icons.Default.OpenInNew, contentDescription = "打开 SO 文件")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.isLoading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                LoadingIndicator(modifier = Modifier.size(64.dp))
            }
            state.error != null -> ErrorSoState(
                modifier = Modifier.fillMaxSize().padding(padding),
                message = state.error.orEmpty(),
                onOpen = { launcher.launch(arrayOf("application/octet-stream", "application/x-sharedlib", "*/*")) }
            )
            state.info == null -> EmptySoState(Modifier.fillMaxSize().padding(padding)) {
                launcher.launch(arrayOf("application/octet-stream", "application/x-sharedlib", "*/*"))
            }
            else -> {
                val info = state.info
                if (info != null) {
                    SoInfoContent(info, Modifier.fillMaxSize().padding(padding))
                }
            }
        }
    }
}

@Composable
private fun EmptySoState(modifier: Modifier, onOpen: () -> Unit) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(48.dp))
        Text("打开一个 SO 文件开始解析", style = MaterialTheme.typography.headlineSmall)
        Button(onClick = onOpen, modifier = Modifier.padding(top = 20.dp)) {
            Text("打开文件")
        }
    }
}

@Composable
private fun ErrorSoState(modifier: Modifier, message: String, onOpen: () -> Unit) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(48.dp))
        Text("ELF / SO 文件解析失败", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.size(8.dp))
        Text(
            message,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Button(onClick = onOpen, modifier = Modifier.padding(top = 20.dp)) {
            Text("重新打开")
        }
    }
}

@Composable
private fun SoInfoContent(info: SoInfo, modifier: Modifier) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SoSummaryCard(info)
        }
        item { SectionTitle("动态依赖 (${info.needed.size})") }
        if (info.needed.isEmpty()) {
            item { EmptyLine("没有记录 DT_NEEDED 依赖") }
        } else {
            items(info.needed) { dependency -> SoValueLine(dependency) }
        }
        item { SectionTitle("段 (${info.segments.size})") }
        items(info.segments) { segment ->
            SoValueLine("${segment.type}  ${segment.flags}  VA ${segment.address.hex()}  File ${segment.fileSize.hex()}")
        }
        item { SectionTitle("节 (${info.sections.size})") }
        items(info.sections) { section ->
            SoValueLine("${section.name}  ${section.type}  ${section.flags}  ${section.size.hex()}")
        }
        item { SectionTitle("动态符号 (${info.symbols.size})") }
        items(info.symbols) { symbol ->
            SoValueLine("${symbol.name}  ${symbol.type}/${symbol.binding}  ${symbol.value.hex()}")
        }
    }
}

@Composable
private fun SoSummaryCard(info: SoInfo) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("ELF 概览", style = MaterialTheme.typography.titleLarge)
            SummaryRow("格式", "${info.elfClass} · ${info.endianness}")
            SummaryRow("架构", info.machine)
            SummaryRow("类型", info.type)
            SummaryRow("入口", info.entryPoint.hex())
            info.soname?.let { SummaryRow("SONAME", it) }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, modifier = Modifier.size(width = 72.dp, height = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun SoValueLine(value: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(value, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }
}

@Composable
private fun EmptyLine(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

private fun Long.hex(): String = "0x${toString(16).uppercase()}"

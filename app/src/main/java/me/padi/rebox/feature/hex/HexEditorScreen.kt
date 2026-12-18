package me.padi.rebox.feature.hex

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinActivityViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HexEditorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel = koinActivityViewModel<HexEditorViewModel>()
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var menuExpanded by remember { mutableStateOf(false) }

    val openLauncher = rememberLauncherForActivityResult(OpenDocumentForEdit()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        viewModel.open(uri)
    }
    val saveAsLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        uri?.let(viewModel::saveAs)
    }

    LaunchedEffect(state.message, state.error) {
        val message = state.message ?: state.error ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    BackHandler(enabled = state.selectionMode) {
        viewModel.clearSelection()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回首页")
                    }
                },
                title = {
                    Column {
                        Text("Hex 编辑器", maxLines = 1)
                        state.document?.let {
                            Text(
                                text = it.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(enabled = state.undoDepth > 0 && !state.isSaving, onClick = viewModel::undo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "撤销")
                    }
                    IconButton(enabled = state.redoDepth > 0 && !state.isSaving, onClick = viewModel::redo) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "重做")
                    }
                    IconButton(enabled = state.document != null && !state.isSaving, onClick = viewModel::save) {
                        Icon(Icons.Default.Save, contentDescription = "保存")
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "更多选项")
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("打开文件") },
                                leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    openLauncher.launch(arrayOf("*/*"))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("另存为") },
                                leadingIcon = { Icon(Icons.Default.Save, contentDescription = null) },
                                enabled = state.document != null && !state.isSaving,
                                onClick = {
                                    menuExpanded = false
                                    saveAsLauncher.launch(state.document?.name ?: "untitled.bin")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (state.selectionMode) "结束多选" else "开始多选") },
                                leadingIcon = { Icon(Icons.Default.SelectAll, contentDescription = null) },
                                enabled = state.document != null,
                                onClick = {
                                    menuExpanded = false
                                    viewModel.toggleSelectionMode()
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("正在读取文件…", style = MaterialTheme.typography.bodyLarge)
            }
        } else if (state.document == null) {
            EmptyHexState(
                modifier = Modifier.fillMaxSize().padding(padding),
                onOpen = { openLauncher.launch(arrayOf("*/*")) }
            )
        } else {
            HexGrid(
                modifier = Modifier.fillMaxSize().padding(padding),
                state = state,
                onTapByte = viewModel::selectByte,
                onLongPressByte = viewModel::beginSelection,
                onNibble = viewModel::inputNibble
            )
        }
    }
}

@Composable
private fun EmptyHexState(modifier: Modifier, onOpen: () -> Unit) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("打开一个文件开始编辑", style = MaterialTheme.typography.headlineSmall)
        Button(onClick = onOpen, modifier = Modifier.padding(top = 20.dp)) {
            Text("打开文件")
        }
    }
}

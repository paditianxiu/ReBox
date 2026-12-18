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
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import org.koin.compose.viewmodel.koinActivityViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun HexEditorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel = koinActivityViewModel<HexEditorViewModel>()
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var menuExpanded by remember { mutableStateOf(false) }
    var searchPanelVisible by remember { mutableStateOf(false) }
    var overwriteDialogVisible by remember { mutableStateOf(false) }
    var exitConfirmVisible by remember { mutableStateOf(false) }
    var insertDialogVisible by remember { mutableStateOf(false) }
    var jumpDialogVisible by remember { mutableStateOf(false) }
    var searchInput by remember { mutableStateOf("") }
    var insertInput by remember { mutableStateOf("") }
    var jumpInput by remember { mutableStateOf("") }
    var searchMode by remember { mutableStateOf(SearchMode.HEX) }
    val searchNavigationEnabled = state.searchQuery?.let { query ->
        query.mode == searchMode && query.input == searchInput.trim()
    } == true
    val leaveEditor = {
        viewModel.reset()
        onBack()
    }
    val requestExit = {
        if (state.document?.isDirty == true) {
            exitConfirmVisible = true
        } else {
            leaveEditor()
        }
    }

    DisposableEffect(viewModel) {
        onDispose { viewModel.reset() }
    }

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

    BackHandler {
        if (state.selectionMode) {
            viewModel.clearSelection()
        } else if (searchPanelVisible) {
            searchPanelVisible = false
        } else {
            requestExit()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = requestExit) {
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
                    IconButton(
                        enabled = state.document != null && !state.isSaving,
                        onClick = { overwriteDialogVisible = true }
                    ) {
                        Icon(Icons.Default.Save, contentDescription = "保存")
                    }
                    IconButton(
                        enabled = state.document != null,
                        onClick = { searchPanelVisible = !searchPanelVisible }
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = if (searchPanelVisible) "关闭搜索" else "搜索"
                        )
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
                            DropdownMenuItem(
                                text = { Text("跳转至") },
                                leadingIcon = { Icon(Icons.Default.MyLocation, contentDescription = null) },
                                enabled = state.document != null,
                                onClick = {
                                    menuExpanded = false
                                    jumpDialogVisible = true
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
        Column(Modifier.fillMaxSize().padding(padding)) {
            HexSearchPanel(
                visible = searchPanelVisible,
                mode = searchMode,
                input = searchInput,
                navigationEnabled = searchNavigationEnabled,
                onModeChange = { searchMode = it },
                onInputChange = { searchInput = it },
                onPrevious = viewModel::searchPrevious,
                onNext = viewModel::searchNext,
                onSearch = { viewModel.search(searchMode, searchInput) },
                onDismiss = { searchPanelVisible = false }
            )
            Box(Modifier.weight(1f)) {
                if (state.isLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingIndicator(modifier = Modifier.size(64.dp))
                    }
                } else if (state.document == null) {
                    EmptyHexState(
                        modifier = Modifier.fillMaxSize(),
                        onOpen = { openLauncher.launch(arrayOf("*/*")) }
                    )
                } else {
                    HexGrid(
                        modifier = Modifier.fillMaxSize(),
                        state = state,
                        onTapByte = viewModel::selectByte,
                        onLongPressByte = viewModel::beginSelection,
                        onNibble = viewModel::inputNibble,
                        onCopy = viewModel::copySelection,
                        onPaste = viewModel::pasteClipboard,
                        onDelete = viewModel::deleteSelection,
                        onInsert = { insertDialogVisible = true },
                        onJumpConsumed = viewModel::consumeJump,
                        onEnsurePages = viewModel::ensurePages
                    )
                }
            }
        }
    }

    if (overwriteDialogVisible) {
        AlertDialog(
            onDismissRequest = { overwriteDialogVisible = false },
            title = { Text("覆盖现有文件？") },
            text = { Text("保存会覆盖当前文件中的内容，是否继续？") },
            confirmButton = {
                TextButton(onClick = {
                    overwriteDialogVisible = false
                    viewModel.save()
                }) {
                    Text("继续保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { overwriteDialogVisible = false }) {
                    Text("取消")
                }
            }
        )
    }

    if (exitConfirmVisible) {
        AlertDialog(
            onDismissRequest = { exitConfirmVisible = false },
            title = { Text("放弃未保存的更改？") },
            text = { Text("当前文件有未保存的更改，退出后这些更改将被清理。") },
            confirmButton = {
                TextButton(onClick = {
                    exitConfirmVisible = false
                    leaveEditor()
                }) {
                    Text("退出并清理")
                }
            },
            dismissButton = {
                TextButton(onClick = { exitConfirmVisible = false }) {
                    Text("取消")
                }
            }
        )
    }

    if (insertDialogVisible) {
        AlertDialog(
            onDismissRequest = { insertDialogVisible = false },
            title = { Text("插入字节") },
            text = {
                OutlinedTextField(
                    value = insertInput,
                    onValueChange = { insertInput = it },
                    label = { Text("例如 00 11 FF") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    insertDialogVisible = false
                    viewModel.insertBytesFromText(insertInput)
                    insertInput = ""
                }) { Text("插入") }
            },
            dismissButton = { TextButton(onClick = { insertDialogVisible = false }) { Text("取消") } }
        )
    }

    if (jumpDialogVisible) {
        AlertDialog(
            onDismissRequest = { jumpDialogVisible = false },
            title = { Text("跳转至") },
            text = {
                OutlinedTextField(
                    value = jumpInput,
                    onValueChange = { jumpInput = it },
                    label = { Text("偏移，支持 0x100 或十进制") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    jumpDialogVisible = false
                    viewModel.jumpToText(jumpInput)
                    jumpInput = ""
                }) { Text("跳转") }
            },
            dismissButton = { TextButton(onClick = { jumpDialogVisible = false }) { Text("取消") } }
        )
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

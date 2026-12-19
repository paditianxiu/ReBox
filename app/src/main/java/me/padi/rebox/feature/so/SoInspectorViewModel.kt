package me.padi.rebox.feature.so

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class SoInspectorViewModel(
    private val context: Context,
    private val parser: SoFileParser
) : ViewModel() {
    private val _uiState = MutableStateFlow(SoInspectorUiState())
    val uiState: StateFlow<SoInspectorUiState> = _uiState.asStateFlow()
    private var workspaceFile: File? = null
    private var openJob: Job? = null

    fun open(uri: Uri) {
        openJob?.cancel()
        openJob = viewModelScope.launch {
            _uiState.value = SoInspectorUiState(isLoading = true)
            var candidate: File? = null
            try {
                val result = withContext(Dispatchers.IO) {
                    val workspaceDirectory = File(context.filesDir, "so-workspaces").apply { mkdirs() }
                    val file = File.createTempFile("rebox_so_", ".so", workspaceDirectory)
                    candidate = file
                    val input = context.contentResolver.openInputStream(uri) ?: error("无法读取 SO 文件")
                    input.use { source -> file.outputStream().use { target -> source.copyTo(target, 64 * 1024) } }
                    val info = parser.parse(file)
                    val name = displayName(uri) ?: uri.lastPathSegment ?: "未命名 SO"
                    name to info
                }
                ensureActive()
                workspaceFile?.delete()
                workspaceFile = candidate
                _uiState.value = SoInspectorUiState(
                    fileName = result.first,
                    info = result.second
                )
            } catch (error: CancellationException) {
                candidate?.delete()
                throw error
            } catch (error: Throwable) {
                candidate?.delete()
                _uiState.value = SoInspectorUiState(error = error.message ?: "解析 SO 文件失败")
            }
        }
    }

    fun clear() {
        openJob?.cancel()
        openJob = null
        workspaceFile?.delete()
        workspaceFile = null
        _uiState.value = SoInspectorUiState()
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()

    override fun onCleared() {
        openJob?.cancel()
        openJob = null
        workspaceFile?.delete()
        workspaceFile = null
        super.onCleared()
    }
}

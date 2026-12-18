package me.padi.rebox.feature.hex

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface HexFileRepository {
    suspend fun open(uri: Uri): Result<HexDocument>
    suspend fun save(uri: Uri, bytes: ByteArray): Result<Unit>
    suspend fun saveAs(uri: Uri, bytes: ByteArray): Result<Unit>
    fun displayName(uri: Uri): String?
}

class SafHexFileRepository(private val context: Context) : HexFileRepository {
    override suspend fun open(uri: Uri): Result<HexDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("无法读取文件")
            HexDocument(uri, displayName(uri) ?: "未命名文件", bytes, bytes.copyOf())
        }
    }

    override suspend fun save(uri: Uri, bytes: ByteArray): Result<Unit> = write(uri, bytes)

    override suspend fun saveAs(uri: Uri, bytes: ByteArray): Result<Unit> = write(uri, bytes)

    private suspend fun write(uri: Uri, bytes: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                ?: error("无法写入文件")
        }
    }

    override fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
}

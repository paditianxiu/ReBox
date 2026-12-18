package me.padi.rebox.feature.hex

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext

interface HexFileRepository {
    suspend fun open(uri: Uri): Result<HexDocument>
    suspend fun readPage(uri: Uri, pageIndex: Long): Result<ByteArray>
    suspend fun readRange(uri: Uri, start: Long, length: Int): Result<ByteArray>
    suspend fun replaceRange(uri: Uri, start: Long, endExclusive: Long, replacement: ByteArray): Result<Long>
    suspend fun search(uri: Uri, pattern: ByteArray, start: Long, forward: Boolean): Result<Long?>
    suspend fun save(uri: Uri): Result<Unit>
    suspend fun saveAs(sourceUri: Uri, targetUri: Uri): Result<Unit>
    suspend fun close(uri: Uri)
    fun displayName(uri: Uri): String?
}

class SafHexFileRepository(private val context: Context) : HexFileRepository {
    private data class Workspace(
        val key: String,
        var file: File
    )

    private val workspaces = mutableMapOf<String, Workspace>()
    private val workspacesLock = Any()
    private val workspaceDir = File(context.filesDir, "hex-workspaces").apply { mkdirs() }

    override suspend fun open(uri: Uri): Result<HexDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val workspace = Workspace(
                key = uri.toString(),
                file = File.createTempFile("rebox_hex_", ".bin", workspaceDir)
            )
            val input = context.contentResolver.openInputStream(uri) ?: error("无法读取文件")
            input.use { source ->
                FileOutputStream(workspace.file).use { target ->
                    source.copyTo(target, BUFFER_SIZE)
                }
            }
            synchronized(workspacesLock) {
                workspaces.remove(uri.toString())?.file?.delete()
                workspaces[uri.toString()] = workspace
            }
            HexDocument(uri, displayName(uri) ?: "未命名文件", workspace.file.length())
        }
    }

    override suspend fun readPage(uri: Uri, pageIndex: Long): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            require(pageIndex >= 0) { "页索引无效" }
            val workspace = workspace(uri)
            synchronized(workspace) {
                val file = workspace.file
                val start = pageIndex * HexDocument.PAGE_SIZE
                if (start >= file.length()) return@runCatching ByteArray(0)
                val length = minOf(HexDocument.PAGE_SIZE, file.length() - start).toInt()
                readAt(file, start, length)
            }
        }
    }

    override suspend fun readRange(uri: Uri, start: Long, length: Int): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            require(start >= 0 && length >= 0) { "读取范围无效" }
            require(length <= MAX_RANGE_READ) { "选中范围过大，无法复制到内存" }
            val workspace = workspace(uri)
            synchronized(workspace) {
                val file = workspace.file
                val actualLength = minOf(length.toLong(), (file.length() - start).coerceAtLeast(0L)).toInt()
                readAt(file, start, actualLength)
            }
        }
    }

    override suspend fun replaceRange(
        uri: Uri,
        start: Long,
        endExclusive: Long,
        replacement: ByteArray
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            require(start >= 0 && endExclusive >= start) { "替换范围无效" }
            val workspace = workspace(uri)
            synchronized(workspace) {
                val oldFile = workspace.file
                require(endExclusive <= oldFile.length()) { "替换范围超出文件" }
                val newFile = File(oldFile.parentFile, "${oldFile.name}.edit")
                if (newFile.exists()) newFile.delete()
                FileInputStream(oldFile).use { input ->
                    FileOutputStream(newFile).use { output ->
                        copyExactly(input, output, start)
                        output.write(replacement)
                        skipExactly(input, endExclusive - start)
                        input.copyTo(output, BUFFER_SIZE)
                    }
                }
                if (!oldFile.delete() || !newFile.renameTo(oldFile)) {
                    newFile.copyTo(oldFile, overwrite = true)
                    newFile.delete()
                }
                oldFile.length()
            }
        }
    }

    override suspend fun search(
        uri: Uri,
        pattern: ByteArray,
        start: Long,
        forward: Boolean
    ): Result<Long?> = withContext(Dispatchers.IO) {
        runCatching {
            if (pattern.isEmpty()) return@runCatching null
            val file = workspace(uri).file
            if (pattern.size > file.length()) return@runCatching null
            if (forward) {
                searchForward(file, pattern, start.coerceIn(0L, file.length()))
            } else {
                searchBackward(file, pattern, start.coerceIn(-1L, file.length() - pattern.size))
            }
        }
    }

    override suspend fun save(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val workspace = workspace(uri)
            synchronized(workspace) {
                val file = workspace.file
                val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("无法写入文件")
                FileInputStream(file).use { input -> output.use { input.copyTo(it, BUFFER_SIZE) } }
            }
            Unit
        }
    }

    override suspend fun saveAs(sourceUri: Uri, targetUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val source = workspace(sourceUri).file
            val output = context.contentResolver.openOutputStream(targetUri, "wt") ?: error("无法写入文件")
            FileInputStream(source).use { input -> output.use { input.copyTo(it, BUFFER_SIZE) } }
            val copied = File.createTempFile("rebox_hex_", ".bin", workspaceDir)
            source.copyTo(copied, overwrite = true)
            synchronized(workspacesLock) {
                workspaces.remove(targetUri.toString())?.file?.delete()
                workspaces[targetUri.toString()] = Workspace(targetUri.toString(), copied)
            }
        }
    }

    override suspend fun close(uri: Uri) = withContext(Dispatchers.IO) {
        val workspace = synchronized(workspacesLock) { workspaces.remove(uri.toString()) }
        workspace?.file?.delete()
        Unit
    }

    override fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()

    private fun workspace(uri: Uri): Workspace = synchronized(workspacesLock) {
        workspaces[uri.toString()] ?: error("文件工作区已失效，请重新打开")
    }

    private fun readAt(file: File, start: Long, length: Int): ByteArray {
        if (length <= 0) return ByteArray(0)
        RandomAccessFile(file, "r").use { random ->
            random.seek(start)
            val result = ByteArray(length)
            var offset = 0
            while (offset < result.size) {
                val read = random.read(result, offset, result.size - offset)
                if (read <= 0) return result.copyOf(offset)
                offset += read
            }
            return result
        }
    }

    private suspend fun searchForward(file: File, pattern: ByteArray, start: Long): Long? {
        RandomAccessFile(file, "r").use { random ->
            random.seek(start)
            var carry = ByteArray(0)
            var chunkStart = start
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                coroutineContext.ensureActive()
                val count = random.read(buffer)
                if (count <= 0) return null
                val combined = ByteArray(carry.size + count)
                carry.copyInto(combined)
                buffer.copyInto(combined, carry.size, 0, count)
                val local = indexOf(combined, pattern)
                if (local >= 0) return chunkStart - carry.size + local
                val keep = minOf(pattern.size - 1, combined.size)
                carry = combined.copyOfRange(combined.size - keep, combined.size)
                chunkStart += count
            }
        }
    }

    private suspend fun searchBackward(file: File, pattern: ByteArray, maxStart: Long): Long? {
        if (maxStart < 0) return null
        RandomAccessFile(file, "r").use { random ->
            var position = 0L
            var carry = ByteArray(0)
            var lastMatch: Long? = null
            val buffer = ByteArray(BUFFER_SIZE)
            while (position < file.length()) {
                coroutineContext.ensureActive()
                val count = random.read(buffer)
                if (count <= 0) break
                val combined = ByteArray(carry.size + count)
                carry.copyInto(combined)
                buffer.copyInto(combined, carry.size, 0, count)
                var local = indexOf(combined, pattern)
                while (local >= 0) {
                    val match = position - carry.size + local
                    if (match <= maxStart) lastMatch = match
                    local = indexOf(combined, pattern, local + 1)
                }
                val keep = minOf(pattern.size - 1, combined.size)
                carry = combined.copyOfRange(combined.size - keep, combined.size)
                position += count
                if (position - carry.size > maxStart + pattern.size) break
            }
            return lastMatch
        }
    }

    private fun indexOf(source: ByteArray, pattern: ByteArray, from: Int = 0): Int {
        if (pattern.isEmpty()) return from.coerceAtMost(source.size)
        val last = source.size - pattern.size
        if (last < from) return -1
        for (index in from..last) {
            var match = true
            for (offset in pattern.indices) {
                if (source[index + offset] != pattern[offset]) {
                    match = false
                    break
                }
            }
            if (match) return index
        }
        return -1
    }

    private fun copyExactly(input: InputStream, output: OutputStream, count: Long) {
        var remaining = count
        val buffer = ByteArray(BUFFER_SIZE)
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read <= 0) error("读取文件失败")
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun skipExactly(input: InputStream, count: Long) {
        var remaining = count
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else if (input.read() >= 0) {
                remaining--
            } else {
                error("读取文件失败")
            }
        }
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
        const val MAX_RANGE_READ = 1024 * 1024
    }
}

package me.padi.rebox.feature.so

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder

interface SoFileParser {
    fun parse(file: File): SoInfo
}

/**
 * Fixed-buffer ELF reader for Android. Its API is isolated behind [SoFileParser] so a LIEF
 * Android binding can replace this implementation without changing the UI or ViewModel.
 */
class ElfSoFileParser : SoFileParser {
    override fun parse(file: File): SoInfo = RandomAccessFile(file, "r").use { reader ->
        val magic = ByteArray(4)
        reader.readFully(magic)
        require(magic.contentEquals(byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte()))) {
            "不是有效的 ELF/SO 文件"
        }
        val elfClass = reader.readUnsignedByte()
        require(elfClass == 1 || elfClass == 2) { "不支持的 ELF 位数" }
        val elf64 = elfClass == 2
        val dataEncoding = reader.readUnsignedByte()
        require(dataEncoding == 1 || dataEncoding == 2) { "不支持的 ELF 字节序" }
        val order = if (dataEncoding == 1) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        val view = ElfReader(reader, order, elf64)
        val type = view.u16At(16)
        val machine = view.u16At(18)
        val entry = view.wordAt(24)
        val phoff = view.wordAt(if (elf64) 32 else 28)
        val shoff = view.wordAt(if (elf64) 40 else 32)
        val phentsize = view.u16At(if (elf64) 54 else 42)
        val rawPhnum = view.u16At(if (elf64) 56 else 44)
        val shentsize = view.u16At(if (elf64) 58 else 46)
        val rawShnum = view.u16At(if (elf64) 60 else 48)
        val rawShstrndx = view.u16At(if (elf64) 62 else 50)

        // ELF reserves zero and 0xffff as extended-count markers. The values are
        // stored in section zero when the regular header fields cannot hold them.
        val sectionZero = view.readSectionHeaders(shoff, shentsize, 1).firstOrNull()
        val phnum = (if (rawPhnum == 0xffff) sectionZero?.info?.toInt() ?: 0 else rawPhnum)
            .coerceIn(0, 100_000)
        val shnum = (if (rawShnum == 0) sectionZero?.size?.toInt() ?: 0 else rawShnum)
            .coerceIn(0, 100_000)
        val shstrndx = (if (rawShstrndx == 0xffff) sectionZero?.link?.toInt() ?: 0 else rawShstrndx)
            .coerceAtLeast(0)

        val segments = view.readSegments(phoff, phentsize, phnum)
        val sectionHeaders = view.readSectionHeaders(shoff, shentsize, shnum)
        val sectionNames = view.readSectionNames(sectionHeaders, shstrndx)
        val sections = sectionHeaders.mapIndexed { index, header ->
            SoSection(
                name = sectionNames.getOrElse(index) { "" },
                type = sectionType(header.type),
                address = header.address,
                offset = header.offset,
                size = header.size,
                flags = sectionFlags(header.flags)
            )
        }.filter { it.name.isNotEmpty() }

        val dynamic = view.readDynamic(sectionHeaders, segments)
        val symbols = view.readSymbols(sectionHeaders, segments)
        SoInfo(
            elfClass = if (elf64) "ELF64" else "ELF32",
            endianness = if (order == ByteOrder.LITTLE_ENDIAN) "Little-endian" else "Big-endian",
            machine = machineName(machine),
            type = elfType(type),
            entryPoint = entry,
            soname = dynamic.soname,
            needed = dynamic.needed,
            sections = sections,
            segments = segments,
            symbols = symbols
        )
    }

    private data class SectionHeader(
        val nameOffset: Long,
        val type: Long,
        val flags: Long,
        val address: Long,
        val offset: Long,
        val size: Long,
        val link: Long,
        val info: Long,
        val entrySize: Long
    )

    private data class DynamicInfo(val soname: String?, val needed: List<String>)

    private data class DynamicRange(val offset: Long, val size: Long)

    private inner class ElfReader(
        private val reader: RandomAccessFile,
        private val order: ByteOrder,
        private val elf64: Boolean
    ) {
        fun u16At(offset: Long): Int {
            reader.seek(offset)
            val first = reader.readUnsignedByte()
            val second = reader.readUnsignedByte()
            return if (order == ByteOrder.LITTLE_ENDIAN) first or (second shl 8) else (first shl 8) or second
        }

        fun wordAt(offset: Long): Long {
            reader.seek(offset)
            return if (elf64) u64() else u32()
        }

        fun readSegments(offset: Long, entrySize: Int, count: Int): List<SoSegment> {
            val minimumSize = if (elf64) 56 else 32
            if (offset < 0 || entrySize < minimumSize || count <= 0) return emptyList()
            return (0 until count).mapNotNull { index ->
                val base = offset + index.toLong() * entrySize
                if (!fitsInFile(base, entrySize.toLong())) return@mapNotNull null
                val type = u32At(base)
                val fileOffset = wordAt(base + if (elf64) 8 else 4)
                val address = wordAt(base + if (elf64) 16 else 8)
                val fileSize = wordAt(base + if (elf64) 32 else 16)
                val memorySize = wordAt(base + if (elf64) 40 else 20)
                val flags = if (elf64) u32At(base + 4) else u32At(base + 24)
                SoSegment(segmentType(type), address, fileOffset, fileSize, memorySize, segmentFlags(flags))
            }
        }

        fun readSectionHeaders(offset: Long, entrySize: Int, count: Int): List<SectionHeader> {
            val minimumSize = if (elf64) 64 else 40
            if (offset < 0 || entrySize < minimumSize || count <= 0) return emptyList()
            return (0 until count).mapNotNull { index ->
                val base = offset + index.toLong() * entrySize
                if (!fitsInFile(base, entrySize.toLong())) return@mapNotNull null
                SectionHeader(
                    nameOffset = u32At(base),
                    type = u32At(base + 4),
                    flags = wordAt(base + if (elf64) 8 else 8),
                    address = wordAt(base + if (elf64) 16 else 12),
                    offset = wordAt(base + if (elf64) 24 else 16),
                    size = wordAt(base + if (elf64) 32 else 20),
                    link = u32At(base + if (elf64) 40 else 24),
                    info = u32At(base + if (elf64) 44 else 28),
                    entrySize = wordAt(base + if (elf64) 56 else 36)
                )
            }
        }

        fun readSectionNames(headers: List<SectionHeader>, stringIndex: Int): List<String> {
            val table = headers.getOrNull(stringIndex) ?: return List(headers.size) { "" }
            return headers.map { readString(table.offset, table.size, it.nameOffset) }
        }

        fun readDynamic(headers: List<SectionHeader>, segments: List<SoSegment>): DynamicInfo {
            val dynamicRange = findDynamicRange(headers, segments)
                ?: return DynamicInfo(null, emptyList())
            val strtabAddress = readDynamicValue(dynamicRange, 5L)
            val strtabOffset = virtualToFile(strtabAddress, segments)
            if (strtabOffset < 0 || !fitsInFile(strtabOffset, 1)) return DynamicInfo(null, emptyList())
            var soname: String? = null
            val needed = mutableListOf<String>()
            forEachDynamic(dynamicRange) { tag, value ->
                when (tag) {
                    1L -> needed += readString(strtabOffset, reader.length() - strtabOffset, value)
                    14L -> soname = readString(strtabOffset, reader.length() - strtabOffset, value)
                }
            }
            return DynamicInfo(soname, needed.distinct())
        }

        fun readSymbols(headers: List<SectionHeader>, segments: List<SoSegment>): List<SoSymbol> {
            val result = mutableListOf<SoSymbol>()
            headers.forEach { header ->
                if (header.type != 2L && header.type != 11L) return@forEach
                val stringHeader = headers.getOrNull(header.link.toInt()) ?: return@forEach
                val expectedEntrySize = if (elf64) 24L else 16L
                val entrySize = header.entrySize.coerceAtLeast(expectedEntrySize)
                val count = (header.size / entrySize).coerceAtMost(2000L).toInt()
                repeat(count) { index ->
                    val base = header.offset + index * entrySize
                    if (!fitsInFile(base, expectedEntrySize)) return@repeat
                    val nameOffset = u32At(base)
                    val value = wordAt(base + if (elf64) 8 else 4)
                    val size = wordAt(base + if (elf64) 16 else 8)
                    val info = reader.readUnsignedByteAt(base + if (elf64) 4 else 12)
                    val symbolName = readString(stringHeader.offset, stringHeader.size, nameOffset)
                    if (symbolName.isNotEmpty()) {
                        result += SoSymbol(symbolName, value, size, symbolType(info and 0x0F), symbolBinding(info ushr 4))
                    }
                }
            }
            val sectionSymbols = result.distinctBy { "${it.name}:${it.value}" }.take(2000)
            if (sectionSymbols.isNotEmpty()) return sectionSymbols

            // Stripped shared libraries can omit the section table while retaining
            // the dynamic symbol table. DT_HASH carries the exact symbol count.
            val dynamicRange = findDynamicRange(headers, segments) ?: return emptyList()
            val strtabOffset = virtualToFile(readDynamicValue(dynamicRange, 5L), segments)
            val symtabOffset = virtualToFile(readDynamicValue(dynamicRange, 6L), segments)
            val entrySize = readDynamicValue(dynamicRange, 11L).coerceAtLeast(if (elf64) 24L else 16L)
            val hashOffset = virtualToFile(readDynamicValue(dynamicRange, 4L), segments)
            if (strtabOffset < 0 || symtabOffset < 0 || hashOffset < 0 || !fitsInFile(hashOffset, 8)) {
                return emptyList()
            }
            val symbolCount = u32At(hashOffset + 4).coerceAtMost(2000L).toInt()
            return (0 until symbolCount).mapNotNull { index ->
                val base = symtabOffset + index * entrySize
                if (!fitsInFile(base, if (elf64) 24L else 16L)) return@mapNotNull null
                val nameOffset = u32At(base)
                val value = wordAt(base + if (elf64) 8 else 4)
                val size = wordAt(base + if (elf64) 16 else 8)
                val info = reader.readUnsignedByteAt(base + if (elf64) 4 else 12)
                val symbolName = readString(strtabOffset, reader.length() - strtabOffset, nameOffset)
                if (symbolName.isEmpty()) null else {
                    SoSymbol(symbolName, value, size, symbolType(info and 0x0F), symbolBinding(info ushr 4))
                }
            }.distinctBy { "${it.name}:${it.value}" }
        }

        private fun findDynamicRange(
            headers: List<SectionHeader>,
            segments: List<SoSegment>
        ): DynamicRange? {
            val sectionRange = headers.firstOrNull { it.type == 6L }
                ?.let { DynamicRange(it.offset, it.size) }
            if (sectionRange != null && sectionRange.size > 0 && fitsInFile(sectionRange.offset, sectionRange.size)) {
                return sectionRange
            }
            return segments.firstOrNull { it.type == "PT_DYNAMIC" }
                ?.let { DynamicRange(it.offset, it.fileSize) }
                ?.takeIf { it.size > 0 && fitsInFile(it.offset, it.size) }
        }

        private fun readDynamicValue(range: DynamicRange, targetTag: Long): Long {
            var result = 0L
            forEachDynamic(range) { tag, value -> if (tag == targetTag) result = value }
            return result
        }

        private fun forEachDynamic(range: DynamicRange, action: (Long, Long) -> Unit) {
            val size = if (elf64) 16 else 8
            if (range.offset < 0 || range.size < size || !fitsInFile(range.offset, range.size)) return
            val count = (range.size / size).coerceAtMost(4096L).toInt()
            repeat(count) { index ->
                val base = range.offset + index * size
                val tag = wordAt(base)
                val value = wordAt(base + if (elf64) 8 else 4)
                action(tag, value)
                if (tag == 0L) return
            }
        }

        private fun virtualToFile(address: Long, segments: List<SoSegment>): Long {
            val segment = segments.firstOrNull {
                it.type == "PT_LOAD" && address >= it.address && address - it.address < it.fileSize
            } ?: return -1L
            return segment.offset + (address - segment.address)
        }

        private fun readString(offset: Long, size: Long, stringOffset: Long): String {
            if (stringOffset < 0 || stringOffset >= size || offset < 0) return ""
            val stringStart = offset + stringOffset
            if (!fitsInFile(stringStart, 1)) return ""
            val available = minOf(size - stringOffset, reader.length() - stringStart)
            if (available <= 0) return ""
            reader.seek(stringStart)
            val bytes = ByteArray(minOf(4096L, available).toInt())
            var length = 0
            while (length < bytes.size) {
                val value = reader.read()
                if (value <= 0) break
                bytes[length++] = value.toByte()
            }
            return bytes.copyOf(length).toString(Charsets.UTF_8)
        }

        private fun u32At(offset: Long): Long {
            reader.seek(offset)
            return u32()
        }

        private fun fitsInFile(offset: Long, size: Long): Boolean {
            if (offset < 0 || size < 0) return false
            val length = reader.length()
            return offset <= length && size <= length - offset
        }

        private fun u32(): Long {
            val bytes = LongArray(4) { reader.readUnsignedByte().toLong() }
            return if (order == ByteOrder.LITTLE_ENDIAN) {
                bytes[0] or (bytes[1] shl 8) or (bytes[2] shl 16) or (bytes[3] shl 24)
            } else {
                (bytes[0] shl 24) or (bytes[1] shl 16) or (bytes[2] shl 8) or bytes[3]
            }
        }

        private fun u64(): Long {
            val bytes = LongArray(8) { reader.readUnsignedByte().toLong() }
            var result = 0L
            if (order == ByteOrder.LITTLE_ENDIAN) {
                for (index in 0 until 8) result = result or (bytes[index] shl (index * 8))
            } else {
                for (index in 0 until 8) result = (result shl 8) or bytes[index]
            }
            return result
        }

        private fun RandomAccessFile.readUnsignedByteAt(offset: Long): Int {
            seek(offset)
            return readUnsignedByte()
        }
    }

    private fun sectionFlags(flags: Long): String = buildString {
        if (flags and 4L != 0L) append('X')
        if (flags and 2L != 0L) append('W')
        if (flags and 1L != 0L) append('A')
    }

    private fun segmentFlags(flags: Long): String = buildString {
        if (flags and 4L != 0L) append('R')
        if (flags and 2L != 0L) append('W')
        if (flags and 1L != 0L) append('X')
    }

    private fun elfType(type: Int): String = when (type) {
        1 -> "REL"
        2 -> "EXEC"
        3 -> "DYN"
        4 -> "CORE"
        else -> "0x${type.toString(16)}"
    }

    private fun machineName(machine: Int): String = when (machine) {
        3 -> "x86"
        8 -> "MIPS"
        40 -> "ARM"
        62 -> "x86-64"
        183 -> "AArch64"
        243 -> "RISC-V"
        else -> "Machine $machine"
    }

    private fun segmentType(type: Long): String = when (type) {
        0L -> "PT_NULL"
        1L -> "PT_LOAD"
        2L -> "PT_DYNAMIC"
        3L -> "PT_INTERP"
        4L -> "PT_NOTE"
        5L -> "PT_SHLIB"
        6L -> "PT_PHDR"
        7L -> "PT_TLS"
        0x6474e550L -> "PT_GNU_EH_FRAME"
        0x6474e551L -> "PT_GNU_STACK"
        0x6474e552L -> "PT_GNU_RELRO"
        else -> "0x${type.toString(16)}"
    }

    private fun sectionType(type: Long): String = when (type) {
        1L -> "PROGBITS"
        2L -> "SYMTAB"
        3L -> "STRTAB"
        6L -> "DYNAMIC"
        8L -> "NOBITS"
        11L -> "DYNSYM"
        else -> "0x${type.toString(16)}"
    }

    private fun symbolType(type: Int): String = when (type) {
        2 -> "FUNC"
        1 -> "OBJECT"
        3 -> "SECTION"
        4 -> "FILE"
        else -> "OTHER"
    }

    private fun symbolBinding(binding: Int): String = when (binding) {
        0 -> "LOCAL"
        1 -> "GLOBAL"
        2 -> "WEAK"
        else -> "OTHER"
    }
}

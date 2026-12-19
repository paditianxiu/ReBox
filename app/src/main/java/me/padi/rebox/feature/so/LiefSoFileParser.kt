package me.padi.rebox.feature.so

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** LIEF-backed ELF parser with the Kotlin parser as a safe fallback. */
class LiefSoFileParser(
    private val fallback: SoFileParser = ElfSoFileParser()
) : SoFileParser {
    override fun parse(file: File): SoInfo {
        if (!nativeAvailable) return fallback.parse(file)
        return runCatching { parseNative(nativeParse(file.absolutePath)) }
            .getOrElse { fallback.parse(file) }
    }

    private external fun nativeParse(path: String): String

    private fun parseNative(payload: String): SoInfo {
        val root = JSONObject(payload)
        return SoInfo(
            elfClass = root.getString("elfClass"),
            endianness = root.getString("endianness"),
            machine = root.getString("machine"),
            type = root.getString("type"),
            entryPoint = root.getLong("entryPoint"),
            soname = root.optString("soname").takeIf { it.isNotEmpty() && it != "null" },
            needed = root.getJSONArray("needed").strings(),
            sections = root.getJSONArray("sections").sections(),
            segments = root.getJSONArray("segments").segments(),
            symbols = root.getJSONArray("symbols").symbols()
        )
    }

    private fun JSONArray.strings(): List<String> = buildList(length()) {
        for (index in 0 until length()) add(getString(index))
    }

    private fun JSONArray.sections(): List<SoSection> = buildList(length()) {
        for (index in 0 until length()) {
            val item = getJSONObject(index)
            add(
                SoSection(
                    name = item.getString("name"),
                    type = item.getString("type"),
                    address = item.getLong("address"),
                    offset = item.getLong("offset"),
                    size = item.getLong("size"),
                    flags = item.getString("flags")
                )
            )
        }
    }

    private fun JSONArray.segments(): List<SoSegment> = buildList(length()) {
        for (index in 0 until length()) {
            val item = getJSONObject(index)
            add(
                SoSegment(
                    type = item.getString("type"),
                    address = item.getLong("address"),
                    offset = item.getLong("offset"),
                    fileSize = item.getLong("fileSize"),
                    memorySize = item.getLong("memorySize"),
                    flags = item.getString("flags")
                )
            )
        }
    }

    private fun JSONArray.symbols(): List<SoSymbol> = buildList(length()) {
        for (index in 0 until length()) {
            val item = getJSONObject(index)
            add(
                SoSymbol(
                    name = item.getString("name"),
                    value = item.getLong("value"),
                    size = item.getLong("size"),
                    type = item.getString("type"),
                    binding = item.getString("binding")
                )
            )
        }
    }

    private companion object {
        val nativeAvailable: Boolean = runCatching {
            System.loadLibrary("LIEF")
            System.loadLibrary("rebox_lief")
            true
        }.getOrDefault(false)
    }
}

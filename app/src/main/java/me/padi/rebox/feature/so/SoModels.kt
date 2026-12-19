package me.padi.rebox.feature.so

data class SoInfo(
    val elfClass: String,
    val endianness: String,
    val machine: String,
    val type: String,
    val entryPoint: Long,
    val soname: String?,
    val needed: List<String>,
    val sections: List<SoSection>,
    val segments: List<SoSegment>,
    val symbols: List<SoSymbol>
)

data class SoSection(
    val name: String,
    val type: String,
    val address: Long,
    val offset: Long,
    val size: Long,
    val flags: String
)

data class SoSegment(
    val type: String,
    val address: Long,
    val offset: Long,
    val fileSize: Long,
    val memorySize: Long,
    val flags: String
)

data class SoSymbol(
    val name: String,
    val value: Long,
    val size: Long,
    val type: String,
    val binding: String
)

data class SoInspectorUiState(
    val fileName: String? = null,
    val info: SoInfo? = null,
    val isLoading: Boolean = false,
    val error: String? = null
)

package com.stemit.app.model

/** Stem category produced by the separation engine. */
enum class StemType(val label: String, val fileSuffix: String, val colorHex: String) {
    VOCALS("Vocals", "vocals", "#6C63FF"),
    DRUMS("Drums", "drums", "#FF6C63"),
    INSTRUMENTS("Instruments", "instruments", "#63FF8F"),
    METALS("Metals", "metals", "#FFD763"),
    OTHER("Other Sounds", "other", "#63C8FF");

    companion object {
        fun fromSuffix(suffix: String): StemType? = entries.firstOrNull { it.fileSuffix == suffix }
    }
}

data class Stem(
    val id: String,
    val projectId: String,
    val type: StemType,
    val fileName: String,
    val durationMillis: Long,
    val sizeBytes: Long,
    val peakLevel: Float = 1f
)

data class Project(
    val id: String,
    val title: String,
    val sourceFileName: String,
    val durationMillis: Long,
    val createdAtMillis: Long,
    val stems: List<Stem> = emptyList()
) {
    val isComplete: Boolean get() = stems.isNotEmpty()
}

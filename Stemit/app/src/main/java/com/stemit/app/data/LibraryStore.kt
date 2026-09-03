package com.stemit.app.data

import android.content.Context
import com.stemit.app.audio.AudioEngine
import com.stemit.app.model.Project
import com.stemit.app.model.Stem
import com.stemit.app.model.StemType
import java.io.File
import java.util.UUID

/** File-system based library store (no network, fully offline). */
class LibraryStore(private val context: Context) {

    val rootDir: File get() = File(context.filesDir, "library").apply { mkdirs() }

    fun projectDir(id: String): File = File(rootDir, id).apply { mkdirs() }

    fun stemFile(projectId: String, type: StemType): File =
        File(projectDir(projectId), "${type.fileSuffix}.wav")

    fun sourceFile(projectId: String): File = File(projectDir(projectId), "source.bin")

    fun saveSource(projectId: String, samples: FloatArray) =
        AudioEngine.writeWav(sourceFile(projectId), samples, AudioEngine.SAMPLE_RATE)

    fun saveStem(projectId: String, type: StemType, samples: FloatArray) {
        AudioEngine.writeWav(stemFile(projectId, type), samples, AudioEngine.SAMPLE_RATE)
    }

    fun loadStem(projectId: String, type: StemType): FloatArray? {
        val f = stemFile(projectId, type)
        if (!f.exists()) return null
        return WavReader.read(f)
    }

    fun newProject(title: String, sourceName: String, durationMillis: Long): Project =
        Project(UUID.randomUUID().toString(), title, sourceName, durationMillis, System.currentTimeMillis())

    fun addStem(project: Project, type: StemType, durationMillis: Long, samples: FloatArray): Project {
        val f = stemFile(project.id, type)
        val stem = Stem(
            id = UUID.randomUUID().toString(),
            projectId = project.id,
            type = type,
            fileName = f.name,
            durationMillis = durationMillis,
            sizeBytes = f.length(),
            peakLevel = samples.maxOrNull()?.let { kotlin.math.abs(it) } ?: 1f
        )
        return project.copy(stems = project.stems + stem)
    }

    /** Exports a stem WAV to public Downloads for sharing. */
    fun exportStem(project: Project, stem: Stem): File {
        val outDir = File(context.getExternalFilesDir(null) ?: rootDir, "exports")
            .apply { mkdirs() }
        val src = stemFile(project.id, stem.type)
        val out = File(outDir, "${project.title}-${stem.type.fileSuffix}.wav")
        src.copyTo(out, overwrite = true)
        return out
    }

    fun deleteProject(project: Project) {
        projectDir(project.id).deleteRecursively()
    }
}

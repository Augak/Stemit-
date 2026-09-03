package com.stemit.app.data

import android.media.MediaExtractor
import android.media.MediaFormat
import com.stemit.app.audio.AudioEngine
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Minimal WAV reader for float samples. */
object WavReader {
    fun read(file: File): FloatArray {
        RandomAccessFile(file, "r").use { raf ->
            byteArrayOf().size // noop
            raf.seek(0)
            val riff = ByteArray(12); raf.readFully(riff)
            if (String(riff, 0, 4) != "RIFF" || String(riff, 8, 4) != "WAVE")
                return decodeFallback(file)
            var chunk = ByteArray(8)
            while (raf.filePointer < raf.length() - 8) {
                raf.readFully(chunk)
                val id = String(chunk, 0, 4)
                val size = readIntLe(chunk, 4)
                if (id == "fmt ") {
                    val fmt = ByteArray(size); raf.readFully(fmt)
                } else if (id == "data") {
                    val pcm = ByteArray(size); raf.readFully(pcm)
                    val bb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
                    val frames = pcm.size / 2
                    val samples = FloatArray(frames)
                    for (i in 0 until frames) samples[i] = bb.short / 32768f
                    return samples
                } else {
                    raf.seek(raf.filePointer + size)
                }
            }
        }
        return decodeFallback(file)
    }

    private fun readIntLe(b: ByteArray, off: Int) =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8) or
        ((b[off + 2].toInt() and 0xFF) shl 16) or ((b[off + 3].toInt() and 0xFF) shl 24)

    private fun decodeFallback(file: File): FloatArray = try {
        AudioEngine.decodeToMono(file)
    } catch (e: Exception) {
        FloatArray(0)
    }
}

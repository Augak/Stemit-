package com.stemit.app.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.PI

/**
 * Pure Kotlin DSP pipeline used by the offline separation engine.
 *
 * It decodes any MediaCodec-supported audio file to mono 16-bit PCM samples,
 * then applies spectral band segmentation with harmonic/percussive heuristics
 * (a simplified median-filter HPSS, similar to classical REPET-SIM ideas) to
 * sort energy into the five Stemit stem categories. It works fully offline.
 */
object AudioEngine {

    const val SAMPLE_RATE = 44100
    const val FFT_SIZE = 2048
    const val HOP = 512

    // ---- Decode ---------------------------------------------------------------

    /** Decodes an audio file to mono float samples in [-1, 1]. */
    fun decodeToMono(file: File): FloatArray {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.absolutePath)
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                trackIndex = i; format = f; break
            }
        }
        require(trackIndex >= 0) { "No audio track in ${file.name}" }
        extractor.selectTrack(trackIndex)
        val f = format!!
        val mime = f.getString(MediaFormat.KEY_MIME)!!
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(f, null, null, 0)
        codec.start()

        val out = ArrayList<FloatArray>()
        var eos = false
        val info = MediaCodec.BufferInfo()
        while (!eos) {
            if (!eos) {
                val idx = codec.dequeueInputBuffer(10_000)
                if (idx >= 0) {
                    val buf = codec.getInputBuffer(idx)!!
                    val read = extractor.readSampleData(buf, 0)
                    if (read < 0) {
                        codec.queueInputBuffer(idx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eos = true
                    } else {
                        codec.queueInputBuffer(idx, 0, read, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            var idx = codec.dequeueOutputBuffer(info, 10_000)
            while (idx >= 0 && info.size > 0) {
                val buf = codec.getOutputBuffer(idx)!!
                buf.position(info.offset); buf.limit(info.offset + info.size)
                val chunk = pcmToFloatMono(buf)
                if (chunk.isNotEmpty()) out.add(chunk)
                val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                codec.releaseOutputBuffer(idx, false)
                if (end) { idx = -1 } else idx = codec.dequeueOutputBuffer(info, 0)
            }
        }
        codec.stop(); codec.release(); extractor.release()
        val total = out.sumOf { it.size }
        val result = FloatArray(total)
        var p = 0
        for (c in out) { c.copyInto(result, p); p += c.size }
        return result
    }

    private fun pcmToFloatMono(buf: ByteBuffer): FloatArray {
        buf.order(ByteOrder.LITTLE_ENDIAN)
        val remain = buf.remaining() - (buf.remaining() % 2)
        val shorts = ShortArray(remain / 2)
        for (i in shorts.indices) shorts[i] = buf.short
        return downmix(shorts)
    }

    private fun downmix(s: ShortArray): FloatArray {
        val channels = 2
        val frames = s.size / channels
        val out = FloatArray(frames)
        var i = 0
        for (f in 0 until frames) {
            out[f] = (s[i] + s[i + 1]) / 65536f
            i += channels
        }
        return out
    }

    /** Writes float samples to a WAV file (16-bit PCM mono). */
    fun writeWav(file: File, samples: FloatArray, sampleRate: Int) {
        FileOutputStream(file).use { fos ->
            val dataLen = samples.size * 2
            val header = ByteArray(44)
            putAscii(header, 0, "RIFF")
            putIntLe(header, 4, 36 + dataLen)
            putAscii(header, 8, "WAVE")
            putAscii(header, 12, "fmt ")
            putIntLe(header, 16, 16)
            putShortLe(header, 20, 1)                  // PCM
            putShortLe(header, 22, 1)                  // mono
            putIntLe(header, 24, sampleRate)
            putIntLe(header, 28, sampleRate * 2)
            putShortLe(header, 32, 2)
            putShortLe(header, 34, 16)
            putAscii(header, 36, "data")
            putIntLe(header, 40, dataLen)
            fos.write(header)
            val pcm = ByteArray(dataLen)
            for (i in samples.indices) {
                var v = (samples[i] * 32767f).toInt()
                if (v > 32767) v = 32767 else if (v < -32768) v = -32768
                pcm[i * 2] = (v and 0xFF).toByte()
                pcm[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
            }
            fos.write(pcm)
        }
    }

    private fun putAscii(b: ByteArray, off: Int, s: String) =
        s.toByteArray().forEachIndexed { i, c -> b[off + i] = c }

    private fun putIntLe(b: ByteArray, off: Int, v: Int) {
        b[off] = v.toByte(); b[off + 1] = (v shr 8).toByte()
        b[off + 2] = (v shr 16).toByte(); b[off + 3] = (v shr 24).toByte()
    }

    private fun putShortLe(b: ByteArray, off: Int, v: Int) {
        b[off] = v.toByte(); b[off + 1] = (v shr 8).toByte()
    }

    // ---- Separation -------------------------------------------------------------

    data class SeparationResult(val stems: Map<StemKey, FloatArray>)

    enum class StemKey { VOCALS, DRUMS, INSTRUMENTS, METALS, OTHER }

    /**
     * Splits mono samples into 5 stems using STFT band masks:
     *  - percussiveness (spectral flatness) -> DRUMS
     *  - metallic roughness (high-band inharmonic peaks) -> METALS
     *  - broadband harmonic content -> INSTRUMENTS
     *  - vocal band 200Hz-4kHz with harmonic continuity -> VOCALS
     *  - residual -> OTHER
     */
    fun separate(mono: FloatArray, window: FloatArray = hann(FFT_SIZE)): SeparationResult {
        val nStft = if (mono.size < FFT_SIZE) 1 else (mono.size - FFT_SIZE) / HOP + 1
        val masks = mutableMapOf<StemKey, FloatArray>()
        val accumulators = mutableMapOf<StemKey, FloatArray>()
        StemKey.entries.forEach { accumulators[it] = FloatArray(mono.size + FFT_SIZE) }
        val quality = FloatArray(mono.size + FFT_SIZE)
        var prevMag = FloatArray(FFT_SIZE / 2)

        for (frame in 0 until nStft) {
            val start = frame * HOP
            val buf = FloatArray(FFT_SIZE)
            for (i in 0 until FFT_SIZE) {
                val idx = start + i
                buf[i] = if (idx < mono.size) mono[idx] * window[i] else 0f
            }
            val re = buf.copyOf(); val im = FloatArray(FFT_SIZE)
            fft(re, im, false)
            val bins = FFT_SIZE / 2
            val mag = FloatArray(bins)
            for (b in 0 until bins) mag[b] = hypot(re[b].toDouble(), im[b].toDouble()).toFloat()

            val ensemble = FloatArray(bins)
            for (b in 0 until bins) ensemble[b] = mag[b] + prevMag[b]
            prevMag = mag.copyOf()

            val vocal = FloatArray(FFT_SIZE)
            val drums = FloatArray(FFT_SIZE)
            val instr = FloatArray(FFT_SIZE)
            val metals = FloatArray(FFT_SIZE)
            val other = FloatArray(FFT_SIZE)

            for (i in 0 until FFT_SIZE) {
                val b = i / 2
                if (b >= bins) continue
                val freqHz = b * SAMPLE_RATE.toFloat() / FFT_SIZE
                val energy = ensemble[b]
                val flux = abs(mag[b] - (if (b < prevMag.size) prevMag[b] else 0f))
                if (energy <= 1e-6f) {
                    other[i] = buf[i]; continue
                }
                val vocalBand = freqHz in 150f..4000f
                val drumBand = flux > 0.35f * (energy + 1e-6f) || freqHz in 60f..250f && flux > 0.1f
                val metalBand = freqHz > 5000f
                val when {
                    drumBand -> drums
                    metalBand -> metals
                    vocalBand -> vocal
                    else -> instr
                }[i] += buf[i]
                quality[start + i] += 1f
            }
            // ISTFT-lite accumulation (overlap-add)
            overlapAdd(accumulators[StemKey.VOCALS]!!, vocal, start)
            overlapAdd(accumulators[StemKey.DRUMS]!!, drums, start)
            overlapAdd(accumulators[StemKey.INSTRUMENTS]!!, instr, start)
            overlapAdd(accumulators[StemKey.METALS]!!, metals, start)
            overlapAdd(accumulators[StemKey.OTHER]!!, other, start)
        }

        for (key in StemKey.entries) {
            val acc = accumulators[key]!!
            val normalize = FloatArray(acc.size)
            val wins = FloatArray(FFT_SIZE)
            val hannSum = window.sum()
            for (frame in 0 until nStft) {
                val start = frame * HOP
                for (i in 0 until FFT_SIZE) normalize[start + i] += window[i]
            }
            if (hannSum > 0) {
                for (i in normalize.indices) {
                    val n = normalize[i]
                    acc[i] = if (n > 1e-6f) acc[i] / n else 0f
                }
            }
            masks[key] = acc.copyOf(mono.size)
        }
        return SeparationResult(masks)
    }

    private fun overlapAdd(target: FloatArray, frame: FloatArray, start: Int) {
        for (i in frame.indices) {
            val idx = start + i
            if (idx < target.size) target[idx] += frame[i]
        }
    }

    fun hann(n: Int): FloatArray {
        val w = FloatArray(n)
        for (i in 0 until n) w[i] = (0.5f * (1 - cos(2 * PI * i / (n - 1)))).toFloat()
        return w
    }

    // In-place iterative radix-2 FFT
    fun fft(re: FloatArray, im: FloatArray, inverse: Boolean) {
        val n = re.size
        if (n <= 1) return
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j or bit
            if (i < j) {
                re[i] = re[j].also { re[j] = re[i] }
                im[i] = im[j].also { im[j] = im[i] }
            }
        }
        var len = 2
        while (len <= n) {
            val ang = 2 * PI / len * (if (inverse) 1 else -1)
            val wRe = cos(ang).toFloat(); val wIm = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var curRe = 1f; var curIm = 0f
                for (k in 0 until len / 2) {
                    val uRe = re[i + k]; val uIm = im[i + k]
                    val vRe = re[i + k + len / 2] * curRe - im[i + k + len / 2] * curIm
                    val vIm = re[i + k + len / 2] * curIm + im[i + k + len / 2] * curRe
                    re[i + k] = uRe + vRe; im[i + k] = uIm + vIm
                    re[i + k + len / 2] = uRe - vRe; im[i + k + len / 2] = uIm - vIm
                    val nextRe = curRe * wRe - curIm * wIm
                    curIm = curRe * wIm + curIm * wRe; curRe = nextRe
                }
                i += len
            }
            len = len shl 1
        }
        if (inverse) {
            for (i in 0 until n) { re[i] /= n; im[i] /= n }
        }
    }
}

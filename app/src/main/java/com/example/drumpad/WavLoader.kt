package com.example.drumpad

import kotlin.math.max
import kotlin.math.min

/**
 * Decodes a .wav file (PCM 8/16/24/32-bit or 32/64-bit float, any channel count, any sample rate)
 * into mono 16-bit PCM at 44.1 kHz, which is what the drum engine plays.
 */
object WavLoader {
    const val MAX_SECONDS = 8
    private const val OUT_RATE = DrumSynth.SAMPLE_RATE

    fun decode(b: ByteArray): ShortArray {
        require(b.size > 44 && tag(b, 0) == "RIFF" && tag(b, 8) == "WAVE") { "That is not a WAV file" }

        var fmtTag = 0
        var channels = 0
        var rate = 0
        var bits = 0
        var dataOff = -1
        var dataLen = 0

        var pos = 12L
        while (pos + 8 <= b.size) {
            val id = tag(b, pos.toInt())
            val len = le32(b, pos.toInt()).toLong() and 0xFFFFFFFFL
            val body = (pos + 8).toInt()
            if (id == "fmt " && body + 16 <= b.size) {
                fmtTag = le16(b, body)
                channels = le16(b, body + 2)
                rate = le32(b, body + 4)
                bits = le16(b, body + 14)
                if (fmtTag == 0xFFFE && len >= 26 && body + 26 <= b.size) fmtTag = le16(b, body + 24)
            } else if (id == "data") {
                dataOff = body
                dataLen = min(len, (b.size - body).toLong()).toInt()
                break
            }
            pos = body + len + (len and 1L)
        }

        require(dataOff >= 0 && channels > 0 && rate > 0) { "Damaged WAV file" }
        val supported = (fmtTag == 1 && bits in intArrayOf(8, 16, 24, 32)) ||
            (fmtTag == 3 && bits in intArrayOf(32, 64))
        require(supported) { "Unsupported WAV format. Use a normal PCM or float .wav (not MP3 / ADPCM)." }

        val bytesPer = bits / 8
        val frameSize = bytesPer * channels
        var frames = dataLen / frameSize
        require(frames > 0) { "The WAV file is empty" }
        frames = min(frames, MAX_SECONDS * rate)

        // Mix down to mono.
        val mono = FloatArray(frames)
        for (f in 0 until frames) {
            var sum = 0f
            for (c in 0 until channels) sum += sample(b, dataOff + f * frameSize + c * bytesPer, fmtTag, bits)
            mono[f] = sum / channels
        }

        // Resample to 44.1 kHz (linear interpolation).
        val out: FloatArray = if (rate == OUT_RATE) mono else {
            val n = max(1, (frames.toLong() * OUT_RATE / rate).toInt())
            FloatArray(n) { i ->
                val p = i.toDouble() * rate / OUT_RATE
                val i0 = min(p.toInt(), frames - 1)
                val i1 = min(i0 + 1, frames - 1)
                val fr = (p - i0).toFloat()
                mono[i0] + (mono[i1] - mono[i0]) * fr
            }
        }

        return ShortArray(out.size) { (out[it].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
    }

    private fun sample(b: ByteArray, o: Int, fmtTag: Int, bits: Int): Float = when {
        fmtTag == 3 && bits == 32 -> java.lang.Float.intBitsToFloat(le32(b, o))
        fmtTag == 3 -> java.lang.Double.longBitsToDouble(le32(b, o).toLong() and 0xFFFFFFFFL or (le32(b, o + 4).toLong() shl 32)).toFloat()
        bits == 8 -> ((b[o].toInt() and 0xFF) - 128) / 128f
        bits == 16 -> ((b[o + 1].toInt() shl 8) or (b[o].toInt() and 0xFF)) / 32768f
        bits == 24 -> ((b[o + 2].toInt() shl 16) or ((b[o + 1].toInt() and 0xFF) shl 8) or (b[o].toInt() and 0xFF)) / 8388608f
        else -> le32(b, o) / 2147483648f
    }

    private fun tag(b: ByteArray, o: Int) = String(b, o, 4, Charsets.ISO_8859_1)
    private fun le16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    private fun le32(b: ByteArray, o: Int) =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)
}

package com.iptvplayer.app.data

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.max

/** Mikrofondan 44.1 kHz, 16 bit, mono WAV kaydeder (ses klonu için kayıpsız kalite). */
class WavRecorder(private val file: File) {
    private val sampleRate = 44100
    private var record: AudioRecord? = null
    private var thread: Thread? = null

    @Volatile var level = 0f; private set      // 0..1 anlık ses seviyesi
    @Volatile var clipping = false; private set
    @Volatile private var running = false
    private var bytes = 0L

    val durationMs get() = bytes * 1000 / (sampleRate * 2)

    @SuppressLint("MissingPermission") // izin çağıran tarafta istenir
    fun start() {
        val min = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) throw IOException("Bu cihaz 44.1 kHz kaydı desteklemiyor.")
        val r = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, max(min, sampleRate))
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            throw IOException("Mikrofon açılamadı. Bu cihazda mikrofon olmayabilir.")
        }
        record = r
        bytes = 0
        clipping = false
        running = true
        r.startRecording()
        thread = Thread {
            RandomAccessFile(file, "rw").use { out ->
                out.setLength(0)
                out.write(ByteArray(44)) // başlık sonra yazılır
                val buf = ShortArray(2048)
                val bb = ByteArray(buf.size * 2)
                while (running) {
                    val n = r.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    var peak = 0
                    for (i in 0 until n) {
                        val v = buf[i].toInt()
                        peak = max(peak, abs(v))
                        bb[2 * i] = (v and 0xff).toByte()
                        bb[2 * i + 1] = ((v shr 8) and 0xff).toByte()
                    }
                    if (peak >= 32700) clipping = true
                    level = peak / 32768f
                    out.write(bb, 0, n * 2)
                    bytes += n * 2
                }
                writeHeader(out)
            }
        }.apply { start() }
    }

    fun stop() {
        running = false
        thread?.join(2000)
        thread = null
        record?.run { runCatching { stop() }; release() }
        record = null
        level = 0f
    }

    private fun writeHeader(out: RandomAccessFile) {
        fun le32(v: Long) = byteArrayOf((v and 0xff).toByte(), (v shr 8 and 0xff).toByte(), (v shr 16 and 0xff).toByte(), (v shr 24 and 0xff).toByte())
        fun le16(v: Int) = byteArrayOf((v and 0xff).toByte(), (v shr 8 and 0xff).toByte())
        out.seek(0)
        out.write("RIFF".toByteArray()); out.write(le32(36 + bytes)); out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray()); out.write(le32(16)); out.write(le16(1)); out.write(le16(1))
        out.write(le32(sampleRate.toLong())); out.write(le32(sampleRate * 2L)); out.write(le16(2)); out.write(le16(16))
        out.write("data".toByteArray()); out.write(le32(bytes))
    }
}

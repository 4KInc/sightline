package com.heartlinmachado.sightline.content

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.coroutineContext

/**
 * Records the microphone as 16 kHz mono 16-bit audio, in memory only, until [shouldStop]
 * returns true or [MAX_SECONDS] pass. Nothing is written to storage.
 */
object VoiceRecorder {
    const val RATE = 16_000
    const val MAX_SECONDS = 55

    @SuppressLint("MissingPermission") // the caller checks RECORD_AUDIO first
    suspend fun record(shouldStop: () -> Boolean, onSeconds: (Int) -> Unit): ByteArray = withContext(Dispatchers.IO) {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE))
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); throw IllegalStateException("No microphone.") }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(RATE / 5) // 0.1 s
        try {
            rec.startRecording()
            var lastSecond = -1
            while (coroutineContext.isActive && !shouldStop() && out.size() < RATE * 2 * MAX_SECONDS) {
                val n = rec.read(buf, 0, buf.size)
                if (n > 0) out.write(buf, 0, n)
                val s = out.size() / (RATE * 2)
                if (s != lastSecond) { lastSecond = s; withContext(Dispatchers.Main) { onSeconds(s) } }
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
        }
        out.toByteArray()
    }
}

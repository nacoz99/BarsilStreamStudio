package id.barsil.streamstudio.service

import android.media.projection.MediaProjection
import android.os.Build
import androidx.annotation.RequiresApi
import com.pedro.encoder.Frame
import com.pedro.encoder.input.audio.CustomAudioEffect
import com.pedro.encoder.input.audio.GetMicrophoneData
import com.pedro.encoder.input.sources.audio.AudioSource
import com.pedro.encoder.input.sources.audio.InternalAudioSource
import com.pedro.encoder.input.sources.audio.MicrophoneSource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Level audio nyata (0..1) dari siaran yang sedang berjalan, dibaca oleh meter di tab Audio. */
object AudioLevels {
    val mic = MutableStateFlow(0f)
    val internal = MutableStateFlow(0f)
    fun reset() { mic.value = 0f; internal.value = 0f }
}

/** Menerapkan volume/mute pada PCM 16-bit little-endian dan mengukur level puncak setelahnya. */
class LevelEffect(private val onLevel: (Float) -> Unit) : CustomAudioEffect() {
    @Volatile var gain = 1f
    @Volatile var muted = false

    override fun process(pcmBuffer: ByteArray): ByteArray {
        val g = if (muted) 0f else gain
        var peak = 0
        var i = 0
        while (i + 1 < pcmBuffer.size) {
            val s = ((pcmBuffer[i + 1].toInt() shl 8) or (pcmBuffer[i].toInt() and 0xff)).toShort().toInt()
            val v = (s * g).toInt().coerceIn(-32768, 32767)
            pcmBuffer[i] = v.toByte(); pcmBuffer[i + 1] = (v shr 8).toByte()
            val a = if (v < 0) -v else v
            if (a > peak) peak = a
            i += 2
        }
        onLevel(peak / 32768f)
        return pcmBuffer
    }
}

/**
 * Campuran mikrofon + audio internal. Dibuat sendiri karena MixAudioSource bawaan library menjumlahkan
 * per byte (bukan per sampel 16-bit) sehingga suara bisa pecah. Di sini penjumlahan per sampel dan di-clip.
 * Diikat ke jam mikrofon: setiap frame mikrofon dicampur dengan frame internal yang tersedia (kalau ada).
 */
@RequiresApi(Build.VERSION_CODES.Q)
class MixSource(
    mediaProjection: MediaProjection, micEffect: CustomAudioEffect, internalEffect: CustomAudioEffect
) : AudioSource() {
    private val mic = MicrophoneSource().apply { setAudioEffect(micEffect) }
    private val internal = InternalAudioSource(mediaProjection).apply { setAudioEffect(internalEffect) }
    private val micQ = LinkedBlockingQueue<Frame>(4)
    private val intQ = LinkedBlockingQueue<Frame>(4)
    private val scope = CoroutineScope(Dispatchers.IO)
    private var job: Job? = null
    @Volatile private var running = false

    override fun create(sampleRate: Int, isStereo: Boolean, echoCanceler: Boolean, noiseSuppressor: Boolean) =
        mic.init(sampleRate, isStereo, echoCanceler, noiseSuppressor) &&
            internal.init(sampleRate, isStereo, echoCanceler, noiseSuppressor)

    override fun start(getMicrophoneData: GetMicrophoneData) {
        this.getMicrophoneData = getMicrophoneData
        if (running) return
        micQ.clear(); intQ.clear()
        mic.start(object : GetMicrophoneData { override fun inputPCMData(frame: Frame) { micQ.offer(frame) } })
        internal.start(object : GetMicrophoneData { override fun inputPCMData(frame: Frame) { intQ.offer(frame) } })
        running = true
        job = scope.launch {
            while (running) {
                val a = micQ.poll(100, TimeUnit.MILLISECONDS) ?: continue
                val b = intQ.poll()
                val out = if (b == null) a.buffer.copyOfRange(a.offset, a.offset + a.size) else mix(a, b)
                getMicrophoneData.inputPCMData(Frame(out, 0, out.size, a.timeStamp))
            }
        }
    }

    private fun mix(a: Frame, b: Frame): ByteArray {
        val n = minOf(a.size, b.size) and 1.inv()
        val out = ByteArray(n)
        var i = 0
        while (i < n) {
            val sa = ((a.buffer[a.offset + i + 1].toInt() shl 8) or (a.buffer[a.offset + i].toInt() and 0xff)).toShort().toInt()
            val sb = ((b.buffer[b.offset + i + 1].toInt() shl 8) or (b.buffer[b.offset + i].toInt() and 0xff)).toShort().toInt()
            val m = (sa + sb).coerceIn(-32768, 32767)
            out[i] = m.toByte(); out[i + 1] = (m shr 8).toByte()
            i += 2
        }
        return out
    }

    override fun stop() {
        if (!running) return
        running = false
        getMicrophoneData = null
        job?.cancel()
        mic.stop(); internal.stop()
    }

    override fun isRunning() = running
    override fun release() { mic.release(); internal.release() }
}

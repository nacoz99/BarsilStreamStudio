package id.barsil.streamstudio.service

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.os.Build
import androidx.annotation.RequiresApi
import com.pedro.encoder.Frame
import com.pedro.encoder.input.audio.CustomAudioEffect
import com.pedro.encoder.input.audio.GetMicrophoneData
import com.pedro.encoder.input.sources.audio.AudioSource
import com.pedro.encoder.input.sources.audio.MicrophoneSource
import id.barsil.streamstudio.data.VoiceProcessor
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Level audio nyata (0..1) dari siaran yang sedang berjalan, dibaca oleh meter di tab Audio. */
object AudioLevels {
    val mic = MutableStateFlow(0f)
    val internal = MutableStateFlow(0f)
    val alert = MutableStateFlow(0f)
    /** true bila siaran yang berjalan menangkap suara HP/alert, sehingga bisa dinyalakan-matikan saat live. */
    val playback = MutableStateFlow(false)
    /** true selagi mode pantau (tanpa siaran) berjalan. */
    val monitoring = MutableStateFlow(false)
    @Volatile var duckMic = true
    /** true selagi layer video bersuara: mic tidak diredam, kalau tidak suara streamer terus mengecil. */
    @Volatile var videoSound = false
    /** true selagi Song Request memutar musik: alasan yang sama, mic tidak diredam. */
    @Volatile var musicSound = false
    fun reset() { mic.value = 0f; internal.value = 0f; alert.value = 0f; playback.value = false }
}

/** Menerapkan volume/mute pada PCM 16-bit little-endian dan mengukur level puncak setelahnya. */
class LevelEffect(private val onLevel: (Float) -> Unit) : CustomAudioEffect() {
    /** Filter suara (khusus jalur mic), diterapkan sebelum volume. */
    @Volatile var voice: VoiceProcessor? = null
    @Volatile var gain = 1f
    @Volatile var muted = false

    override fun process(pcmBuffer: ByteArray): ByteArray {
        voice?.process(pcmBuffer)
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

/** Satu jalur tangkapan suara dari HP, dibaca di thread sendiri lalu diambil pengaduk sesuai kebutuhan. */
private class Playback(private val record: AudioRecord, private val effect: LevelEffect) {
    private val queue = LinkedBlockingQueue<ByteArray>(8)
    private var rest = ByteArray(0)
    private var pos = 0
    @Volatile private var running = false
    private var thread: Thread? = null
    /** Puncak sinyal asli (sebelum volume/off) dari potongan terakhir yang diambil. */
    var peak = 0
        private set

    fun start() {
        queue.clear(); rest = ByteArray(0); pos = 0
        if (runCatching { record.startRecording() }.isFailure) return
        running = true
        thread = Thread {
            val buf = ByteArray(2048)
            while (running) {
                val n = record.read(buf, 0, buf.size)
                if (n < 0) break
                val chunk = buf.copyOf(n)
                if (!queue.offer(chunk)) { queue.poll(); queue.offer(chunk) }   // buang yang lama agar tidak telat
            }
        }.also { it.start() }
    }

    /** Ambil [size] byte (sisanya hening bila belum tersedia), sudah memuat volume dan on/off. */
    fun take(size: Int): ByteArray {
        val out = ByteArray(size)
        var filled = 0
        while (filled < size) {
            if (pos >= rest.size) { rest = queue.poll(15, TimeUnit.MILLISECONDS) ?: break; pos = 0 }
            val k = minOf(size - filled, rest.size - pos)
            System.arraycopy(rest, pos, out, filled, k)
            pos += k; filled += k
        }
        var p = 0
        var i = 0
        while (i + 1 < out.size) {
            val v = ((out[i + 1].toInt() shl 8) or (out[i].toInt() and 0xff)).toShort().toInt()
            val a = if (v < 0) -v else v
            if (a > p) p = a
            i += 2
        }
        peak = p
        return effect.process(out)
    }

    fun stop() { running = false; runCatching { record.stop() }; thread?.join(200); thread = null }
    fun release() = record.release()
}

/** Suara aplikasi lain (game, musik). */
@RequiresApi(Build.VERSION_CODES.Q)
private fun capturePhone(mp: MediaProjection, rate: Int, stereo: Boolean, appUid: Int, effect: LevelEffect) =
    capture(mp, rate, stereo, effect) {
        addMatchingUsage(AudioAttributes.USAGE_MEDIA)
        addMatchingUsage(AudioAttributes.USAGE_GAME)
        addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
        excludeUid(appUid)
    }

/** Suara widget aplikasi ini sendiri. */
@RequiresApi(Build.VERSION_CODES.Q)
private fun captureAlert(mp: MediaProjection, rate: Int, stereo: Boolean, appUid: Int, effect: LevelEffect) =
    capture(mp, rate, stereo, effect) { addMatchingUid(appUid) }

@RequiresApi(Build.VERSION_CODES.Q)
@SuppressLint("MissingPermission")
private fun capture(
    mp: MediaProjection, sampleRate: Int, isStereo: Boolean, effect: LevelEffect,
    rules: AudioPlaybackCaptureConfiguration.Builder.() -> Unit
): Playback? = runCatching {
    val mask = if (isStereo) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
    val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setSampleRate(sampleRate).setChannelMask(mask).build()
    val min = AudioRecord.getMinBufferSize(sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
    val record = AudioRecord.Builder()
        .setAudioPlaybackCaptureConfig(AudioPlaybackCaptureConfiguration.Builder(mp).apply(rules).build())
        .setAudioFormat(format).setBufferSizeInBytes(maxOf(min, 4096) * 2).build()
    if (record.state == AudioRecord.STATE_INITIALIZED) Playback(record, effect) else { record.release(); null }
}.getOrNull()

/** Menggerakkan meter Suara HP dan Alert tanpa siaran; suaranya tidak dikirim ke mana pun. */
@RequiresApi(Build.VERSION_CODES.Q)
class PlaybackMonitor(mp: MediaProjection, appUid: Int, phoneEffect: LevelEffect, alertEffect: LevelEffect) {
    private val parts = listOfNotNull(
        capturePhone(mp, 44100, true, appUid, phoneEffect), captureAlert(mp, 44100, true, appUid, alertEffect))
    val ready get() = parts.isNotEmpty()
    private val scope = CoroutineScope(Dispatchers.IO)
    private var job: Job? = null

    fun start() {
        parts.forEach { it.start() }
        job = scope.launch { while (isActive) { parts.forEach { it.take(4096) }; delay(30) } }
    }

    fun release() {
        job?.cancel()
        parts.forEach { it.stop(); it.release() }
    }
}

/**
 * Campuran tiga jalur: mikrofon, suara HP (aplikasi lain), dan alert (widget aplikasi ini).
 * Dua jalur terakhir ditangkap terpisah berdasarkan UID, jadi suara HP bisa dimatikan tanpa membuang alert.
 * Diikat ke jam mikrofon; penjumlahan per sampel 16-bit dan di-clip.
 */
@RequiresApi(Build.VERSION_CODES.Q)
class MixSource(
    private val projection: MediaProjection, micEffect: CustomAudioEffect,
    private val phoneEffect: LevelEffect, private val alertEffect: LevelEffect, private val appUid: Int,
    micMode: Int = android.media.MediaRecorder.AudioSource.DEFAULT,
    micDevice: android.media.AudioDeviceInfo? = null
) : AudioSource() {
    private val mic = MicrophoneSource(micMode).apply {
        setAudioEffect(micEffect)
        micDevice?.let { setPreferredDevice(it) }
    }
    private var phone: Playback? = null
    private var alert: Playback? = null
    val phoneReady get() = phone != null
    val alertReady get() = alert != null
    private val micQ = LinkedBlockingQueue<Frame>(4)
    private val scope = CoroutineScope(Dispatchers.IO)
    private var job: Job? = null
    @Volatile private var running = false
    private var duckUntil = 0L

    override fun create(sampleRate: Int, isStereo: Boolean, echoCanceler: Boolean, noiseSuppressor: Boolean): Boolean {
        phone = capturePhone(projection, sampleRate, isStereo, appUid, phoneEffect)
        alert = captureAlert(projection, sampleRate, isStereo, appUid, alertEffect)
        return mic.init(sampleRate, isStereo, echoCanceler, noiseSuppressor)
    }

    override fun start(getMicrophoneData: GetMicrophoneData) {
        this.getMicrophoneData = getMicrophoneData
        if (running) return
        micQ.clear()
        duckUntil = 0L
        mic.start(object : GetMicrophoneData { override fun inputPCMData(frame: Frame) { micQ.offer(frame) } })
        phone?.start(); alert?.start()
        running = true
        job = scope.launch {
            while (running) {
                val a = micQ.poll(100, TimeUnit.MILLISECONDS) ?: continue
                val out = a.buffer.copyOfRange(a.offset, a.offset + a.size)
                val phonePart = phone?.take(out.size)
                val alertPart = alert?.take(out.size)
                // Pantulan speaker tiba di mic sedikit terlambat, jadi mic tetap diredam 0,6 detik setelahnya.
                val now = System.nanoTime()
                if ((alert?.peak ?: 0) > 600) duckUntil = now + 600_000_000L
                if (AudioLevels.duckMic && !AudioLevels.videoSound && !AudioLevels.musicSound && now < duckUntil) quieten(out)
                phonePart?.let { add(out, it) }
                alertPart?.let { add(out, it) }
                getMicrophoneData.inputPCMData(Frame(out, 0, out.size, a.timeStamp))
            }
        }
    }

    private fun quieten(pcm: ByteArray) {
        var i = 0
        while (i + 1 < pcm.size) {
            val v = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xff)).toShort().toInt() / 8
            pcm[i] = v.toByte(); pcm[i + 1] = (v shr 8).toByte()
            i += 2
        }
    }

    private fun add(into: ByteArray, other: ByteArray) {
        var i = 0
        while (i + 1 < into.size) {
            val a = ((into[i + 1].toInt() shl 8) or (into[i].toInt() and 0xff)).toShort().toInt()
            val b = ((other[i + 1].toInt() shl 8) or (other[i].toInt() and 0xff)).toShort().toInt()
            val m = (a + b).coerceIn(-32768, 32767)
            into[i] = m.toByte(); into[i + 1] = (m shr 8).toByte()
            i += 2
        }
    }

    override fun stop() {
        if (!running) return
        running = false
        getMicrophoneData = null
        job?.cancel()
        mic.stop(); phone?.stop(); alert?.stop()
    }

    override fun isRunning() = running
    override fun release() { mic.release(); phone?.release(); alert?.release(); phone = null; alert = null }
}

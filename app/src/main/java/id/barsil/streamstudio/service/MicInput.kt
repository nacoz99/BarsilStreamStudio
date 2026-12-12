package id.barsil.streamstudio.service

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import id.barsil.streamstudio.data.AudioSettings

/** Daftar dan pemilihan perangkat mikrofon, serta cara membuka AudioRecord sesuai pengaturan. */
object MicInput {
    class Option(val key: String, val label: String, val device: AudioDeviceInfo)
    class Mode(val id: Int, val label: String, val hint: String)

    private fun kind(t: Int): String? = when (t) {
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Mic bawaan HP"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Headset kabel"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "Mic USB"
        else -> null   // Bluetooth sengaja tidak ada: kualitasnya kualitas telepon, tidak cocok untuk siaran.
    }

    /** Perangkat input yang sedang terpasang. Kuncinya stabil walau dicabut lalu dicolok lagi. */
    fun options(ctx: Context): List<Option> {
        val am = ctx.getSystemService(AudioManager::class.java)
        val devs = am.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.isSource && kind(it.type) != null }
        val manyBuiltin = devs.count { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC } > 1
        return devs.map { d ->
            val name = d.productName?.toString()?.takeIf { it.isNotBlank() }
            val builtin = d.type == AudioDeviceInfo.TYPE_BUILTIN_MIC
            val addr = if (android.os.Build.VERSION.SDK_INT >= 28) d.address else ""
            val key = if (builtin) "${d.type}:$addr" else "${d.type}:${name ?: ""}"
            val label = kind(d.type) + when {
                builtin && manyBuiltin && addr.isNotEmpty() -> " ($addr)"
                !builtin && name != null -> " · $name"
                else -> ""
            }
            Option(key, label, d)
        }
    }

    fun resolve(ctx: Context, key: String): AudioDeviceInfo? =
        if (key.isEmpty()) null else options(ctx).firstOrNull { it.key == key }?.device

    fun modes(ctx: Context): List<Mode> {
        val unprocessed = ctx.getSystemService(AudioManager::class.java)
            .getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        return buildList {
            add(Mode(MediaRecorder.AudioSource.MIC, "Normal (disarankan)", "Mode standar mikrofon."))
            add(Mode(MediaRecorder.AudioSource.VOICE_RECOGNITION, "Suara jernih",
                "Pengolahan suara HP dikurangi; sering lebih jernih untuk bicara."))
            add(Mode(MediaRecorder.AudioSource.CAMCORDER, "Mikrofon kamera",
                "Mic diarahkan seperti merekam video; cocok bila jarak ke HP agak jauh."))
            if (unprocessed) add(Mode(MediaRecorder.AudioSource.UNPROCESSED, "Mentah",
                "Tanpa pengolahan sama sekali; suara bisa lebih pelan, naikkan volume mic."))
            add(Mode(MediaRecorder.AudioSource.VOICE_COMMUNICATION, "Panggilan",
                "Peredam gema dan noise HP selalu aktif; suara bisa tipis."))
        }
    }

    fun shortLabel(d: AudioDeviceInfo): String = kind(d.type) ?: "mic"

    /** AudioRecord beserta efek yang menempel padanya; panggil release() setelah selesai. */
    class Handle(val record: AudioRecord, private val fx: List<AudioEffect>) {
        fun release() { fx.forEach { runCatching { it.release() } }; runCatching { record.release() } }
    }

    @SuppressLint("MissingPermission")
    fun open(ctx: Context, s: AudioSettings, rate: Int, stereo: Boolean = false): Handle? {
        val mask = if (stereo) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
        val min = AudioRecord.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return null
        val rec = runCatching {
            AudioRecord.Builder().setAudioSource(s.micMode)
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate).setChannelMask(mask).build())
                .setBufferSizeInBytes(min * 2).build()
        }.getOrNull() ?: return null
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return null }
        resolve(ctx, s.micDevice)?.let { rec.setPreferredDevice(it) }
        val fx = mutableListOf<AudioEffect>()
        if (s.echoCancel && AcousticEchoCanceler.isAvailable())
            AcousticEchoCanceler.create(rec.audioSessionId)?.let { it.setEnabled(true); fx += it }
        if (s.noiseSuppress && NoiseSuppressor.isAvailable())
            NoiseSuppressor.create(rec.audioSessionId)?.let { it.setEnabled(true); fx += it }
        return Handle(rec, fx)
    }
}

/**
 * Tes suara: merekam dengan pengaturan saat ini lalu memutarnya lewat speaker HP.
 * Bila rekaman kosong, otomatis dicoba lagi di 44,1 kHz dan tanpa peredam, lalu hasilnya dilaporkan.
 */
object MicTest {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var busy = false

    private class Take(val pcm: ShortArray, val peak: Int, val rate: Int)

    private fun capture(ctx: Context, s: AudioSettings, rate: Int, seconds: Int): Take? {
        val h = MicInput.open(ctx, s, rate) ?: return null
        val total = rate * seconds
        val pcm = ShortArray(total)
        var n = 0
        runCatching { h.record.startRecording() }
        while (n < total) {
            val r = h.record.read(pcm, n, minOf(1024, total - n))
            if (r <= 0) break
            n += r
        }
        runCatching { h.record.stop() }
        h.release()
        if (n <= 0) return null
        var p = 0
        for (i in 0 until n) { val a = kotlin.math.abs(pcm[i].toInt()); if (a > p) p = a }
        return Take(pcm.copyOf(n), p, rate)
    }

    fun run(ctx: Context, s: AudioSettings, onMessage: (String) -> Unit, onDone: () -> Unit) {
        if (busy) return
        busy = true
        Thread {
            fun say(m: String) { main.post { onMessage(m) } }
            try {
                Thread.sleep(400)   // beri waktu meter mikrofon melepas perangkat
                val silent = 50
                var take: Take? = null
                var note = ""
                say("Merekam… bicaralah")
                take = capture(ctx, s, s.sampleRate, 4)
                if ((take?.peak ?: 0) < silent && s.sampleRate != 44100) {
                    say("Tidak ada sinyal di ${s.sampleRate / 1000} kHz. Mencoba 44,1 kHz… bicaralah")
                    capture(ctx, s, 44100, 3)?.let { if (it.peak >= silent) { take = it; note = " Hanya terekam di 44,1 kHz: pilih 44,1 kHz." } }
                }
                if ((take?.peak ?: 0) < silent && (s.echoCancel || s.noiseSuppress)) {
                    say("Mencoba tanpa peredam… bicaralah")
                    capture(ctx, s.copy(echoCancel = false, noiseSuppress = false), 44100, 3)
                        ?.let { if (it.peak >= silent) { take = it; note = " Hanya terekam tanpa peredam: matikan peredam gema dan noise." } }
                }
                val t = take
                if (t == null || t.peak < silent) {
                    say("Mikrofon tidak mengirim suara (sinyal kosong). Coba mode rekam lain, atau cabut lalu colok lagi mic USB.")
                    return@Thread
                }
                val pct = t.peak * 100 / 32768
                var gain = s.micVolume
                val quiet = t.peak * gain < 3000
                if (quiet) gain = (16000f / t.peak).coerceAtMost(40f)   // agar hasil tes tetap terdengar
                for (i in t.pcm.indices) t.pcm[i] = (t.pcm[i] * gain).toInt().coerceIn(-32768, 32767).toShort()
                say("Terekam (level puncak $pct%). Memutar lewat speaker HP…")
                val rate = t.rate
                val track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(t.pcm.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
                // Saat mic USB terpasang, Android sering mengalihkan keluaran ke perangkat USB; paksa ke speaker HP.
                ctx.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { track.setPreferredDevice(it) }
                track.write(t.pcm, 0, t.pcm.size)
                track.play()
                Thread.sleep(t.pcm.size * 1000L / rate + 300)
                track.release()
                say("Selesai. Level puncak $pct%." +
                    (if (quiet) " Sinyal mic pelan: naikkan slider Mikrofon (sampai 200%) atau gain pada mic USB." else "") +
                    note + " Kalau tetap tidak terdengar, cek volume media HP.")
            } catch (e: Exception) {
                say("Tes gagal: ${e.javaClass.simpleName}")
            } finally {
                busy = false
                main.post { onDone() }
            }
        }.start()
    }
}

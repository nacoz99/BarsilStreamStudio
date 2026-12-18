package id.barsil.streamstudio.service

import android.content.Context
import android.media.MediaCodec
import android.os.Build
import androidx.annotation.RequiresApi
import com.pedro.common.AudioCodec
import com.pedro.common.ConnectChecker
import com.pedro.common.VideoCodec
import com.pedro.common.onMainThreadHandler
import com.pedro.encoder.input.sources.audio.AudioSource
import com.pedro.encoder.input.sources.video.VideoSource
import com.pedro.library.base.StreamBase
import com.pedro.library.util.streamclient.GenericStreamClient
import com.pedro.library.util.streamclient.RtmpStreamClient
import com.pedro.library.util.streamclient.RtspStreamClient
import com.pedro.library.util.streamclient.SrtStreamClient
import com.pedro.library.util.streamclient.StreamClientListener
import com.pedro.library.util.streamclient.UdpStreamClient
import com.pedro.rtmp.rtmp.RtmpClient
import com.pedro.rtsp.rtsp.RtspClient
import com.pedro.srt.srt.SrtClient
import com.pedro.udp.UdpClient
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Sama seperti GenericStream milik RootEncoder (Apache 2.0, pedroSG94), ditambah kemampuan mengirim
 * hasil encoder yang SAMA ke beberapa server RTMP sekaligus (siaran ke banyak platform).
 * Tujuan pertama (utama) memakai klien bawaan; tujuan tambahan memakai klien RTMP sendiri-sendiri.
 */
@RequiresApi(Build.VERSION_CODES.LOLLIPOP)
class BarsilStream(
    context: Context,
    private val connectChecker: ConnectChecker,
    videoSource: VideoSource,
    audioSource: AudioSource
) : StreamBase(context, videoSource, audioSource) {

    private enum class Kind { NONE, RTMP, RTSP, SRT, UDP }

    private val streamClientListener = object : StreamClientListener {
        override fun onRequestKeyframe() { requestKeyframe() }
    }
    private val rtmpClient = RtmpClient(connectChecker)
    private val rtspClient = RtspClient(connectChecker)
    private val srtClient = SrtClient(connectChecker)
    private val udpClient = UdpClient(connectChecker)
    private val streamClient = GenericStreamClient(
        RtmpStreamClient(rtmpClient, streamClientListener),
        RtspStreamClient(rtspClient, streamClientListener),
        SrtStreamClient(srtClient, streamClientListener),
        UdpStreamClient(udpClient, streamClientListener)
    )
    private var connectedType = Kind.NONE

    // ---- tujuan tambahan ----
    private class Extra(val id: String, val client: RtmpClient)
    private val extras = CopyOnWriteArrayList<Extra>()
    private var videoCodec = VideoCodec.H264
    private var audioCodec = AudioCodec.AAC
    private var audioRate = 0
    private var audioStereo = true
    private var spsCache: ByteBuffer? = null
    private var ppsCache: ByteBuffer? = null
    private var vpsCache: ByteBuffer? = null

    private fun ByteBuffer.copyBuf(): ByteBuffer {
        val d = duplicate()
        val b = ByteBuffer.allocate(d.remaining())
        b.put(d); b.flip()
        return b
    }

    /** Mulai mengirim ke satu server RTMP tambahan. Panggil setelah startStream tujuan utama. */
    fun startExtra(id: String, endPoint: String, checker: ConnectChecker) {
        val c = RtmpClient(checker)
        c.setVideoCodec(videoCodec)
        c.setAudioCodec(audioCodec)
        if (audioRate > 0) c.setAudioInfo(audioRate, audioStereo)
        spsCache?.let { c.setVideoInfo(it.duplicate(), ppsCache?.duplicate(), vpsCache?.duplicate()) }
        val resolution = getVideoResolution()
        c.setVideoResolution(resolution.width, resolution.height)
        c.setFps(getVideoFps())
        c.setReTries(5)
        extras.add(Extra(id, c))
        c.connect(endPoint)
    }

    fun extraClient(id: String): RtmpClient? = extras.firstOrNull { it.id == id }?.client

    fun stopExtras() {
        extras.forEach { runCatching { it.client.disconnect() } }
        extras.clear()
    }

    constructor(context: Context, connectChecker: ConnectChecker) :
        this(context, connectChecker, com.pedro.encoder.input.sources.video.Camera2Source(context),
            com.pedro.encoder.input.sources.audio.MicrophoneSource())

    override fun getStreamClient(): GenericStreamClient = streamClient

    override fun setVideoCodecImp(codec: VideoCodec) {
        if (codec != VideoCodec.H264 && codec != VideoCodec.H265) {
            throw IllegalArgumentException("Unsupported codec: ${codec.name}. Only H264 and H265 are supported")
        }
        videoCodec = codec
        rtmpClient.setVideoCodec(codec)
        rtspClient.setVideoCodec(codec)
        srtClient.setVideoCodec(codec)
        udpClient.setVideoCodec(codec)
    }

    override fun setAudioCodecImp(codec: AudioCodec) {
        if (codec != AudioCodec.AAC) {
            throw IllegalArgumentException("Unsupported codec: ${codec.name}. Only AAC is supported")
        }
        audioCodec = codec
        rtmpClient.setAudioCodec(codec)
        rtspClient.setAudioCodec(codec)
        srtClient.setAudioCodec(codec)
        udpClient.setAudioCodec(codec)
    }

    override fun onAudioInfoImp(sampleRate: Int, isStereo: Boolean) {
        audioRate = sampleRate; audioStereo = isStereo
        rtmpClient.setAudioInfo(sampleRate, isStereo)
        rtspClient.setAudioInfo(sampleRate, isStereo)
        srtClient.setAudioInfo(sampleRate, isStereo)
        udpClient.setAudioInfo(sampleRate, isStereo)
        extras.forEach { it.client.setAudioInfo(sampleRate, isStereo) }
    }

    override fun startStreamImp(endPoint: String) {
        streamClient.connecting(endPoint)
        if (endPoint.startsWith("rtmp", ignoreCase = true)) {
            connectedType = Kind.RTMP
            val resolution = getVideoResolution()
            rtmpClient.setVideoResolution(resolution.width, resolution.height)
            rtmpClient.setFps(getVideoFps())
            rtmpClient.connect(endPoint)
        } else if (endPoint.startsWith("rtsp", ignoreCase = true)) {
            connectedType = Kind.RTSP
            rtspClient.connect(endPoint)
        } else if (endPoint.startsWith("srt", ignoreCase = true)) {
            connectedType = Kind.SRT
            srtClient.connect(endPoint)
        } else if (endPoint.startsWith("udp", ignoreCase = true)) {
            connectedType = Kind.UDP
            udpClient.connect(endPoint)
        } else {
            onMainThreadHandler {
                connectChecker.onConnectionFailed("Unsupported protocol. Only support rtmp, rtsp and srt")
            }
        }
    }

    override fun stopStreamImp() {
        stopExtras()
        when (connectedType) {
            Kind.RTMP -> rtmpClient.disconnect()
            Kind.RTSP -> rtspClient.disconnect()
            Kind.SRT -> srtClient.disconnect()
            Kind.UDP -> udpClient.disconnect()
            else -> {}
        }
        connectedType = Kind.NONE
    }

    override fun getAudioDataImp(audioBuffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (extras.isNotEmpty()) {
            // Tiap klien membaca buffer (posisinya maju), jadi tiap tujuan tambahan memakai salinan tampilan sendiri.
            val copies = extras.map { audioBuffer.duplicate() }
            extras.forEachIndexed { i, e -> runCatching { e.client.sendAudio(copies[i], info) } }
        }
        when (connectedType) {
            Kind.RTMP -> rtmpClient.sendAudio(audioBuffer, info)
            Kind.RTSP -> rtspClient.sendAudio(audioBuffer, info)
            Kind.SRT -> srtClient.sendAudio(audioBuffer, info)
            Kind.UDP -> udpClient.sendAudio(audioBuffer, info)
            else -> {}
        }
    }

    override fun onVideoInfoImp(sps: ByteBuffer, pps: ByteBuffer?, vps: ByteBuffer?) {
        spsCache = sps.copyBuf(); ppsCache = pps?.copyBuf(); vpsCache = vps?.copyBuf()
        rtmpClient.setVideoInfo(sps, pps, vps)
        rtspClient.setVideoInfo(sps, pps, vps)
        srtClient.setVideoInfo(sps, pps, vps)
        udpClient.setVideoInfo(sps, pps, vps)
        extras.forEach { it.client.setVideoInfo(spsCache!!.duplicate(), ppsCache?.duplicate(), vpsCache?.duplicate()) }
    }

    override fun getVideoDataImp(videoBuffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (extras.isNotEmpty()) {
            val copies = extras.map { videoBuffer.duplicate() }
            extras.forEachIndexed { i, e -> runCatching { e.client.sendVideo(copies[i], info) } }
        }
        when (connectedType) {
            Kind.RTMP -> rtmpClient.sendVideo(videoBuffer, info)
            Kind.RTSP -> rtspClient.sendVideo(videoBuffer, info)
            Kind.SRT -> srtClient.sendVideo(videoBuffer, info)
            Kind.UDP -> udpClient.sendVideo(videoBuffer, info)
            else -> {}
        }
    }
}

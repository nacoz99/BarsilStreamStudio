package id.barsil.streamstudio.data

import kotlin.math.*

/** Pengaturan filter suara mic. Semua nilai netral = suara asli (filter dilewati). */
data class VoiceFx(
    val preset: String = "off",
    val lowCut: Float = 0f, val highCut: Float = 0f,                       // Hz, 0 = mati
    val bass: Float = 0f, val mid: Float = 0f, val treble: Float = 0f,      // dB, -12..12
    val gate: Float = 0f, val comp: Float = 0f,                             // 0..1
    val echo: Float = 0f, val reverb: Float = 0f, val robot: Float = 0f,    // 0..1
    val pitch: Float = 0f                                                   // semitone, -7..7
) {
    val neutral get() = copy(preset = "off") == VoiceFx()

    fun encode() = listOf(preset, lowCut, highCut, bass, mid, treble, gate, comp, echo, reverb, robot, pitch).joinToString(";")

    companion object {
        fun decode(raw: String): VoiceFx = runCatching {
            val p = raw.split(";")
            fun f(i: Int) = p[i].toFloat()
            VoiceFx(p[0], f(1), f(2), f(3), f(4), f(5), f(6), f(7), f(8), f(9), f(10), f(11))
        }.getOrDefault(VoiceFx())

        /** Filter siap pakai; urutannya dipakai juga di layar. */
        val PRESETS = listOf(
            VoiceFx(),
            VoiceFx("clear", lowCut = 90f, mid = 4f, treble = 3f, gate = 0.3f, comp = 0.3f),
            VoiceFx("podcast", lowCut = 70f, bass = 4f, mid = 2f, treble = 2f, gate = 0.35f, comp = 0.7f),
            VoiceFx("warm", lowCut = 60f, bass = 6f, mid = -1f, treble = -4f, comp = 0.3f),
            VoiceFx("deep", bass = 4f, pitch = -4f, comp = 0.3f),
            VoiceFx("chipmunk", lowCut = 120f, pitch = 6f),
            VoiceFx("robot", lowCut = 120f, robot = 0.85f, comp = 0.4f),
            VoiceFx("phone", lowCut = 400f, highCut = 3000f, mid = 6f, comp = 0.5f),
            VoiceFx("echo", echo = 0.55f),
            VoiceFx("hall", reverb = 0.7f)
        )
    }
}

/** Mengolah PCM 16-bit little-endian di tempat. [fx] boleh diganti kapan saja, termasuk saat live. */
class VoiceProcessor {
    @Volatile var fx = VoiceFx()
    @Volatile private var rate = 44100
    @Volatile private var channels = 1
    @Volatile private var dirty = true
    private var applied: VoiceFx? = null
    private var chains: List<Chain> = emptyList()

    fun configure(sampleRate: Int, stereo: Boolean) {
        rate = sampleRate; channels = if (stereo) 2 else 1; dirty = true
    }

    fun process(pcm: ByteArray) {
        val now = fx
        if (now.neutral) { applied = null; return }
        if (dirty || chains.size != channels) { dirty = false; chains = List(channels) { Chain(rate) }; applied = null }
        // Gema/pitch lama dibuang saat filter baru dinyalakan dari keadaan mati.
        if (applied == null) chains = List(channels) { Chain(rate) }
        if (applied !== now) { chains.forEach { it.set(now) }; applied = now }
        var i = 0
        var ch = 0
        while (i + 1 < pcm.size) {
            val s = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xff)).toShort() / 32768f
            val out = limit(chains[ch].run(s))
            val v = (out * 32767f).toInt().coerceIn(-32768, 32767)
            pcm[i] = v.toByte(); pcm[i + 1] = (v shr 8).toByte()
            i += 2
            ch = (ch + 1) % chains.size
        }
    }

    /** Pembatas lembut supaya boost tidak pecah. */
    private fun limit(x: Float): Float {
        val a = abs(x)
        return if (a <= 0.8f) x else sign(x) * (0.8f + 0.2f * tanh((a - 0.8f) / 0.2f))
    }

    /** Rantai efek untuk satu kanal. */
    private class Chain(private val rate: Int) {
        private var f = VoiceFx()
        private val eq = Array(5) { Biquad() }
        private var eqUsed = BooleanArray(5)

        private var gateEnv = 0f
        private var gateGain = 1f
        private var gateThreshold = 0f
        private var compEnv = 0f
        private val attack = coef(0.004f)
        private val release = coef(0.12f)

        private val window = (rate * 0.05f).toInt()
        private val ring = FloatArray(window * 2)
        private var write = 0
        private var phase = 0f
        private var step = 0f

        private var osc = 0.0
        private val echoLine = FloatArray((rate * 0.28f).toInt())
        private var echoPos = 0
        private val combs = listOf(0.0297f, 0.0371f, 0.0411f, 0.0437f).map { FloatArray((rate * it).toInt()) }
        private val combPos = IntArray(4)

        private fun coef(seconds: Float) = exp(-1f / (rate * seconds))

        fun set(n: VoiceFx) {
            f = n
            eqUsed = booleanArrayOf(n.lowCut > 0f, n.highCut > 0f, n.bass != 0f, n.mid != 0f, n.treble != 0f)
            if (eqUsed[0]) eq[0].pass(rate, n.lowCut, high = true)
            if (eqUsed[1]) eq[1].pass(rate, n.highCut, high = false)
            if (eqUsed[2]) eq[2].shelf(rate, 200f, n.bass, low = true)
            if (eqUsed[3]) eq[3].peak(rate, 2500f, n.mid, 0.9f)
            if (eqUsed[4]) eq[4].shelf(rate, 6000f, n.treble, low = false)
            gateThreshold = 10f.pow((-60f + 30f * n.gate) / 20f)
            step = 1f - 2f.pow(n.pitch / 12f)
        }

        fun run(input: Float): Float {
            var x = input
            if (f.gate > 0f) {
                gateEnv = max(abs(x), gateEnv * release)
                val target = if (gateEnv > gateThreshold) 1f else 0.06f
                gateGain = target + (gateGain - target) * (if (target > gateGain) attack else release)
                x *= gateGain
            }
            if (f.pitch != 0f) x = shift(x)
            for (i in eq.indices) if (eqUsed[i]) x = eq[i].run(x)
            if (f.comp > 0f) {
                val a = abs(x)
                compEnv = a + (compEnv - a) * (if (a > compEnv) attack else release)
                val threshold = 0.125f   // sekitar -18 dB
                if (compEnv > threshold) x *= (compEnv / threshold).pow(1f / (1f + 3f * f.comp) - 1f)
                x *= 1f + f.comp   // kompensasi volume, sampai +6 dB
            }
            if (f.robot > 0f) {
                osc += 2.0 * PI * 55.0 / rate
                if (osc > 2.0 * PI) osc -= 2.0 * PI
                x = x * (1f - f.robot) + x * sin(osc).toFloat() * f.robot * 1.6f
            }
            if (f.echo > 0f) {
                val old = echoLine[echoPos]
                echoLine[echoPos] = x + old * (0.2f + 0.35f * f.echo)
                echoPos = (echoPos + 1) % echoLine.size
                x += old * f.echo * 0.8f
            }
            if (f.reverb > 0f) {
                var wet = 0f
                for (c in combs.indices) {
                    val line = combs[c]
                    val old = line[combPos[c]]
                    line[combPos[c]] = x + old * 0.77f
                    combPos[c] = (combPos[c] + 1) % line.size
                    wet += old
                }
                x += wet * 0.22f * f.reverb
            }
            return x
        }

        /** Pengubah nada dengan dua pembacaan tunda yang saling menutupi. */
        private fun shift(x: Float): Float {
            ring[write] = x
            phase += step
            if (phase < 0f) phase += window
            if (phase >= window) phase -= window
            fun tap(delay: Float): Float {
                var p = write - delay
                if (p < 0f) p += ring.size
                val i = p.toInt()
                val frac = p - i
                val a = ring[i % ring.size]
                val b = ring[(i + 1) % ring.size]
                return (a + (b - a) * frac) * sin(PI.toFloat() * delay / window)
            }
            val out = tap(phase) + tap((phase + window / 2f) % window)
            write = (write + 1) % ring.size
            return out
        }
    }

    /** Filter biquad (rumus RBJ Audio EQ Cookbook). */
    private class Biquad {
        private var b0 = 1f; private var b1 = 0f; private var b2 = 0f; private var a1 = 0f; private var a2 = 0f
        private var z1 = 0f; private var z2 = 0f

        private fun set(n0: Double, n1: Double, n2: Double, d0: Double, d1: Double, d2: Double) {
            b0 = (n0 / d0).toFloat(); b1 = (n1 / d0).toFloat(); b2 = (n2 / d0).toFloat()
            a1 = (d1 / d0).toFloat(); a2 = (d2 / d0).toFloat()
        }

        fun pass(rate: Int, hz: Float, high: Boolean) {
            val w = 2 * PI * hz / rate
            val c = cos(w); val al = sin(w) / (2 * 0.707)
            val k = if (high) (1 + c) else (1 - c)
            set(k / 2, if (high) -k else k, k / 2, 1 + al, -2 * c, 1 - al)
        }

        fun peak(rate: Int, hz: Float, db: Float, q: Float) {
            val w = 2 * PI * hz / rate
            val g = 10.0.pow(db / 40.0); val al = sin(w) / (2 * q)
            set(1 + al * g, -2 * cos(w), 1 - al * g, 1 + al / g, -2 * cos(w), 1 - al / g)
        }

        fun shelf(rate: Int, hz: Float, db: Float, low: Boolean) {
            val w = 2 * PI * hz / rate
            val g = 10.0.pow(db / 40.0); val c = cos(w)
            val k = 2 * sqrt(g) * sin(w) / 2 * sqrt(2.0)
            val s = if (low) 1.0 else -1.0
            set(g * ((g + 1) - s * (g - 1) * c + k), s * 2 * g * ((g - 1) - s * (g + 1) * c), g * ((g + 1) - s * (g - 1) * c - k),
                (g + 1) + s * (g - 1) * c + k, -s * 2 * ((g - 1) + s * (g + 1) * c), (g + 1) + s * (g - 1) * c - k)
        }

        fun run(x: Float): Float {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }
}

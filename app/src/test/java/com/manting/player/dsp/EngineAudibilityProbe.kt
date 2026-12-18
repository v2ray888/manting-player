package com.manting.player.dsp

import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/** 探针：把同一段合成信号分别送进「原声」和「超重低音」，看输出到底有没有变化。 */
class EngineAudibilityProbe {

    private fun signal(frames: Int): FloatArray {
        val out = FloatArray(frames * 2)
        val fs = 44100.0
        for (i in 0 until frames) {
            val t = i / fs
            var v = 0.0
            v += 0.30 * sin(2 * PI * 60 * t)
            v += 0.25 * sin(2 * PI * 200 * t)
            v += 0.20 * sin(2 * PI * 1000 * t)
            v += 0.10 * sin(2 * PI * 6000 * t)
            out[i * 2] = v.toFloat()
            out[i * 2 + 1] = v.toFloat()
        }
        return out
    }

    private fun run(p: EffectParams): FloatArray {
        val engine = DspEngine()
        engine.configure(44100, 2)
        engine.setParams(p)
        engine.requestReapply()
        val frames = 44100
        val buf = signal(frames)
        // 分块推进，模拟真实回调
        val chunk = 1024
        var off = 0
        while (off < frames) {
            val n = minOf(chunk, frames - off)
            val sub = FloatArray(n * 2)
            System.arraycopy(buf, off * 2, sub, 0, n * 2)
            engine.process(sub, n, 2)
            System.arraycopy(sub, 0, buf, off * 2, n * 2)
            off += n
        }
        return buf
    }

    private fun rms(a: FloatArray): Double {
        var s = 0.0
        for (v in a) s += v.toDouble() * v
        return sqrt(s / a.size)
    }

    private fun lowEnergy(a: FloatArray): Double {
        // 一阶低通（约 150Hz）后的能量
        var y = 0.0
        val k = 0.02
        var s = 0.0
        for (v in a) {
            y += k * (v - y)
            s += y * y
        }
        return sqrt(s / a.size)
    }

    private fun diff(a: FloatArray, b: FloatArray): Double {
        var s = 0.0
        for (i in a.indices) s += (a[i] - b[i]).toDouble() * (a[i] - b[i])
        return sqrt(s / a.size)
    }

    @Test
    fun probe() {
        val flat = run(EffectParams(enabled = true, presetId = "flat"))
        val bass = run(EffectParams(
            enabled = true, presetId = "superbass",
            eqGains = listOf(4.5f, 5f, 3.5f, 1.5f, 0f, -1f, -0.5f, 0f, 0.5f, 0f),
            bassBoost = 1f, clarity = 0f, width = -0.05f, surround = 0f,
            reverb = 0f, compressor = 0.45f, loudness = 0.12f, warmth = 0.12f, gainDb = -2f
        ))
        val surround = run(EffectParams(
            enabled = true, presetId = "360",
            width = 0.9f, surround = 0.8f, reverb = 0.25f, compressor = 0.2f
        ))
        println("PROBE flat   rms=%.5f low=%.5f".format(rms(flat), lowEnergy(flat)))
        println("PROBE bass   rms=%.5f low=%.5f diff=%.5f".format(rms(bass), lowEnergy(bass), diff(flat, bass)))
        println("PROBE 360    rms=%.5f low=%.5f diff=%.5f".format(rms(surround), lowEnergy(surround), diff(flat, surround)))
    }
}

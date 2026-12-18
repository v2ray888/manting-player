package com.manting.player.dsp

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** 逐项确认每个可调参数、每个内置预设都真的作用于音频输出。 */
class DspEffectCoverageTest {
    private val fs = 48000

    private fun render(params: EffectParams, input: FloatArray, ch: Int = 2, block: Int = 512): FloatArray {
        val e = DspEngine()
        e.configure(fs, ch)
        e.setParams(params)
        val out = input.copyOf()
        val frames = out.size / ch
        var off = 0
        while (off < frames) {
            val n = minOf(block, frames - off)
            val buf = out.copyOfRange(off * ch, (off + n) * ch)
            e.process(buf, n, ch)
            System.arraycopy(buf, 0, out, off * ch, n * ch)
            off += n
        }
        return out
    }

    private fun rms(b: FloatArray, ch: Int = 2, channel: Int = 0, from: Int = 0, to: Int = b.size / ch): Double {
        var acc = 0.0; var n = 0
        for (i in from until to) { val v = b[i * ch + channel].toDouble(); acc += v * v; n++ }
        return sqrt(acc / n.coerceAtLeast(1))
    }

    private fun dbDiff(a: FloatArray, b: FloatArray, ch: Int = 2, from: Int = 0, to: Int = a.size / ch): Double =
        20 * log10((rms(a, ch, 0, from, to) + 1e-12) / (rms(b, ch, 0, from, to) + 1e-12))

    /** 模拟真实音乐的混合测试信号（含低频/人声/高频 + 左右声道略有差异）。 */
    private fun musicLike(frames: Int): FloatArray {
        val b = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val t = i.toDouble() / fs
            val common = 0.14 * sin(2 * PI * 70 * t) + 0.12 * sin(2 * PI * 320 * t) + 0.12 * sin(2 * PI * 1000 * t) +
                0.08 * sin(2 * PI * 2800 * t) + 0.05 * sin(2 * PI * 8000 * t)
            val side = 0.05 * sin(2 * PI * 1500 * t)
            b[i * 2] = (common + side).toFloat()
            b[i * 2 + 1] = (common - side).toFloat()
        }
        return b
    }

    private fun maxAbsDiff(a: FloatArray, b: FloatArray): Double {
        var m = 0.0
        for (i in a.indices) m = kotlin.math.max(m, abs(a[i] - b[i]).toDouble())
        return m
    }

    @Test
    fun everyPresetActuallyChangesTheSound() {
        val frames = fs * 2
        val input = musicLike(frames)
        val flat = render(EffectParams(enabled = true, presetId = "flat"), input)
        val presets = Presets.soundPresets
        println("preset count = ${presets.size}")
        assertTrue("预设应覆盖 12 个以上", presets.size >= 12)
        val seen = HashSet<String>()
        for (p in presets) {
            assertTrue("预设 id 重复: ${p.id}", seen.add(p.id))
            val out = render(p.params.copy(enabled = true, presetId = p.id), input)
            assertTrue("${p.name} 出现非有限值", out.all { it.isFinite() })
            assertTrue("${p.name} 超过限幅上限", out.all { abs(it) <= DspEngine.LIMIT_CEILING + 1e-4f })
            val diff = maxAbsDiff(out, flat)
            val level = dbDiff(out, flat, from = fs / 2, to = frames)
            println("%-12s %-10s maxDiff=%.4f levelDelta=%.2fdB".format(p.id, p.name, diff, level))
            assertTrue("${p.name}(${p.id}) 与平直输出几乎无差别 maxDiff=$diff", diff > 0.02)
        }
    }

    @Test
    fun widthNarrowsAndWidensSideSignal() {
        val frames = fs
        val input = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val s = (0.2 * sin(2 * PI * 2000.0 * i / fs)).toFloat()
            input[i * 2] = s; input[i * 2 + 1] = -s // 纯 side 信号
        }
        val wide = render(EffectParams(enabled = true, presetId = "custom", width = 1f), input)
        val narrow = render(EffectParams(enabled = true, presetId = "custom", width = -1f), input)
        val dry = render(EffectParams(enabled = true, presetId = "custom", width = 0f), input)
        val wideDb = dbDiff(wide, dry, from = fs / 2, to = frames)
        val narrowDb = dbDiff(narrow, dry, from = fs / 2, to = frames)
        println("width: wide=${"%.2f".format(wideDb)}dB narrow=${"%.2f".format(narrowDb)}dB")
        assertTrue("width=1 应加宽 side，实际 $wideDb dB", wideDb > 3.0)
        assertTrue("width=-1 应收窄 side，实际 $narrowDb dB", narrowDb < -8.0)
    }

    @Test
    fun loudnessCompensatesQuietBassAndTreble() {
        val frames = fs * 3
        val lowIn = FloatArray(frames * 2)
        val highIn = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val l = (0.03 * sin(2 * PI * 80.0 * i / fs)).toFloat()
            val h = (0.03 * sin(2 * PI * 10000.0 * i / fs)).toFloat()
            lowIn[i * 2] = l; lowIn[i * 2 + 1] = l
            highIn[i * 2] = h; highIn[i * 2 + 1] = h
        }
        val p = EffectParams(enabled = true, presetId = "custom", loudness = 1f)
        val lowOut = render(p, lowIn)
        val highOut = render(p, highIn)
        val lowDb = dbDiff(lowOut, lowIn, from = fs, to = frames)
        val highDb = dbDiff(highOut, highIn, from = fs, to = frames)
        println("loudness: 80Hz=${"%.2f".format(lowDb)}dB 10kHz=${"%.2f".format(highDb)}dB")
        assertTrue("等响补偿应抬升小音量低频，实际 $lowDb dB", lowDb > 1.5)
        assertTrue("等响补偿应抬升小音量高频，实际 $highDb dB", highDb > 0.5)
    }

    @Test
    fun reverbSizeAndDampChangeTheTail() {
        val frames = fs * 2
        val input = FloatArray(frames * 2)
        for (i in 0 until fs / 4) {
            val s = (0.4 * sin(2 * PI * 440.0 * i / fs) * kotlin.math.exp(-i / (fs * 0.05))).toFloat()
            input[i * 2] = s; input[i * 2 + 1] = s
        }
        val small = render(EffectParams(enabled = true, presetId = "custom", reverb = 0.9f, reverbSize = 0.2f, reverbDamp = 0.3f), input)
        val big = render(EffectParams(enabled = true, presetId = "custom", reverb = 0.9f, reverbSize = 0.95f, reverbDamp = 0.3f), input)
        val bright = render(EffectParams(enabled = true, presetId = "custom", reverb = 0.9f, reverbSize = 0.8f, reverbDamp = 0.1f), input)
        val dark = render(EffectParams(enabled = true, presetId = "custom", reverb = 0.9f, reverbSize = 0.8f, reverbDamp = 0.9f), input)
        val smallTail = rms(small, from = fs, to = frames)
        val bigTail = rms(big, from = fs, to = frames)
        val dampDiff = maxAbsDiff(bright, dark)
        println("reverb: smallTail=$smallTail bigTail=$bigTail dampDiff=$dampDiff")
        assertTrue("reverbSize 增大应加长混响尾音", bigTail > smallTail * 1.2)
        assertTrue("reverbDamp 应改变尾音音色", dampDiff > 0.005)
    }

    @Test
    fun masterSwitchOffMeansPureBypassEvenWithPresetSelected() {
        val input = musicLike(fs)
        val out = render(Presets.soundById("edm")!!.params.copy(enabled = false, presetId = "edm"), input)
        assertTrue("总开关关闭时应 1:1 透传", maxAbsDiff(out, input) == 0.0)
    }

    @Test
    fun lowerSystemVolumeTriggersMoreLoudnessCompensation() {
        val frames = fs * 3
        val lowIn = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val l = (0.03 * sin(2 * PI * 80.0 * i / fs)).toFloat()
            lowIn[i * 2] = l; lowIn[i * 2 + 1] = l
        }
        val p = EffectParams(enabled = true, presetId = "custom", loudness = 1f)
        fun renderAt(vol: Float): FloatArray {
            val e = DspEngine()
            e.configure(fs, 2)
            e.setSystemVolume(vol)
            e.setParams(p)
            val out = lowIn.copyOf()
            var off = 0
            while (off < frames) {
                val n = minOf(512, frames - off)
                val buf = out.copyOfRange(off * 2, (off + n) * 2)
                e.process(buf, n, 2)
                System.arraycopy(buf, 0, out, off * 2, n * 2)
                off += n
            }
            return out
        }
        val full = renderAt(1f)
        val low = renderAt(0.2f)
        val delta = dbDiff(low, full, from = fs, to = frames)
        println("system volume 20%% vs 100%% loudness delta = ${"%.2f".format(delta)} dB")
        assertTrue("低音量下应比满音量多补偿低频，实际 $delta dB", delta > 0.9)
    }

    @Test
    fun speakerProfileBoostsPresenceAndBluetoothTamesAir() {
        val frames = fs
        val input = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val s = (0.1 * sin(2 * PI * 2800.0 * i / fs)).toFloat()
            input[i * 2] = s; input[i * 2 + 1] = s
        }
        fun renderProfile(profile: Int): FloatArray {
            val e = DspEngine(); e.configure(fs, 2)
            e.setOutputProfile(profile)
            e.setParams(EffectParams(enabled = true, presetId = "custom", clarity = 1f))
            val out = input.copyOf()
            var off = 0
            while (off < frames) {
                val n = minOf(512, frames - off)
                val buf = out.copyOfRange(off * 2, (off + n) * 2)
                e.process(buf, n, 2)
                System.arraycopy(buf, 0, out, off * 2, n * 2)
                off += n
            }
            return out
        }
        val neutral = renderProfile(DspEngine.PROFILE_DEFAULT)
        val speaker = renderProfile(DspEngine.PROFILE_SPEAKER)
        val bt = renderProfile(DspEngine.PROFILE_BLUETOOTH)
        val spDiff = dbDiff(speaker, neutral, from = fs / 2, to = frames)
        val btDiff = dbDiff(bt, neutral, from = fs / 2, to = frames)
        println("device profile 2.8kHz: speaker=$spDiff dB bt=$btDiff dB")
        assertTrue("外放应比中性多抬人声存在感，实际 $spDiff dB", spDiff > 0.3)
        assertTrue("蓝牙应比中性更收一点高频，实际 $btDiff dB", btDiff < 0.1)
    }
}

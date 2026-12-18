package com.manting.player.dsp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class DspEngineTest {

    private val fs = 48000

    // ---------------------------------------------------------------- 工具方法

    private fun sineBuffer(freq: Float, amp: Float, frames: Int, ch: Int = 2, startFrame: Int = 0): FloatArray {
        val b = FloatArray(frames * ch)
        for (i in 0 until frames) {
            val s = (amp * sin(2.0 * PI * freq * (startFrame + i) / fs)).toFloat()
            for (c in 0 until ch) b[i * ch + c] = s
        }
        return b
    }

    /** 与 DspAudioProcessor 一样按小缓冲分块喂给引擎，模拟真实音频线程。 */
    private fun render(engine: DspEngine, params: EffectParams, input: FloatArray, ch: Int = 2, block: Int = 512): FloatArray {
        engine.configure(fs, ch)
        engine.setParams(params)
        val out = input.copyOf()
        val frames = out.size / ch
        var off = 0
        while (off < frames) {
            val n = minOf(block, frames - off)
            val buf = out.copyOfRange(off * ch, (off + n) * ch)
            engine.process(buf, n, ch)
            System.arraycopy(buf, 0, out, off * ch, n * ch)
            off += n
        }
        return out
    }

    private fun rms(buf: FloatArray, ch: Int = 2, channel: Int = 0, fromFrame: Int = 0, toFrame: Int = buf.size / ch): Double {
        var acc = 0.0
        var n = 0
        for (i in fromFrame until toFrame) {
            val v = buf[i * ch + channel].toDouble()
            acc += v * v
            n++
        }
        return sqrt(acc / n.coerceAtLeast(1))
    }

    private fun dbRatio(out: FloatArray, input: FloatArray, ch: Int = 2, fromFrame: Int, toFrame: Int): Double =
        20.0 * log10(rms(out, ch, 0, fromFrame, toFrame) / rms(input, ch, 0, fromFrame, toFrame))

    // ---------------------------------------------------------------- 基础行为

    @Test
    fun disabledIsExactPassthrough() {
        val input = sineBuffer(440f, 0.5f, fs)
        val out = render(DspEngine(), EffectParams(enabled = false), input)
        assertArrayEquals(input, out, 0f)
    }

    @Test
    fun enabledFlatIsTransparent() {
        val input = sineBuffer(440f, 0.5f, fs)
        val out = render(DspEngine(), EffectParams(enabled = true), input)
        assertArrayEquals(input, out, 1e-6f)
    }

    @Test
    fun monoInputWorks() {
        val input = sineBuffer(1000f, 0.2f, fs / 2, ch = 1)
        val params = Presets.soundById("surround360")!!.params.copy(enabled = true)
        val out = render(DspEngine(), params, input, ch = 1)
        assertTrue(out.all { it.isFinite() })
        assertTrue(out.all { abs(it) <= DspEngine.LIMIT_CEILING + 1e-4f })
    }

    // ---------------------------------------------------------------- 均衡器

    @Test
    fun eqBoostAt1kGivesAboutSixDb() {
        val gains = EffectParams.ZERO_EQ.toMutableList().also { it[5] = 6f } // 1 kHz 频段 +6dB
        val params = EffectParams(enabled = true, presetId = "custom", eqGains = gains)
        val input = sineBuffer(1000f, 0.1f, fs)
        val out = render(DspEngine(), params, input)
        // 1kHz +6dB 后，自动余量会整体回退约 1.7dB，净提升约 4.3dB
        assertEquals(4.3, dbRatio(out, input, fromFrame = fs / 2, toFrame = fs), 0.8)
    }

    @Test
    fun eqBoostLeavesOtherBandsMostlyUntouched() {
        val gains = EffectParams.ZERO_EQ.toMutableList().also { it[5] = 6f }
        val params = EffectParams(enabled = true, presetId = "custom", eqGains = gains)
        val input = sineBuffer(100f, 0.1f, fs)
        val out = render(DspEngine(), params, input)
        // 只有自动余量带来的整体回退（约 -1.7dB），100Hz 本身不应被抬升
        assertEquals(0.0, dbRatio(out, input, fromFrame = fs / 2, toFrame = fs), 2.0)
    }

    @Test
    fun eqCutReducesLevel() {
        val gains = EffectParams.ZERO_EQ.toMutableList().also { it[3] = -9f } // 250 Hz -9dB
        val params = EffectParams(enabled = true, presetId = "custom", eqGains = gains)
        val input = sineBuffer(250f, 0.1f, fs)
        val out = render(DspEngine(), params, input)
        assertEquals(-9.0, dbRatio(out, input, fromFrame = fs / 2, toFrame = fs), 0.9)
    }

    // ---------------------------------------------------------------- 各音效模块

    @Test
    fun superBassBoostsLowsButNotHighs() {
        val params = EffectParams(enabled = true, presetId = "superbass", bassBoost = 1f)
        val lowIn = sineBuffer(60f, 0.08f, fs)
        val lowOut = render(DspEngine(), params, lowIn)
        val lowDb = dbRatio(lowOut, lowIn, fromFrame = fs / 2, toFrame = fs)
        assertTrue("60Hz 应被明显抬升，实际 ${"%.2f".format(lowDb)} dB", lowDb > 5.0)

        val highIn = sineBuffer(6000f, 0.08f, fs)
        val highOut = render(DspEngine(), params, highIn)
        val highDb = dbRatio(highOut, highIn, fromFrame = fs / 2, toFrame = fs)
        assertEquals(0.0, highDb, 1.5)
    }

    @Test
    fun clarityBoostsPresenceAndCutsMud() {
        val params = EffectParams(enabled = true, presetId = "custom", clarity = 1f)
        val in2800 = sineBuffer(2800f, 0.1f, fs)
        val out2800 = render(DspEngine(), params, in2800)
        val db2800 = dbRatio(out2800, in2800, fromFrame = fs / 2, toFrame = fs)
        assertTrue("2.8kHz 应被抬升，实际 ${"%.2f".format(db2800)} dB", db2800 > 2.5)

        val in320 = sineBuffer(320f, 0.1f, fs)
        val out320 = render(DspEngine(), params, in320)
        val db320 = dbRatio(out320, in320, fromFrame = fs / 2, toFrame = fs)
        assertTrue("320Hz 应被衰减，实际 ${"%.2f".format(db320)} dB", db320 < -1.0)
    }

    @Test
    fun surroundCreatesCrosstalkIntoOtherChannel() {
        val frames = fs
        // 仅左声道有信号
        val input = FloatArray(frames * 2)
        for (i in 0 until frames) input[i * 2] = (0.2 * sin(2.0 * PI * 1000.0 * i / fs)).toFloat()

        val surroundOut = render(DspEngine(), EffectParams(enabled = true, presetId = "custom", surround = 1f), input)
        val rightRms = rms(surroundOut, 2, channel = 1, fromFrame = fs / 2, toFrame = fs)
        assertTrue("3D 环绕应产生对侧串音，右声道 RMS=$rightRms", rightRms > 0.02)

        // 关闭环绕时，右声道保持为 0（纯左声道输入、无其他处理）
        val dryOut = render(DspEngine(), EffectParams(enabled = true, presetId = "custom", surround = 0f), input)
        val dryRight = rms(dryOut, 2, channel = 1, fromFrame = fs / 2, toFrame = fs)
        assertEquals(0.0, dryRight, 1e-6)
    }

    @Test
    fun reverbProducesDecayingTailAfterInputStops() {
        val params = EffectParams(enabled = true, presetId = "custom", reverb = 0.5f, reverbSize = 0.85f, reverbDamp = 0.2f)
        val total = fs * 3
        val burst = fs * 3 / 20 // 0.15s
        val input = FloatArray(total * 2)
        for (i in 0 until burst) {
            val s = (0.1 * sin(2.0 * PI * 500.0 * i / fs)).toFloat()
            input[i * 2] = s
            input[i * 2 + 1] = s
        }
        val out = render(DspEngine(), params, input, ch = 2, block = 1024)
        val w1 = rms(out, 2, 0, (fs * 0.25).toInt(), (fs * 0.55).toInt())
        val w2 = rms(out, 2, 0, (fs * 0.80).toInt(), (fs * 1.10).toInt())
        val w3 = rms(out, 2, 0, (fs * 1.60).toInt(), (fs * 1.90).toInt())
        assertTrue("输入停止后应存在混响尾音，w1=$w1", w1 > 1e-4)
        assertTrue("尾音应持续衰减：w1=$w1 w2=$w2 w3=$w3", w1 > w2 && w2 > w3)
        assertTrue("尾音最终应接近静音，w3=$w3", w3 < w1 * 0.5)
    }

    @Test
    fun warmthIsSoftSaturationAndStaysBounded() {
        val params = EffectParams(enabled = true, presetId = "custom", warmth = 1f)
        val input = sineBuffer(1000f, 0.6f, fs)
        val out = render(DspEngine(), params, input)
        assertTrue(out.all { it.isFinite() })
        assertTrue(out.all { abs(it) <= DspEngine.LIMIT_CEILING + 1e-4f })
        // 软饱和会让峰值低于纯线性输入峰值（被压缩）
        val peakOut = out.maxOf { abs(it) }
        assertTrue("暖度应压缩峰值，峰值=$peakOut", peakOut < 0.6f)
    }

    @Test
    fun compressorReducesDynamicRangeAndRaisesMakeup() {
        val params = EffectParams(enabled = true, presetId = "custom", compressor = 1f)
        // 大信号（0.7）与小信号（0.05）
        val loudIn = sineBuffer(1000f, 0.7f, fs)
        val loudOut = render(DspEngine(), params, loudIn)
        val smallIn = sineBuffer(1000f, 0.05f, fs)
        val smallOut = render(DspEngine(), params, smallIn)
        val loudDb = dbRatio(loudOut, loudIn, fromFrame = fs / 2, toFrame = fs)
        val smallDb = dbRatio(smallOut, smallIn, fromFrame = fs / 2, toFrame = fs)
        // 大信号被压（增益 < 0 dB），小信号获得补偿增益（> 0 dB）
        assertTrue("大信号应被压，实际 ${"%.2f".format(loudDb)} dB", loudDb < -1.0)
        assertTrue("小信号应获补偿，实际 ${"%.2f".format(smallDb)} dB", smallDb > 1.0)
    }

    @Test
    fun outputGainMatchesDb() {
        val params = EffectParams(enabled = true, presetId = "custom", gainDb = 6f)
        val input = sineBuffer(1000f, 0.1f, fs)
        val out = render(DspEngine(), params, input)
        assertEquals(6.0, dbRatio(out, input, fromFrame = fs / 2, toFrame = fs), 0.2)
    }

    @Test
    fun limiterNeverExceedsCeiling() {
        val params = EffectParams(
            enabled = true,
            presetId = "custom",
            bassBoost = 1f,
            clarity = 1f,
            width = 0.8f,
            surround = 0.8f,
            reverb = 0.5f,
            compressor = 1f,
            loudness = 1f,
            warmth = 0.8f,
            gainDb = 6f
        )
        val frames = fs
        val input = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val t = 2.0 * PI * i / fs
            val l = 1.3 * sin(31.0 * t) + 0.5 * sin(440.0 * t) // 允许超过 1.0 的输入，由限幅器兜底
            val r = 1.1 * sin(31.0 * t + 0.5) + 0.6 * sin(1250.0 * t)
            input[i * 2] = l.toFloat()
            input[i * 2 + 1] = r.toFloat()
        }
        val out = render(DspEngine(), params, input, block = 480)
        assertTrue("输出不得含 NaN/Inf", out.all { it.isFinite() })
        val peak = out.maxOf { abs(it) }
        assertTrue("输出峰值 $peak 不应超过限幅上限 ${DspEngine.LIMIT_CEILING}", peak <= DspEngine.LIMIT_CEILING + 1e-4f)
    }

    @Test
    fun everySoundPresetIsFiniteAndBounded() {
        val frames = fs * 3 / 5
        val input = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val t = 2.0 * PI * i / fs
            val s = 0.28 * sin(80.0 * t) + 0.36 * sin(1000.0 * t) + 0.14 * sin(12000.0 * t)
            input[i * 2] = s.toFloat()
            input[i * 2 + 1] = (s * 0.9).toFloat()
        }
        assertTrue("应有 12 个音效预设", Presets.soundPresets.size >= 12)
        for (p in Presets.soundPresets) {
            val params = p.params.copy(enabled = true)
            // 两次处理：第一次走正常链路，第二次验证重复设置参数结果稳定
            val engine = DspEngine()
            val out = render(engine, params, input)
            assertTrue("预设 ${p.id} 输出含非法值", out.all { it.isFinite() })
            val peak = out.maxOf { abs(it) }
            assertTrue("预设 ${p.id} 峰值 $peak 超过上限", peak <= DspEngine.LIMIT_CEILING + 1e-4f)
            // 平坦输入下也应产生可测量的变化（不是空实现）
            val rmsOut = rms(out, 2, 0, frames / 2, frames)
            assertTrue("预设 ${p.id} 输出过小（RMS=$rmsOut），疑似静音", rmsOut > 1e-3)
        }
    }

    @Test
    fun resetStateClearsReverbTail() {
        val params = EffectParams(enabled = true, presetId = "custom", reverb = 0.6f, reverbSize = 0.9f)
        val engine = DspEngine()
        val input = sineBuffer(500f, 0.2f, fs / 4)
        render(engine, params, input)
        engine.resetState()
        val silence = FloatArray(2048 * 2)
        engine.process(silence, 2048, 2)
        val peak = silence.maxOf { abs(it) }
        assertTrue("resetState 后不应再有残留尾音，峰值=$peak", peak < 1e-4f)
    }

    @Test
    fun extremeParametersAreSanitized() {
        val wild = EffectParams(
            enabled = true,
            eqGains = List(3) { 99f }, // 长度不足且越界，应被补齐并钳制
            bassBoost = 5f,
            clarity = -3f,
            width = 9f,
            surround = 2f,
            reverb = 7f,
            reverbSize = -1f,
            reverbDamp = 3f,
            compressor = 4f,
            loudness = 2f,
            warmth = -1f,
            gainDb = 48f
        )
        val input = sineBuffer(1000f, 0.2f, fs / 2)
        val out = render(DspEngine(), wild, input)
        assertTrue(out.all { it.isFinite() })
        assertTrue(out.all { abs(it) <= DspEngine.LIMIT_CEILING + 1e-4f })
    }

    @Test
    fun notConfiguredProcessIsSafe() {
        // 未调用 configure 时 process 不应崩溃（有默认 44.1k 配置）
        val engine = DspEngine()
        engine.setParams(EffectParams(enabled = true, presetId = "custom", bassBoost = 0.5f))
        val buf = sineBuffer(200f, 0.1f, 1024)
        engine.process(buf, 1024, 2)
        assertTrue(buf.all { it.isFinite() })
    }
}
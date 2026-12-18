package com.manting.player.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class BiquadTest {

    private val fs = 48000

    /** 由冲激响应计算指定频率处的幅度响应（dB）。 */
    private fun magnitudeDb(filter: Biquad, freq: Double, n: Int = 16384): Double {
        val h = filter.impulseResponse(n)
        val w = 2.0 * PI * freq / fs
        var re = 0.0
        var im = 0.0
        for (i in 0 until n) {
            re += h[i] * cos(w * i)
            im -= h[i] * sin(w * i)
        }
        val mag = sqrt(re * re + im * im)
        return 20.0 * log10(mag.coerceAtLeast(1e-12))
    }

    @Test
    fun identityIsBypassed() {
        val f = Biquad()
        assertTrue(f.isBypassed)
        f.setPeaking(fs, 1000f, 1.4f, 6f)
        assertFalse(f.isBypassed)
        f.setIdentity()
        assertTrue(f.isBypassed)
    }

    @Test
    fun peakingFilterBoostsOnlyAroundCenter() {
        val f = Biquad()
        f.setPeaking(fs, 1000f, 1.41f, 6f)
        assertEquals(6.0, magnitudeDb(f, 1000.0), 0.4)
        // 远离中心频率应接近 0 dB（1 倍频程≈±1 oct，Q=1.41 时仍有明显衰减后的残余）
        assertEquals(0.0, magnitudeDb(f, 100.0), 1.2)
        assertEquals(0.0, magnitudeDb(f, 12000.0), 1.2)
    }

    @Test
    fun peakingCutIsNegativeGain() {
        val f = Biquad()
        f.setPeaking(fs, 250f, 1.41f, -9f)
        assertEquals(-9.0, magnitudeDb(f, 250.0), 0.4)
    }

    @Test
    fun lowShelfBoostsLowsAndLeavesHighs() {
        val f = Biquad()
        f.setLowShelf(fs, 85f, 0.7f, 9f)
        assertEquals(9.0, magnitudeDb(f, 40.0), 1.0)
        assertEquals(0.0, magnitudeDb(f, 6000.0), 0.6)
    }

    @Test
    fun highShelfBoostsHighsAndLeavesLows() {
        val f = Biquad()
        f.setHighShelf(fs, 6500f, 0.7f, 6f)
        assertEquals(6.0, magnitudeDb(f, 16000.0), 1.0)
        assertEquals(0.0, magnitudeDb(f, 200.0), 0.6)
    }

    @Test
    fun highPassAttenuatesLowsAndPassesHighs() {
        val f = Biquad()
        f.setHighPass(fs, 80f, 0.707f)
        assertTrue("20Hz 应被显著衰减", magnitudeDb(f, 20.0) < -18.0)
        assertEquals(0.0, magnitudeDb(f, 5000.0), 0.3)
    }

    @Test
    fun lowPassAttenuatesHighsAndPassesLows() {
        val f = Biquad()
        f.setLowPass(fs, 150f, 0.707f)
        assertTrue("10kHz 应被显著衰减", magnitudeDb(f, 10000.0) < -40.0)
        assertEquals(0.0, magnitudeDb(f, 30.0), 0.5)
    }

    @Test
    fun zeroGainIsIdentity() {
        val f = Biquad()
        f.setPeaking(fs, 1000f, 1.4f, 0f)
        assertTrue(f.isBypassed)
        f.setLowShelf(fs, 85f, 0.7f, 0f)
        assertTrue(f.isBypassed)
        f.setHighShelf(fs, 6000f, 0.7f, 0f)
        assertTrue(f.isBypassed)
    }

    @Test
    fun highQFilterIsStableAndDecays() {
        val f = Biquad()
        f.setPeaking(fs, 1000f, 12f, 12f)
        val h = f.impulseResponse(48000)
        // 冲激响应必须衰减到接近 0（极点在单位圆内）
        var tailMax = 0f
        for (i in 40000 until h.size) tailMax = maxOf(tailMax, abs(h[i]))
        assertTrue("高 Q 滤波器尾音应衰减，实际 $tailMax", tailMax < 1e-3f)
        // 全程不得出现 NaN / Inf
        assertTrue(h.all { it.isFinite() })
    }

    @Test
    fun channelsAreIndependent() {
        val f = Biquad()
        f.setPeaking(fs, 1000f, 1.41f, 6f)
        // 仅向左声道输入冲激，右声道应保持为 0
        val l0 = f.process(0, 1f)
        var maxRight = 0f
        for (i in 0 until 2000) {
            val y = f.process(1, 0f)
            maxRight = maxOf(maxRight, abs(y))
        }
        assertTrue(l0.isFinite())
        assertEquals(0f, maxRight, 1e-9f)
    }
}
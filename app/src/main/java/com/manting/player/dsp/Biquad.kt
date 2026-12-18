package com.manting.player.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 二阶 IIR 滤波器（Transposed Direct Form II），系数采用 RBJ Audio EQ Cookbook 公式。
 * 一个实例同时维护最多 2 个声道的状态，左右声道共用同一组系数。
 */
class Biquad {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f

    private val z1 = FloatArray(2)
    private val z2 = FloatArray(2)

    val isBypassed: Boolean get() = b0 == 1f && b1 == 0f && b2 == 0f && a1 == 0f && a2 == 0f

    fun reset() {
        z1[0] = 0f; z1[1] = 0f; z2[0] = 0f; z2[1] = 0f
    }

    fun setIdentity() {
        b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f
    }

    private fun setCoeffs(nb0: Double, nb1: Double, nb2: Double, na0: Double, na1: Double, na2: Double) {
        if (na0 == 0.0 || na0.isNaN()) { setIdentity(); return }
        val inv = 1.0 / na0
        val fb0 = (nb0 * inv).toFloat()
        val fb1 = (nb1 * inv).toFloat()
        val fb2 = (nb2 * inv).toFloat()
        val fa1 = (na1 * inv).toFloat()
        val fa2 = (na2 * inv).toFloat()
        // 极小的变化不重建系数，避免无意义的数值抖动
        if (fb0 == b0 && fb1 == b1 && fb2 == b2 && fa1 == a1 && fa2 == a2) return
        b0 = fb0; b1 = fb1; b2 = fb2; a1 = fa1; a2 = fa2
    }

    fun setPeaking(fs: Int, fc: Float, q: Float, gainDb: Float) {
        if (gainDb == 0f) { setIdentity(); return }
        val f = fc.coerceIn(10f, fs * 0.45f).toDouble()
        val w0 = 2.0 * PI * f / fs
        val cw = cos(w0)
        val sw = sin(w0)
        val alpha = sw / (2.0 * q.coerceAtLeast(0.05f))
        val a = 10.0.pow(gainDb / 40.0)
        setCoeffs(
            1 + alpha * a, -2 * cw, 1 - alpha * a,
            1 + alpha / a, -2 * cw, 1 - alpha / a
        )
    }

    fun setLowShelf(fs: Int, fc: Float, q: Float, gainDb: Float) {
        if (gainDb == 0f) { setIdentity(); return }
        val f = fc.coerceIn(10f, fs * 0.45f).toDouble()
        val w0 = 2.0 * PI * f / fs
        val cw = cos(w0)
        val sw = sin(w0)
        val alpha = sw / (2.0 * q.coerceAtLeast(0.05f))
        val a = 10.0.pow(gainDb / 40.0)
        val sa = 2.0 * sqrt(a) * alpha
        setCoeffs(
            a * ((a + 1) - (a - 1) * cw + sa),
            2 * a * ((a - 1) - (a + 1) * cw),
            a * ((a + 1) - (a - 1) * cw - sa),
            (a + 1) + (a - 1) * cw + sa,
            -2 * ((a - 1) + (a + 1) * cw),
            (a + 1) + (a - 1) * cw - sa
        )
    }

    fun setHighShelf(fs: Int, fc: Float, q: Float, gainDb: Float) {
        if (gainDb == 0f) { setIdentity(); return }
        val f = fc.coerceIn(10f, fs * 0.45f).toDouble()
        val w0 = 2.0 * PI * f / fs
        val cw = cos(w0)
        val sw = sin(w0)
        val alpha = sw / (2.0 * q.coerceAtLeast(0.05f))
        val a = 10.0.pow(gainDb / 40.0)
        val sa = 2.0 * sqrt(a) * alpha
        setCoeffs(
            a * ((a + 1) + (a - 1) * cw + sa),
            -2 * a * ((a - 1) + (a + 1) * cw),
            a * ((a + 1) + (a - 1) * cw - sa),
            (a + 1) - (a - 1) * cw + sa,
            2 * ((a - 1) - (a + 1) * cw),
            (a + 1) - (a - 1) * cw - sa
        )
    }

    fun setHighPass(fs: Int, fc: Float, q: Float) {
        if (fc <= 0f) { setIdentity(); return }
        val f = fc.coerceIn(5f, fs * 0.45f).toDouble()
        val w0 = 2.0 * PI * f / fs
        val cw = cos(w0)
        val sw = sin(w0)
        val alpha = sw / (2.0 * q.coerceAtLeast(0.05f))
        setCoeffs((1 + cw) / 2, -(1 + cw), (1 + cw) / 2, 1 + alpha, -2 * cw, 1 - alpha)
    }

    fun setLowPass(fs: Int, fc: Float, q: Float) {
        if (fc >= fs * 0.45f) { setIdentity(); return }
        val f = fc.coerceIn(10f, fs * 0.45f).toDouble()
        val w0 = 2.0 * PI * f / fs
        val cw = cos(w0)
        val sw = sin(w0)
        val alpha = sw / (2.0 * q.coerceAtLeast(0.05f))
        setCoeffs((1 - cw) / 2, 1 - cw, (1 - cw) / 2, 1 + alpha, -2 * cw, 1 - alpha)
    }

    /** 处理一个采样点。ch 只能是 0 或 1。 */
    fun process(ch: Int, x: Float): Float {
        val y = b0 * x + z1[ch]
        z1[ch] = b1 * x - a1 * y + z2[ch]
        z2[ch] = b2 * x - a2 * y
        return y
    }

    /** 单位冲激响应，主要用于单元测试与频响验证。 */
    fun impulseResponse(n: Int, ch: Int = 0): FloatArray {
        val out = FloatArray(n)
        val prevZ1 = z1[ch]
        val prevZ2 = z2[ch]
        reset()
        for (i in 0 until n) out[i] = process(ch, if (i == 0) 1f else 0f)
        z1[ch] = prevZ1
        z2[ch] = prevZ2
        return out
    }
}
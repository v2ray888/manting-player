package com.manting.player.dsp

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.util.Log

/**
 * 系统级音效兜底通道。
 *
 * 我们的自研 DSP 是挂进 Media3 音频处理器链的，正常能跑；但个别在线音源（例如星海 JS 解析出来的
 * 直链流）会出现「音频通道没有经过处理器链」的情况，此时自研音效完全听不到。
 *
 * 这里用 Android 自带的经济型 AudioEffect（Equalizer / BassBoost / Virtualizer / PresetReverb /
 * LoudnessEnhancer）挂在**播放器的 audio session** 上——系统在输出端直接生效，不管音频走的是哪条
 * 通道都绕不过去，所以它对所有音源（含星海）都一定有效。
 */
object SystemFx {

    private const val TAG = "ManTingSystemFx"

    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null
    private var reverb: PresetReverb? = null

    private var sessionId = -1
    private var attached = false
    private var enabled = false
    private var applied: EffectParams? = null

    /** 最近一次失败原因，界面可以显示 */
    @Volatile var lastError: String = ""

    /** 当前是否正在用系统级音效给用户补偿 */
    @Volatile var isActive: Boolean = false

    fun attach(playerSession: Int): Boolean {
        if (playerSession <= 0) return false
        if (attached && playerSession == sessionId) return true
        release()
        sessionId = playerSession
        return try {
            eq = Equalizer(0, playerSession).also { it.enabled = false }
            bass = BassBoost(0, playerSession).also { it.enabled = false }
            runCatching { virt = Virtualizer(0, playerSession).also { it.enabled = false } }
            runCatching { loud = LoudnessEnhancer(playerSession).also { it.enabled = false } }
            runCatching { reverb = PresetReverb(0, playerSession).also { it.enabled = false } }
            attached = true
            true
        } catch (t: Throwable) {
            lastError = t.message ?: t.javaClass.simpleName
            Log.w(TAG, "attach failed", t)
            release()
            false
        }
    }

    /** 10 段增益映射到系统均衡器的可用频段 */
    private fun applyEq(gains: List<Float>) {
        val e = eq ?: return
        try {
            val n = e.numberOfBands.toInt()
            if (n <= 0) return
            // 系统 band 的中心频率
            for (b in 0 until n) {
                val freq = e.getCenterFreq(b.toShort()) / 1000f // Hz
                // 在 31/62/125/250/500/1k/2k/4k/8k/16k 里找最近的一段
                var best = 0
                var bestDist = Float.MAX_VALUE
                for (i in EffectParams.EQ_FREQS.indices) {
                    val d = kotlin.math.abs(EffectParams.EQ_FREQS[i] - freq)
                    if (d < bestDist) { bestDist = d; best = i }
                }
                val gain = gains.getOrElse(best) { 0f }.coerceIn(-12f, 12f)
                // 系统单位是毫贝（1dB = 100mB），范围通常 ±1500
                val level = (gain * 100).toInt().coerceIn(-1500, 1500).toShort()
                e.setBandLevel(b.toShort(), level)
            }
        } catch (t: Throwable) {
            lastError = t.message ?: t.javaClass.simpleName
        }
    }

    /** 把整套音效参数推给系统音效（只在启用兜底时调用） */
    fun apply(p: EffectParams) {
        if (!attached) return
        if (applied === p) return
        applied = p
        try {
            applyEq(p.eqGains)

            bass?.let { b ->
                val strength = (p.bassBoost.coerceIn(0f, 1f) * 1000).toInt().toShort()
                b.setStrength(strength)
                b.enabled = strength > 0
            }

            virt?.let { v ->
                val strength = (p.surround.coerceIn(0f, 1f) * 800 + p.width.coerceIn(0f, 1f) * 400).toInt()
                runCatching {
                    v.setStrength(strength.coerceIn(0, 1000).toShort())
                    v.enabled = strength > 0
                }
            }

            reverb?.let { r ->
                val useHall = p.reverb > 0.15f
                runCatching {
                    r.preset = if (useHall) PresetReverb.PRESET_LARGEHALL else PresetReverb.PRESET_NONE
                    r.enabled = useHall
                }
            }

            loud?.let { l ->
                // 响度补偿：增益 + 压缩感用一点额外补偿近似
                val db = (p.gainDb + p.loudness * 4f + p.compressor * 3f).coerceIn(-12f, 12f)
                runCatching {
                    l.setTargetGain((db * 100).toInt())
                    l.enabled = kotlin.math.abs(db) > 0.3f
                }
            }
            isActive = true
        } catch (t: Throwable) {
            lastError = t.message ?: t.javaClass.simpleName
        }
    }

    /** 打开/关闭兜底通道 */
    fun setEnabled(on: Boolean, p: EffectParams?) {
        if (!attached) return
        if (on == enabled) {
            if (on && p != null) apply(p)
            return
        }
        enabled = on
        try {
            eq?.enabled = on
            if (!on) {
                bass?.enabled = false
                virt?.enabled = false
                reverb?.enabled = false
                loud?.enabled = false
                applied = null
            } else if (p != null) {
                applied = null
                apply(p)
            }
            isActive = on
        } catch (t: Throwable) {
            lastError = t.message ?: t.javaClass.simpleName
        }
    }

    fun release() {
        isActive = false
        enabled = false
        applied = null
        runCatching { eq?.release() }
        runCatching { bass?.release() }
        runCatching { virt?.release() }
        runCatching { loud?.release() }
        runCatching { reverb?.release() }
        eq = null
        bass = null
        virt = null
        loud = null
        reverb = null
        attached = false
        sessionId = -1
    }
}
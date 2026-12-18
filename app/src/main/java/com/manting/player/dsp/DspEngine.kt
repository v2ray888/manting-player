package com.manting.player.dsp

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * 慢听自研音效链（纯 Kotlin，无 Android 依赖，可在 JVM 上单测）。
 *
 * 信号流：
 *   10 段参量均衡 → 超重低音（低频搁架 + 谐波激励）→ 清澈人声（凸起/去浑浊/空气感）
 *   → 复古暖度（软饱和）→ 声场宽度(M/S) + 3D 环绕（对侧延时串音 + 早期反射）
 *   → Freeverb 混响 → 动态等响补偿 → 动态压缩 → 输出增益 → 软限幅
 *
 * 线程模型：控制线程调用 [setParams] 写入不可变 [EffectParams]；音频线程在 [process]
 * 开头检测到引用变化后自行重建滤波器系数，避免锁与竞态。
 */
class DspEngine {

    var sampleRate: Int = 44100
        private set
    var channels: Int = 2
        private set

    @Volatile
    private var targetParams: EffectParams = EffectParams()
    @Volatile
    private var appliedParams: EffectParams? = null
    private var active = false

    private val eq = Array(EffectParams.EQ_BAND_COUNT) { Biquad() }
    private val bassShelf = Biquad()
    private val excLp1 = Biquad()
    private val excLp2 = Biquad()
    private val excHp = Biquad()
    private var bassAmount = 0f
    private var exciterScale = 1f

    private val clarPresence = Biquad()
    private val clarMud = Biquad()
    private val clarAir = Biquad()
    private var clarityAmount = 0f
    // 中置人声聚焦：从 M/S 的 Mid 中提取 450Hz~4kHz 人声频段做压缩与提升，同时压低 Side 同频段减少伴奏遮蔽
    private val focusHp = Biquad()
    private val focusLp = Biquad()
    private val sideFocusHp = Biquad()
    private val sideFocusLp = Biquad()
    private var focusEnv = 0f
    private var focusAtt = 0.01f
    private var focusRel = 0.0005f
    // 齿音抑制（De-esser）：检测 5k~9kHz 能量，动态衰减 5.5kHz 以上高频
    private val deScHp = Biquad()
    private val deScLp = Biquad()
    private val deHp = Biquad()
    private var deEnv = 0f
    private var deAtt = 0.01f
    private var deRel = 0.0005f

    // 真实系统音量（0..1）与输出设备画像（由 PlaybackService 写入）
    @Volatile private var systemVolume = 1f
    @Volatile private var outputProfile = PROFILE_DEFAULT

    private val sideHp = Biquad()
    private var widthFactor = 1f
    private var surroundAmount = 0f
    private var delayCap = 4096
    private var delay1 = 512
    private var delay2 = 768
    private var delayL = FloatArray(4096)
    private var delayR = FloatArray(4096)
    private var delayIdx = 0

    private val reverb = FreeverbStereo()
    private var reverbWet = 0f

    private val loudBass = Biquad()
    private val loudTreble = Biquad()
    private var loudnessAmount = 0f
    private var loudRms = 0f
    private var loudCounter = 0
    private var loudMsAcc = 0f
    private var loudN = 0

    // 三频动态压缩：低(<180Hz) / 中(180Hz~4kHz) / 高(>4kHz) 各自检测与压限
    private var compOn = false
    private var compMakeup = 1f
    private var thrLow = 0.35f
    private var thrMid = 0.45f
    private var thrHigh = 0.5f
    private var ratioLow = 2f
    private var ratioMid = 2f
    private var ratioHigh = 2f
    private var attLow = 0.001f
    private var relLow = 0.0005f
    private var attMid = 0.001f
    private var relMid = 0.0005f
    private var attHigh = 0.001f
    private var relHigh = 0.0005f
    private var envLow = 0f
    private var envMid = 0f
    private var envHigh = 0f
    private val mbLowA = Biquad()
    private val mbLowB = Biquad()
    private val mbHighA = Biquad()
    private val mbHighB = Biquad()
    private val mbMidLpA = Biquad()
    private val mbMidLpB = Biquad()
    private val mbMidHpA = Biquad()
    private val mbMidHpB = Biquad()

    private var warmthAmount = 0f
    private var warmthDrive = 1f
    private var warmthNorm = 1f
    private var warmthTrim = 1f

    private var outGain = 1f

    /** 最近处理的帧输出（供极少数需要单独取值的场景）。 */
    var outL = 0f
        private set
    var outR = 0f
        private set

    fun configure(sampleRate: Int, channels: Int) {
        val fs = sampleRate.coerceIn(8000, 192000)
        val ch = channels.coerceIn(1, 2)
        if (configuredOnce && fs == this.sampleRate && ch == this.channels) return
        configuredOnce = true
        this.sampleRate = fs
        this.channels = ch
        reverb.configure(fs)
        delayCap = (fs * 0.05f).toInt().coerceAtLeast(64)
        delayL = FloatArray(delayCap)
        delayR = FloatArray(delayCap)
        delay1 = (fs * 0.0117f).toInt().coerceAtLeast(8)
        delay2 = (fs * 0.0173f).toInt().coerceAtLeast(16)
        delayIdx = 0
        resetState()
        appliedParams = null
    }

    private var configuredOnce = false

    fun setParams(p: EffectParams) {
        val clean = p.withSanitizedValues()
        targetParams = clean
        // 在调用线程（通常是 UI 线程）预先合成卷积混响 IR，避免音频线程首次合成时卡顿
        reverb.prebuild(clean.reverbSize, clean.reverbDamp)
    }

    /** 系统媒体音量 0..1，用于真实等响补偿（音量越低，低频/高频补偿越多）。 */
    fun setSystemVolume(v: Float) {
        systemVolume = v.coerceIn(0f, 1f)
    }

    /** 输出设备画像：0 有线/默认中性，1 外放扬声器，2 蓝牙。变化时自动重建系数。 */
    fun setOutputProfile(profile: Int) {
        if (outputProfile != profile) {
            outputProfile = profile
            appliedParams = null
        }
    }

    fun currentParams(): EffectParams = targetParams

    /** 强制在音频线程重建全部系数。 */
    fun requestReapply() {
        appliedParams = null
    }

    fun resetState() {
        for (f in eq) f.reset()
        bassShelf.reset(); excLp1.reset(); excLp2.reset(); excHp.reset()
        clarPresence.reset(); clarMud.reset(); clarAir.reset()
        focusHp.reset(); focusLp.reset(); sideFocusHp.reset(); sideFocusLp.reset(); focusEnv = 0f
        deScHp.reset(); deScLp.reset(); deHp.reset(); deEnv = 0f
        sideHp.reset()
        delayL.fill(0f); delayR.fill(0f); delayIdx = 0
        reverb.reset()
        loudBass.reset(); loudTreble.reset(); loudRms = 0f; loudCounter = 0; loudMsAcc = 0f; loudN = 0
        envLow = 0f; envMid = 0f; envHigh = 0f
        mbLowA.reset(); mbLowB.reset(); mbHighA.reset(); mbHighB.reset()
        mbMidLpA.reset(); mbMidLpB.reset(); mbMidHpA.reset(); mbMidHpB.reset()
    }

    private fun EffectParams.withSanitizedValues(): EffectParams = copy(
        eqGains = List(EffectParams.EQ_BAND_COUNT) { i -> (eqGains.getOrElse(i) { 0f }).coerceIn(-12f, 12f) },
        bassBoost = bassBoost.coerceIn(0f, 1f),
        clarity = clarity.coerceIn(0f, 1f),
        width = width.coerceIn(-1f, 1f),
        surround = surround.coerceIn(0f, 1f),
        reverb = reverb.coerceIn(0f, 1f),
        reverbSize = reverbSize.coerceIn(0f, 1f),
        reverbDamp = reverbDamp.coerceIn(0f, 1f),
        compressor = compressor.coerceIn(0f, 1f),
        loudness = loudness.coerceIn(0f, 1f),
        warmth = warmth.coerceIn(0f, 1f),
        gainDb = gainDb.coerceIn(-12f, 12f)
    )

    /** 音频线程最近一次真正生效的预设 id（供界面/排查确认引擎已收到切换）。 */
    @Volatile
    var lastAppliedPresetId: String = "flat"
        private set

    private fun applyParams(p: EffectParams) {
        appliedParams = p
        lastAppliedPresetId = if (p.enabled) p.presetId else "flat"
        if (!p.enabled) {
            if (active) {
                active = false
                resetState()
            }
            return
        }
        if (!active) resetState()
        active = true
        val fs = sampleRate

        for (i in eq.indices) {
            eq[i].setPeaking(fs, EffectParams.EQ_FREQS[i], 1.41f, p.eqGains[i])
        }

        // 按输出设备微调：外放低频出不来 → 靠谐波激励补低频、抬人声与空气感；蓝牙易糊易刺 → 收一点低频和齿音
        val bassTrim = when (outputProfile) { PROFILE_SPEAKER -> 1f; PROFILE_BLUETOOTH -> 0.92f; else -> 1f }
        val excTrim = when (outputProfile) { PROFILE_SPEAKER -> 1.6f; PROFILE_BLUETOOTH -> 0.85f; else -> 1f }
        val presenceTrim = when (outputProfile) { PROFILE_SPEAKER -> 1.22f; PROFILE_BLUETOOTH -> 0.92f; else -> 1f }
        val airTrim = when (outputProfile) { PROFILE_SPEAKER -> 1.2f; PROFILE_BLUETOOTH -> 0.8f; else -> 1f }
        val surroundTrim = when (outputProfile) { PROFILE_SPEAKER -> 0.8f; PROFILE_BLUETOOTH -> 0.85f; else -> 1f }

        bassAmount = p.bassBoost
        bassShelf.setLowShelf(fs, 85f, 0.7f, bassAmount * 6f * bassTrim)
        excLp1.setLowPass(fs, 150f, 0.707f)
        excLp2.setLowPass(fs, 150f, 0.707f)
        excHp.setHighPass(fs, 45f, 0.707f)
        exciterScale = excTrim

        clarityAmount = p.clarity
        clarPresence.setPeaking(fs, 2800f, 0.9f, clarityAmount * 3.6f * presenceTrim)
        clarMud.setPeaking(fs, 320f, 1.1f, -clarityAmount * 1.8f)
        clarAir.setHighShelf(fs, 6500f, 0.7f, clarityAmount * 1.8f * airTrim)
        focusHp.setHighPass(fs, 450f, 0.707f); focusLp.setLowPass(fs, 4000f, 0.707f)
        sideFocusHp.setHighPass(fs, 450f, 0.707f); sideFocusLp.setLowPass(fs, 4000f, 0.707f)
        focusAtt = exp(-1.0 / (0.005 * fs)).toFloat()
        focusRel = exp(-1.0 / (0.12 * fs)).toFloat()
        deScHp.setHighPass(fs, 5000f, 0.707f); deScLp.setLowPass(fs, 9000f, 0.707f)
        deHp.setHighPass(fs, 5500f, 0.707f)
        deAtt = exp(-1.0 / (0.001 * fs)).toFloat()
        deRel = exp(-1.0 / (0.06 * fs)).toFloat()

        widthFactor = 1f + p.width * 0.8f
        surroundAmount = (p.surround * surroundTrim).coerceIn(0f, 1f)
        sideHp.setHighPass(fs, 140f, 0.707f)

        reverb.setParams(p.reverbSize, p.reverbDamp)
        reverbWet = p.reverb * 0.95f * (if (outputProfile == PROFILE_SPEAKER) 0.85f else 1f)

        loudnessAmount = p.loudness
        loudCounter = 0
        loudMsAcc = 0f
        loudN = 0
        if (loudnessAmount <= 0f) {
            loudBass.setIdentity()
            loudTreble.setIdentity()
            loudRms = 0f
        }

        val c = p.compressor
        compOn = c > 0.001f
        // 分频：LR4（两级 0.707 Butterworth）在 180Hz 与 4kHz 处拆成三段
        mbLowA.setLowPass(fs, 180f, 0.707f); mbLowB.setLowPass(fs, 180f, 0.707f)
        mbHighA.setHighPass(fs, 180f, 0.707f); mbHighB.setHighPass(fs, 180f, 0.707f)
        mbMidLpA.setLowPass(fs, 4000f, 0.707f); mbMidLpB.setLowPass(fs, 4000f, 0.707f)
        mbMidHpA.setHighPass(fs, 4000f, 0.707f); mbMidHpB.setHighPass(fs, 4000f, 0.707f)
        // 低频压得略多稳住鼓点，中频保人声，高频轻压避免齿音
        thrLow = 10f.pow((-9f - c * 9f) / 20f)
        thrMid = 10f.pow((-6f - c * 10f) / 20f)
        thrHigh = 10f.pow((-4f - c * 9f) / 20f)
        ratioLow = 1f + c * 5.0f
        ratioMid = 1f + c * 3.0f
        ratioHigh = 1f + c * 2.2f
        attLow = exp(-1.0 / (0.012 * fs)).toFloat(); relLow = exp(-1.0 / (0.16 * fs)).toFloat()
        attMid = exp(-1.0 / (0.006 * fs)).toFloat(); relMid = exp(-1.0 / (0.12 * fs)).toFloat()
        attHigh = exp(-1.0 / (0.003 * fs)).toFloat(); relHigh = exp(-1.0 / (0.09 * fs)).toFloat()
        if (!compOn) { envLow = 0f; envMid = 0f; envHigh = 0f }
        compMakeup = 10f.pow((c * 3.0f) / 20f)

        warmthAmount = p.warmth
        warmthDrive = 1f + warmthAmount * 2.6f
        warmthNorm = 1f / tanh(warmthDrive)
        warmthTrim = 1f / (1f + warmthAmount * 1.2f)

        // 自动预留余量：按 EQ 正增益与低频/人声提升量估算峰值抬升，避免叠加后频繁撞到软限幅发硬
        var boostDb = 0f
        for (g in p.eqGains) if (g > 0f) boostDb += g
        boostDb = boostDb.coerceAtMost(6f) * 0.28f + bassAmount * 1.1f + clarityAmount * 0.8f
        val preamp = 10f.pow(-boostDb.coerceIn(0f, 4f) / 20f)
        outGain = 10f.pow(p.gainDb / 20f) * preamp
    }

    /**
     * 原地处理交错的 float PCM 数据。缓冲区取值范围理论为 [-1, 1]，但允许输入更大的值，
     * 由软限幅器兜底。调用前需先 [configure]。
     */
    fun process(buf: FloatArray, frames: Int, channelsIn: Int) {
        val p = targetParams
        if (p !== appliedParams) applyParams(p)
        if (!p.enabled) return

        val stereo = channelsIn >= 2
        val fs = sampleRate

        for (i in 0 until frames) {
            val base = i * channelsIn
            var l = buf[base]
            var r = if (stereo) buf[base + 1] else l

            // 1) 10 段均衡
            for (b in 0 until EffectParams.EQ_BAND_COUNT) {
                val f = eq[b]
                if (!f.isBypassed) {
                    l = f.process(0, l)
                    r = f.process(1, r)
                }
            }

            // 2) 超重低音：低频搁架 + 低音谐波激励（小扬声器也能感知到低频）
            if (bassAmount > 0.001f) {
                l = bassShelf.process(0, l)
                r = bassShelf.process(1, r)
                val xl = excLp2.process(0, excLp1.process(0, l))
                val xr = excLp2.process(1, excLp1.process(1, r))
                val hl = excHp.process(0, tanh(xl * 3f)) * bassAmount * 0.12f * exciterScale
                val hr = excHp.process(1, tanh(xr * 3f)) * bassAmount * 0.12f * exciterScale
                l += hl
                r += hr
            }

            // 3) 清澈人声 + 中置人声聚焦（类分轨：人声频段单独压缩提升，伴奏同频段侧声压一点）
            if (clarityAmount > 0.001f) {
                l = clarPresence.process(0, l); r = clarPresence.process(1, r)
                l = clarMud.process(0, l); r = clarMud.process(1, r)
                l = clarAir.process(0, l); r = clarAir.process(1, r)
                if (stereo) {
                    val m = (l + r) * 0.5f
                    val sd = (l - r) * 0.5f
                    val mBand = focusLp.process(0, focusHp.process(0, m))
                    // 人声通道轻压缩：大音量时稳住不冲，小音量细节相对更清楚
                    focusEnv = updateEnv(abs(mBand), focusEnv, focusAtt, focusRel)
                    val vGain = compGain(focusEnv, 0.16f, 1.8f)
                    val sBand = sideFocusLp.process(0, sideFocusHp.process(0, sd))
                    val mOut = m + mBand * (clarityAmount * 0.34f * vGain)
                    val sOut = sd - sBand * (clarityAmount * 0.24f)
                    l = mOut + sOut
                    r = mOut - sOut
                    // 齿音抑制：5k~9kHz 能量过高时，动态衰减 5.5kHz 以上的高频
                    val mono = (l + r) * 0.5f
                    val sc = deScLp.process(0, deScHp.process(0, mono))
                    deEnv = updateEnv(abs(sc), deEnv, deAtt, deRel)
                    val gr = ((deEnv - 0.06f) * 3.0f).coerceIn(0f, 0.5f) * (0.4f + clarityAmount * 0.6f)
                    val hl = deHp.process(0, l)
                    val hr = deHp.process(1, r)
                    if (gr > 0.0005f) {
                        l -= hl * gr
                        r -= hr * gr
                    }
                }
            }

            // 4) 复古暖度（软饱和）
            if (warmthAmount > 0.001f) {
                val wl = tanh(l * warmthDrive) * warmthNorm
                val wr = tanh(r * warmthDrive) * warmthNorm
                l = (l + (wl - l) * warmthAmount) * warmthTrim
                r = (r + (wr - r) * warmthAmount) * warmthTrim
            }

            // 5) 声场宽度 + 3D 环绕
            if (stereo && (widthFactor != 1f || surroundAmount > 0.001f)) {
                val m = (l + r) * 0.5f
                val s = (l - r) * 0.5f
                val sHp = sideHp.process(0, s)
                val sLow = s - sHp
                val sOut = sHp * widthFactor + sLow
                var nl = m + sOut
                var nr = m - sOut

                delayL[delayIdx] = nl
                delayR[delayIdx] = nr
                if (surroundAmount > 0.001f) {
                    var r1 = delayIdx - delay1
                    if (r1 < 0) r1 += delayCap
                    var r2 = delayIdx - delay2
                    if (r2 < 0) r2 += delayCap
                    val dL1 = delayL[r1]; val dR1 = delayR[r1]
                    val dL2 = delayL[r2]; val dR2 = delayR[r2]
                    val sur = surroundAmount
                    nl += sur * (0.22f * dR1 + 0.08f * dL2)
                    nr += sur * (0.22f * dL1 + 0.08f * dR2)
                    val norm = 1f / (1f + 0.12f * sur)
                    nl *= norm
                    nr *= norm
                }
                delayIdx++
                if (delayIdx >= delayCap) delayIdx = 0
                l = nl
                r = nr
            }

            // 6) 混响
            if (reverbWet > 0.0001f) {
                reverb.process(l, r)
                l += reverb.lastWetL * reverbWet
                if (stereo) r += reverb.lastWetR * reverbWet
            }

            // 7) 动态等响补偿：音量越小，越多补偿低频与高频
            if (loudnessAmount > 0.001f) {
                loudMsAcc += l * l + r * r
                loudN += 2
                loudCounter--
                if (loudCounter <= 0) {
                    loudCounter = 64
                    val rms = sqrt(loudMsAcc / loudN.coerceAtLeast(1))
                    loudMsAcc = 0f
                    loudN = 0
                    loudRms = if (loudRms == 0f) rms else loudRms * 0.82f + rms * 0.18f
                    // 两路输入：信号本身安静的程度 + 手机当前媒体音量（音量越低补偿越多，最多 1.35 倍）
                    val signalFactor = ((0.12f - loudRms) / 0.12f).coerceIn(0f, 1f)
                    val volFactor = (1f - systemVolume).coerceIn(0f, 1f)
                    val factor = (signalFactor + volFactor * 1.2f).coerceIn(0f, 1.35f)
                    loudBass.setLowShelf(fs, 90f, 0.7f, 4.5f * loudnessAmount * factor)
                    loudTreble.setHighShelf(fs, 9000f, 0.7f, 2.5f * loudnessAmount * factor)
                }
                if (!loudBass.isBypassed) { l = loudBass.process(0, l); r = loudBass.process(1, r) }
                if (!loudTreble.isBypassed) { l = loudTreble.process(0, l); r = loudTreble.process(1, r) }
            }

            // 8) 三频动态压缩（多段）+ 输出增益
            if (compOn) {
                val lLow = mbLowB.process(0, mbLowA.process(0, l))
                val rLow = mbLowB.process(1, mbLowA.process(1, r))
                val lRest = mbHighB.process(0, mbHighA.process(0, l))
                val rRest = mbHighB.process(1, mbHighA.process(1, r))
                val lMid = mbMidLpB.process(0, mbMidLpA.process(0, lRest))
                val rMid = mbMidLpB.process(1, mbMidLpA.process(1, rRest))
                val lHigh = mbMidHpB.process(0, mbMidHpA.process(0, lRest))
                val rHigh = mbMidHpB.process(1, mbMidHpA.process(1, rRest))

                envLow = updateEnv(max(abs(lLow), abs(rLow)), envLow, attLow, relLow)
                envMid = updateEnv(max(abs(lMid), abs(rMid)), envMid, attMid, relMid)
                envHigh = updateEnv(max(abs(lHigh), abs(rHigh)), envHigh, attHigh, relHigh)
                val gLow = compGain(envLow, thrLow, ratioLow)
                val gMid = compGain(envMid, thrMid, ratioMid)
                val gHigh = compGain(envHigh, thrHigh, ratioHigh)

                val total = compMakeup * outGain
                l = (lLow * gLow + lMid * gMid + lHigh * gHigh) * total
                r = (rLow * gLow + rMid * gMid + rHigh * gHigh) * total
            } else if (outGain != 1f) {
                l *= outGain
                r *= outGain
            }

            // 9) 软限幅（透明区 0.78，上限 0.985）
            l = softClip(l)
            r = softClip(r)

            buf[base] = l
            if (stereo) buf[base + 1] = r else if (channelsIn == 1) buf[base] = l
            outL = l
            outR = r
        }
    }

    private fun updateEnv(peak: Float, env: Float, att: Float, rel: Float): Float =
        if (peak > env) env + (peak - env) * att else env + (peak - env) * rel

    private fun compGain(env: Float, threshold: Float, ratio: Float): Float =
        if (env > threshold && env > 1e-6f) (threshold / env).pow(1f - 1f / ratio) else 1f

    private fun softClip(x: Float): Float {
        val a = abs(x)
        if (a <= LIMIT_THRESHOLD) return x
        val y = LIMIT_THRESHOLD + (LIMIT_CEILING - LIMIT_THRESHOLD) *
            tanh((a - LIMIT_THRESHOLD) / (LIMIT_CEILING - LIMIT_THRESHOLD))
        return y * sign(x)
    }

    companion object {
        const val LIMIT_THRESHOLD = 0.82f
        const val LIMIT_CEILING = 0.99f
        const val PROFILE_DEFAULT = 0   // 有线耳机 / 未知：中性
        const val PROFILE_SPEAKER = 1   // 外放扬声器
        const val PROFILE_BLUETOOTH = 2 // 蓝牙耳机 / 音箱
    }
}
package com.manting.player.dsp

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 卷积混响（Convolution Reverb）：把输入与一个立体声厅堂脉冲响应（IR）做分块 FFT 卷积。
 *
 * - IR 程序化合成：频率相关衰减的扩散噪声 + 稀疏早期反射，随「空间大小」调整混响时长（0.35~1.3s），
 *   随「阻尼」调整高频衰减速度，左右声道独立噪声保证立体声宽度。
 * - 均匀分块卷积：块长 1024、FFT 2048，块延迟约 21ms（充当预延迟），频谱只计算 0~N/2 再镜像，
 *   兼顾音质和手机 CPU 占用。
 * - 类名沿用 FreeverbStereo 以兼容既有调用。
 */
class FreeverbStereo {
    private var sampleRate = 44100
    private var roomCur = 0.6f
    private var dampCur = 0.5f
    private var configured = false

    private var partCount = 0
    private var curKey = ""

    // 频域 IR 与输入历史（正频率 0..BINS-1）
    private var hReL: Array<FloatArray> = emptyArray()
    private var hImL: Array<FloatArray> = emptyArray()
    private var hReR: Array<FloatArray> = emptyArray()
    private var hImR: Array<FloatArray> = emptyArray()

    private var histReL: Array<FloatArray> = emptyArray()
    private var histImL: Array<FloatArray> = emptyArray()
    private var histReR: Array<FloatArray> = emptyArray()
    private var histImR: Array<FloatArray> = emptyArray()
    private var histPos = 0

    // 输入块
    private val inL = FloatArray(BLOCK)
    private val inR = FloatArray(BLOCK)
    private val mixL = FloatArray(BLOCK)
    private val mixR = FloatArray(BLOCK)
    private var inFill = 0

    // 输出块（下一块时间内逐样本输出）
    private val outL = FloatArray(BLOCK)
    private val outR = FloatArray(BLOCK)
    private var outIdx = BLOCK
    private val overlapL = FloatArray(BLOCK)
    private val overlapR = FloatArray(BLOCK)

    // FFT 工作区
    private val workRe = FloatArray(FFT_SIZE)
    private val workIm = FloatArray(FFT_SIZE)
    private val accRe = FloatArray(BINS)
    private val accIm = FloatArray(BINS)

    var lastWetL = 0f
        private set
    var lastWetR = 0f
        private set

    fun configure(fs: Int) {
        val newFs = fs.coerceIn(8000, 192000)
        if (configured && newFs == sampleRate) return
        sampleRate = newFs
        configured = true
        curKey = ""
        reset()
        setParams(roomCur, dampCur)
    }

    /** 供上层在非音频线程预先合成 IR，避免拖动滑杆时在音频线程里第一次生成 IR。 */
    fun prebuild(roomSize: Float, damping: Float) {
        if (!configured) return
        getIr(sampleRate, quantRoom(roomSize), quantDamp(damping))
    }

    fun setParams(roomSize: Float, damping: Float) {
        val room = roomSize.coerceIn(0f, 1f)
        val damp = damping.coerceIn(0f, 1f)
        roomCur = room; dampCur = damp
        val key = keyOf(sampleRate, quantRoom(room), quantDamp(damp))
        if (key == curKey && partCount > 0) return
        curKey = key
        val ir = getIr(sampleRate, quantRoom(room), quantDamp(damp))
        assignIr(ir)
    }

    private fun assignIr(ir: IrData) {
        partCount = ir.partCount
        hReL = ir.reL; hImL = ir.imL; hReR = ir.reR; hImR = ir.imR
        histReL = Array(partCount) { FloatArray(BINS) }
        histImL = Array(partCount) { FloatArray(BINS) }
        histReR = Array(partCount) { FloatArray(BINS) }
        histImR = Array(partCount) { FloatArray(BINS) }
        histPos = 0
    }

    fun reset() {
        inFill = 0
        outIdx = BLOCK
        inL.fill(0f); inR.fill(0f); outL.fill(0f); outR.fill(0f)
        overlapL.fill(0f); overlapR.fill(0f)
        if (partCount > 0) {
            for (p in 0 until partCount) {
                histReL[p].fill(0f); histImL[p].fill(0f)
                histReR[p].fill(0f); histImR[p].fill(0f)
            }
        }
        histPos = 0
        lastWetL = 0f; lastWetR = 0f
    }

    /**
     * 输入单声道/立体声样本，结果写入 lastWetL / lastWetR（未乘 wet 系数）。
     * 分块卷积有 BLOCK（约 21ms@48k）的固有延迟，正好作为混响预延迟。
     */
    fun process(inSampleL: Float, inSampleR: Float) {
        // 1) 输出上一块已算好的湿声
        if (outIdx < BLOCK) {
            lastWetL = outL[outIdx]
            lastWetR = outR[outIdx]
            outIdx++
        } else {
            lastWetL = 0f
            lastWetR = 0f
        }
        if (partCount == 0) return

        // 2) 收集输入块
        inL[inFill] = inSampleL
        inR[inFill] = inSampleR
        inFill++
        if (inFill < BLOCK) return
        inFill = 0

        // 3) 左右声道先做交叉混合（交叉喂声 + 独立 IR → 湿声左右去相关、声场明显变宽）
        for (i in 0 until BLOCK) {
            val l = inL[i]; val r = inR[i]
            mixL[i] = 0.62f * l + 0.38f * r
            mixR[i] = 0.62f * r + 0.38f * l
        }
        val pos = histPos
        convolveBlock(mixL, histReL, histImL, hReL, hImL, overlapL, outL, pos)
        // 4) 右声道卷积（与左声道共用同一个历史写入位置）
        convolveBlock(mixR, histReR, histImR, hReR, hImR, overlapR, outR, pos)
        histPos++
        if (histPos >= partCount) histPos = 0
        outIdx = 0
    }

    private fun convolveBlock(
        input: FloatArray,
        histRe: Array<FloatArray>,
        histIm: Array<FloatArray>,
        hRe: Array<FloatArray>,
        hIm: Array<FloatArray>,
        overlap: FloatArray,
        out: FloatArray,
        histPos: Int
    ) {
        // 输入块 FFT（实信号补零成 2048 点复数）
        for (i in 0 until FFT_SIZE) {
            workRe[i] = if (i < BLOCK) input[i] else 0f
            workIm[i] = 0f
        }
        fft(workRe, workIm, false)

        // 当前输入块的正频率谱存入历史环
        val xRe = histRe[histPos]
        val xIm = histIm[histPos]
        for (k in 0 until BINS) {
            xRe[k] = workRe[k]
            xIm[k] = workIm[k]
        }

        // 频域累加：Y = Σ X_{n-p} · H_p
        accRe.fill(0f); accIm.fill(0f)
        for (p in 0 until partCount) {
            var idx = histPos - p
            if (idx < 0) idx += partCount
            val hr = histRe[idx]; val hi = histIm[idx]
            val gr = hRe[p]; val gi = hIm[p]
            for (k in 0 until BINS) {
                val ar = hr[k]; val ai = hi[k]
                val br = gr[k]; val bi = gi[k]
                accRe[k] += ar * br - ai * bi
                accIm[k] += ar * bi + ai * br
            }
        }
        // 由共轭对称补全负频率，逆 FFT
        for (k in 0 until BINS) {
            workRe[k] = accRe[k]
            workIm[k] = accIm[k]
        }
        for (k in 1 until BINS - 1) {
            workRe[FFT_SIZE - k] = accRe[k]
            workIm[FFT_SIZE - k] = -accIm[k]
        }
        fft(workRe, workIm, true)

        // 重叠相加：本块前 BLOCK 个样本 + 上一块尾部的 overlap
        for (i in 0 until BLOCK) {
            out[i] = workRe[i] + overlap[i]
            overlap[i] = workRe[i + BLOCK]
        }
    }

    // ------------------------------------------------------------------
    // IR 合成与缓存
    // ------------------------------------------------------------------

    private data class IrData(
        val partCount: Int,
        val reL: Array<FloatArray>,
        val imL: Array<FloatArray>,
        val reR: Array<FloatArray>,
        val imR: Array<FloatArray>
    )

    companion object {
        private const val BLOCK = 1024
        private const val FFT_SIZE = 2048
        private const val BINS = FFT_SIZE / 2 + 1
        private val cache = ConcurrentHashMap<String, IrData>()
        private val fftRe = FloatArray(FFT_SIZE)
        private val fftIm = FloatArray(FFT_SIZE)

        private fun quantRoom(v: Float): Float = (Math.round(v.coerceIn(0f, 1f) * 10f) / 10f).toFloat()
        private fun quantDamp(v: Float): Float = (Math.round(v.coerceIn(0f, 1f) * 10f) / 10f).toFloat()
        private fun keyOf(fs: Int, room: Float, damp: Float) = "${fs}_${room}_${damp}"

        @Synchronized
        private fun getIr(fs: Int, room: Float, damp: Float): IrData {
            val key = keyOf(fs, room, damp)
            cache[key]?.let { return it }
            val ir = buildIr(fs, room, damp)
            if (cache.size >= 10) cache.clear()
            cache[key] = ir
            return ir
        }

        /** 合成一条立体声厅堂 IR：扩散噪声 × 指数衰减 × 频率相关阻尼 + 稀疏早期反射。 */
        private fun buildIr(fs: Int, room: Float, damp: Float): IrData {
            val durSec = 0.50f + room * 1.35f // 0.50s ~ 1.85s（更大的厅堂尾音）
            val total = (durSec * fs).toInt().coerceAtLeast(BLOCK)
            val partCount = (total + BLOCK - 1) / BLOCK
            val len = partCount * BLOCK
            val out = IrData(
                partCount,
                Array(partCount) { FloatArray(BINS) }, Array(partCount) { FloatArray(BINS) },
                Array(partCount) { FloatArray(BINS) }, Array(partCount) { FloatArray(BINS) }
            )
            val a = makeIrChannel(fs, room, damp, len, total, seed = 1001 + (room * 100).toInt() * 7 + (damp * 100).toInt() * 13)
            val b = makeIrChannel(fs, room, damp, len, total, seed = 9001 + (room * 100).toInt() * 11 + (damp * 100).toInt() * 17)
            // 归一化：两条 IR 的能量各自归一到 0.55，保证湿声相对干声的响度稳定
            normalizeEnergy(a, 1.35f); normalizeEnergy(b, 1.35f)
            fillSpectra(a, out.reL, out.imL, partCount)
            fillSpectra(b, out.reR, out.imR, partCount)
            return out
        }

        private fun makeIrChannel(fs: Int, room: Float, damp: Float, len: Int, total: Int, seed: Int): FloatArray {
            val rng = Random(seed)
            val h = FloatArray(len)
            // 阻尼越大高频越少：一阶低通系数 0.15..0.85
            val lpCoef = (0.92f - damp * 0.62f).coerceIn(0.15f, 0.95f)
            val rt60 = (0.50f + room * 1.35f)
            var lp = 0f
            var lp2 = 0f
            val buildSamples = (0.012f * fs).toInt().coerceAtLeast(1)
            for (i in 0 until total) {
                val n = rng.nextFloat() * 2f - 1f
                lp += lpCoef * (n - lp)
                lp2 += lpCoef * (lp - lp2)
                val t = i.toFloat() / fs
                val env = exp((-6.9 * t / rt60).toDouble()).toFloat()
                val ramp = if (i < buildSamples) i.toFloat() / buildSamples else 1f
                h[i] = lp2 * env * ramp
            }
            // 稀疏早期反射（8~45ms），让声场先有清晰的空间轮廓
            val erTimes = floatArrayOf(0.011f, 0.017f, 0.023f, 0.031f, 0.041f)
            val erGains = floatArrayOf(0.55f, -0.42f, 0.34f, -0.26f, 0.20f)
            for (k in erTimes.indices) {
                val pos = (erTimes[k] * fs).toInt() + ((seed % 17) - 8) * 5
                if (pos in 0 until total) {
                    h[pos] += erGains[k] * (0.9f - damp * 0.35f)
                    if (pos + 1 < total) h[pos + 1] += erGains[k] * 0.45f * (0.9f - damp * 0.35f)
                }
            }
            // 尾部淡出避免截断噪声
            val fade = (0.06f * fs).toInt().coerceAtLeast(1)
            for (i in 0 until minOf(fade, total)) {
                val idx = total - 1 - i
                h[idx] *= i.toFloat() / fade
            }
            return h
        }

        private fun normalizeEnergy(h: FloatArray, target: Float) {
            var sum = 0.0
            for (v in h) sum += v.toDouble() * v
            if (sum <= 1e-12) return
            val g = (target / sqrt(sum)).toFloat()
            for (i in h.indices) h[i] *= g
        }

        private fun fillSpectra(h: FloatArray, re: Array<FloatArray>, im: Array<FloatArray>, partCount: Int) {
            for (p in 0 until partCount) {
                for (i in 0 until FFT_SIZE) {
                    fftRe[i] = if (i < BLOCK) h[p * BLOCK + i] else 0f
                    fftIm[i] = 0f
                }
                fft(fftRe, fftIm, false)
                for (k in 0 until BINS) {
                    re[p][k] = fftRe[k]
                    im[p][k] = fftIm[k]
                }
            }
        }

        /** 原地基 2 复数 FFT（fftSize 必须是 2 的幂）。inverse=true 时做 IFFT 并除以 N。 */
        private fun fft(re: FloatArray, im: FloatArray, inverse: Boolean) {
            val n = re.size
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
                j = j xor bit
                if (i < j) {
                    val tr = re[i]; re[i] = re[j]; re[j] = tr
                    val ti = im[i]; im[i] = im[j]; im[j] = ti
                }
            }
            var len = 2
            val sign = if (inverse) 1.0 else -1.0
            while (len <= n) {
                val ang = 2.0 * PI / len * sign
                val wr = cos(ang).toFloat()
                val wi = sin(ang).toFloat()
                var i = 0
                while (i < n) {
                    var cr = 1f
                    var ci = 0f
                    val half = len shr 1
                    for (k in 0 until half) {
                        val ur = re[i + k]; val ui = im[i + k]
                        val xr = re[i + k + half]; val xi = im[i + k + half]
                        val vr = xr * cr - xi * ci
                        val vi = xr * ci + xi * cr
                        re[i + k] = ur + vr; im[i + k] = ui + vi
                        re[i + k + half] = ur - vr; im[i + k + half] = ui - vi
                        val ncr = cr * wr - ci * wi
                        ci = cr * wi + ci * wr
                        cr = ncr
                    }
                    i += len
                }
                len = len shl 1
            }
            if (inverse) {
                for (i in 0 until n) { re[i] /= n; im[i] /= n }
            }
        }
    }
}

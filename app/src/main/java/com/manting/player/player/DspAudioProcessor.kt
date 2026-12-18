package com.manting.player.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import com.manting.player.dsp.DspEngine
import com.manting.player.dsp.EffectParams
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 把自研 [DspEngine] 接入 Media3/ExoPlayer 的音频处理器链：
 * 解码后的 PCM 经过慢听音效链处理后再送入 AudioTrack。
 *
 * 注意 Media3 的缓冲约定：`replaceOutputBuffer(size)` 返回的缓冲处于写模式（position=0、limit=capacity），
 * 写完数据后必须自己 `position(0) + limit(写满的字节数)` 切回读模式，否则管线会把未写入的垃圾字节当成 PCM 送出去。
 *
 * 1.8.1 修复两处会让「音效像没开」的真问题：
 * 1) 24bit / 32bit / float / 8bit 解码格式以前一律按 16bit 硬算，结果是电杂音、音效听不出来；
 *    现在按真实位深逐样本换算，不支持的格式安全直通。
 * 2) 单声道流（网络音源很常见）以前 side 信号恒为 0，声场宽度 / 3D 环绕 / 立体声混响全部失效；
 *    现在单声道会先做「去相关扩宽」成假立体声再处理，音效在任何音源上都能听出来。
 * 3) 每次格式变化、每块音频都会与界面音效状态对齐一次（[syncParams]），避免引擎被留在原声/旧参数上。
 */
class DspAudioProcessor(private val engine: DspEngine) : BaseAudioProcessor() {

    private var floatBuf = FloatArray(0)
    private var lastUiParams: EffectParams? = null

    private var inputChannels = 2
    private var outputChannels = 2
    /** 自己记一份解码格式：Media3 的 inputAudioFormat 只有在 flush 之后才有效，
     *  极端情况下会拿到 NOT_SET(-1/-1/-1)，那样以前会整条链静默直通（=音效像没开）。 */
    private var currentFormat: AudioFormat? = null

    // 单声道扩宽用的短延时线（右声道略延后 + 轻微去相关，做出自然的宽度而不是梳状染色）
    private var decorDelay = FloatArray(0)
    private var decorIdx = 0
    private var decorSamples = 0

    /** 界面选的音效状态与引擎里的一致：界面一换参数就推进引擎并强制重建系数。 */
    private fun syncParams() {
        val ui = DspController.params.value
        if (ui !== lastUiParams) {
            lastUiParams = ui
            engine.setParams(ui)
            engine.requestReapply()
        }
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        currentFormat = inputAudioFormat
        inputChannels = inputAudioFormat.channelCount
        val bytes = encodingBytes(inputAudioFormat.encoding)
        if (bytes == 0 || inputChannels !in 1..8) {
            DspStats.onConfigure(inputAudioFormat.sampleRate, inputChannels, inputAudioFormat.encoding)
            DspStats.note = "未处理：${DspStats.encodingLabel()} ${inputChannels}ch"
            outputChannels = inputChannels.coerceAtLeast(1)
            return inputAudioFormat
        }

        // 统一按双声道处理输出：单声道/多声道（5.1 无损）都要能听出音效
        outputChannels = 2
        DspStats.onConfigure(inputAudioFormat.sampleRate, inputChannels, inputAudioFormat.encoding)
        if (inputChannels == 1) DspStats.note = "单声道音源 → 已扩宽为立体声"
        if (inputChannels > 2) DspStats.note = "${inputChannels} 声道音源 → 已下混为立体声"

        engine.configure(inputAudioFormat.sampleRate, 2)
        val fs = inputAudioFormat.sampleRate.coerceIn(8000, 192000)
        decorSamples = (fs * 0.011f).toInt().coerceAtLeast(8)
        if (decorDelay.size != decorSamples) decorDelay = FloatArray(decorSamples)
        decorDelay.fill(0f)
        decorIdx = 0

        // 新格式/新曲目进来时重新对一次参数，保证「换了音源照样有音效」
        lastUiParams = null
        syncParams()

        return if (inputChannels == 2) inputAudioFormat
        else AudioFormat(inputAudioFormat.sampleRate, 2, inputAudioFormat.encoding)
    }

    override fun onFlush() {
        DspStats.flushCalls += 1
        if (DspStats.flushCalls % 5 == 1L) DspStats.event("flush #${DspStats.flushCalls}")
        engine.resetState()
    }

    override fun onReset() {
        DspStats.resetCalls += 1
        engine.resetState()
    }

    /** 每个样本的字节数；不支持的编码返回 0。 */
    private fun encodingBytes(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_8BIT -> 1
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT -> 4
        C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    private fun readSample(src: ByteBuffer, enc: Int, index: Int): Float = when (enc) {
        C.ENCODING_PCM_FLOAT -> src.getFloat(index * 4)
        C.ENCODING_PCM_16BIT -> src.getShort(index * 2) * (1f / 32768f)
        C.ENCODING_PCM_24BIT -> {
            val p = index * 3
            val v = (src.get(p).toInt() and 0xFF) or
                ((src.get(p + 1).toInt() and 0xFF) shl 8) or
                (src.get(p + 2).toInt() shl 16)
            v * (1f / 8388608f)
        }
        C.ENCODING_PCM_32BIT -> src.getInt(index * 4).toFloat() * (1f / 2147483648f)
        else -> ((src.get(index).toInt() and 0xFF) - 128) * (1f / 128f) // 8bit 无符号
    }

    private fun writeSample(out: ByteBuffer, enc: Int, index: Int, value: Float) {
        val v = value.coerceIn(-1f, 1f)
        when (enc) {
            C.ENCODING_PCM_FLOAT -> out.putFloat(index * 4, v)
            C.ENCODING_PCM_16BIT ->
                out.putShort(index * 2, (v * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
            C.ENCODING_PCM_24BIT -> {
                val s = (v * 8388607f).roundToInt().coerceIn(-8388608, 8388607)
                val p = index * 3
                out.put(p, (s and 0xFF).toByte())
                out.put(p + 1, ((s shr 8) and 0xFF).toByte())
                out.put(p + 2, ((s shr 16) and 0xFF).toByte())
            }
            C.ENCODING_PCM_32BIT -> {
                val s = (v.toDouble() * 2147483647.0).toLong().coerceIn(-2147483648L, 2147483647L)
                out.putInt(index * 4, s.toInt())
            }
            else -> out.put(index, ((v * 127f).roundToInt().coerceIn(-128, 127) + 128).toByte())
        }
    }

    private fun replaceBuffer(size: Int): ByteBuffer {
        val out = replaceOutputBuffer(size)
        out.order(ByteOrder.LITTLE_ENDIAN)
        return out
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val tStart = System.nanoTime()
        try {
            queueInputInner(inputBuffer)
        } finally {
            val cost = System.nanoTime() - tStart
            val fmt = currentFormat
            val bps = encodingBytes(fmt?.encoding ?: 0)
            val ch = fmt?.channelCount ?: 0
            val frames = if (bps > 0 && ch > 0) inputBuffer.limit().toLong() / (bps.toLong() * ch) else 0L
            // 换算成“处理 1 秒音频耗掉多少秒 CPU”
            val sr = fmt?.sampleRate ?: 0
            val audioNanos = if (sr > 0 && frames > 0) frames * 1_000_000_000L / sr.toLong() else 0L
            if (audioNanos > 0) {
                val ratio = cost.toFloat() / audioNanos
                DspStats.realtimeRatio = DspStats.realtimeRatio * 0.9f + ratio * 0.1f
            }
        }
    }

    private fun queueInputInner(inputBuffer: ByteBuffer) {
        DspStats.calls += 1
        DspStats.bytes += inputBuffer.remaining()
        val raw = inputAudioFormat
        // inputAudioFormat 可能是 NOT_SET（flush 前 / 某些重配路径），退回自己记录的格式
        val fmt = if (raw.sampleRate > 0 && raw.channelCount > 0 && encodingBytes(raw.encoding) > 0) raw
        else currentFormat ?: raw
        val size = inputBuffer.remaining()
        if (size <= 0) return
        syncParams()

        val enc = fmt.encoding
        val channelsIn = fmt.channelCount
        val bps = encodingBytes(enc)
        val frames = size / (max(bps, 1) * max(channelsIn, 1))
        if (bps == 0 || channelsIn !in 1..8 || frames <= 0) {
            DspStats.note = "未处理：${DspStats.encodingLabel()} ${channelsIn}ch ${DspStats.rateLabel()}"
            if (DspStats.calls % 200 == 1L) DspStats.event("跳过硬算 $channelsIn ch/${DspStats.encodingLabel()}")
            // 不支持的交错格式（多声道 / 透传编码）原样放行，绝不硬算
            val out = replaceBuffer(size)
            out.put(inputBuffer.duplicate())
            inputBuffer.position(inputBuffer.limit())
            out.position(0)
            out.limit(size)
            return
        }

        val src = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val total = frames * 2
        val outSize = total * bps

        val effectsOff = !engine.currentParams().enabled
        if (effectsOff) DspStats.onProcess(frames, false, "flat")

        if (effectsOff && channelsIn == 2) {
            // 音效关闭 + 立体声：按原始位深 1:1 透传，不做任何转换（无损直通）
            val out = replaceBuffer(size)
            out.put(inputBuffer.duplicate())
            inputBuffer.position(inputBuffer.limit())
            out.position(0)
            out.limit(size)
            return
        }

        if (floatBuf.size < total) floatBuf = FloatArray(total)
        val buf = floatBuf

        if (channelsIn == 2) {
            for (i in 0 until total) buf[i] = readSample(src, enc, i)
        } else if (channelsIn > 2) {
            // 5.1 等多声道无损：取左/右主声道做双声道处理（前后环绕混入一点点，避免丢氛围）
            for (i in 0 until frames) {
                val base = i * channelsIn
                val l = readSample(src, enc, base)
                val r = readSample(src, enc, base + 1)
                val c = readSample(src, enc, base + 2)
                val surround = if (channelsIn >= 6) (readSample(src, enc, base + 4) + readSample(src, enc, base + 5)) * 0.5f else 0f
                buf[i * 2] = l + c * 0.15f + surround * 0.12f
                buf[i * 2 + 1] = r + c * 0.15f + surround * 0.12f
            }
        } else if (effectsOff) {
            // 音效关闭：单声道直接复制到左右，保持原声
            for (i in 0 until frames) {
                val m = readSample(src, enc, i)
                buf[i * 2] = m
                buf[i * 2 + 1] = m
            }
        } else {
            // 单声道：左=原声，右=11ms 延时版本 → 立刻有宽度与包围感
            for (i in 0 until frames) {
                val m = readSample(src, enc, i)
                val delayed = decorDelay[decorIdx]
                decorDelay[decorIdx] = m
                decorIdx++
                if (decorIdx >= decorSamples) decorIdx = 0
                buf[i * 2] = m
                buf[i * 2 + 1] = m * 0.72f + delayed * 0.42f
            }
        }

        if (!effectsOff) {
            engine.process(buf, frames, 2)
            DspStats.onProcess(frames, true, engine.lastAppliedPresetId)
        }

        val out = replaceBuffer(outSize)
        for (i in 0 until total) writeSample(out, enc, i, buf[i])
        // 消费掉全部输入（包括不足一帧的尾部字节）
        inputBuffer.position(inputBuffer.limit())
        // 切回读模式：position=0，limit=实际写入的字节数
        out.position(0)
        out.limit(outSize)
    }
}
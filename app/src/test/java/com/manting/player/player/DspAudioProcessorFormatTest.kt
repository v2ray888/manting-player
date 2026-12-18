package com.manting.player.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.manting.player.dsp.DspEngine
import com.manting.player.dsp.Presets
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin

/**
 * 回归测试：不同解码位深都要真正走音效链且不能出声异常。
 * 背景：1.8.0 之前 24bit / float 流被按 16bit 硬算，表现为“电杂音 + 音效像没开”。
 */
class DspAudioProcessorFormatTest {

    private val params = Presets.soundById("spatial3d")!!.params.copy(enabled = true, presetId = "spatial3d")

    private fun processor(): DspAudioProcessor {
        val engine = DspEngine()
        engine.setParams(params)
        DspController.update(params)
        return DspAudioProcessor(engine)
    }

    private fun sine(frames: Int, channels: Int, bps: Int, encoding: Int): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frames * channels * bps).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val v = sin(2.0 * Math.PI * 220.0 * i / 44100.0) * 0.5
            for (c in 0 until channels) {
                when (encoding) {
                    C.ENCODING_PCM_FLOAT -> buf.putFloat(v.toFloat())
                    C.ENCODING_PCM_16BIT -> buf.putShort((v * 32767).toInt().toShort())
                    C.ENCODING_PCM_24BIT -> {
                        val s = (v * 8388607).toInt()
                        buf.put((s and 0xFF).toByte())
                        buf.put(((s shr 8) and 0xFF).toByte())
                        buf.put(((s shr 16) and 0xFF).toByte())
                    }
                    C.ENCODING_PCM_32BIT -> buf.putInt((v * 2147483647).toInt())
                    else -> buf.put(((v * 127).toInt() + 128).toByte())
                }
            }
        }
        buf.position(0)
        return buf
    }

    private fun runThrough(encoding: Int, bps: Int) {
        val p = processor()
        val outFormat = p.configure(AudioFormat(44100, 2, encoding))
        assertTrue("不支持 $encoding", outFormat.channelCount == 2)
        p.flush()
        val input = sine(1024, 2, bps, encoding)
        val copy = input.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        p.queueInput(input)
        val out = p.output
        assertTrue("编码 $encoding 输出长度为 0", out.remaining() > 0)
        assertNotEquals("编码 $encoding 没有经过音效处理", copy, out)
    }

    @Test fun pcm16IsProcessed() = runThrough(C.ENCODING_PCM_16BIT, 2)

    @Test fun pcm24IsProcessed() = runThrough(C.ENCODING_PCM_24BIT, 3)

    @Test fun pcm32IsProcessed() = runThrough(C.ENCODING_PCM_32BIT, 4)

    @Test fun floatIsProcessed() = runThrough(C.ENCODING_PCM_FLOAT, 4)

    @Test fun pcm8IsProcessed() = runThrough(C.ENCODING_PCM_8BIT, 1)

    @Test fun monoStreamIsWidenedAndProcessed() {
        // 网络音源很常见的单声道流：必须升成双声道并真正过音效
        val p = processor()
        val outFormat = p.configure(AudioFormat(44100, 1, C.ENCODING_PCM_16BIT))
        assertTrue("单声道应升级为双声道输出", outFormat.channelCount == 2)
        p.flush()
        val input = sine(2048, 1, 2, C.ENCODING_PCM_16BIT)
        p.queueInput(input)
        val out = p.output
        // 输入 2048 帧 * 1ch * 2B = 4096B；输出应为 2048 帧 * 2ch * 2B = 8192B
        assertTrue("单声道输出长度不对: ${out.remaining()}", out.remaining() == 8192)
        val l0 = out.getShort(0)
        val r0 = out.getShort(2)
        var differ = 0
        for (i in 0 until 2048) {
            if (out.getShort(i * 4) != out.getShort(i * 4 + 2)) differ++
        }
        assertTrue("左右声道完全一样，没有扩宽（l=$l0 r=$r0）", differ > 100)
    }

    @Test fun oneKhzFrom48kStillAppliesEffect() {
        // 模拟“本地 44.1kHz → 在线流 48kHz”切换：换采样率后音效必须还在
        val p = processor()
        p.configure(AudioFormat(44100, 2, C.ENCODING_PCM_16BIT))
        p.flush()
        p.queueInput(sine(512, 2, 2, C.ENCODING_PCM_16BIT))
        p.flush()
        p.configure(AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
        p.flush()
        val input = sine(1024, 2, 4, C.ENCODING_PCM_FLOAT)
        val copy = input.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        p.queueInput(input)
        assertNotEquals("换采样率/位深后音效失效", copy, p.output)
    }
}
package com.manting.player.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.manting.player.dsp.DspEngine
import com.manting.player.dsp.EffectParams
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DspAudioProcessorTest {

    /** 音效关闭时应 1:1 透传，且输出缓冲必须处于读模式（position=0、limit=写入字节数）。 */
    @Test
    fun outputIsInReadModeAndBitExactWhenEffectsOff() {
        DspController.update(EffectParams().copy(enabled = false)) // 清掉其他用例留下的全局音效状态
        val processor = DspAudioProcessor(DspEngine())
        val format = AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        assertEquals(format, processor.configure(format))
        processor.flush()

        // 第一块：填满内部缓冲
        val frames1 = 1000
        val pcm1 = ByteBuffer.allocateDirect(frames1 * 4).order(ByteOrder.nativeOrder())
        val s1 = pcm1.asShortBuffer()
        for (i in 0 until frames1 * 2) s1.put(i, (i % 4000 - 2000).toShort())
        pcm1.position(0)
        processor.queueInput(pcm1)
        assertEquals("输入应被完全消费", 0, pcm1.remaining())
        val out1 = processor.getOutput()
        assertEquals("第一块输出应为 1000 帧", frames1 * 4, out1.remaining())
        val got1 = ShortArray(frames1 * 2)
        out1.order(ByteOrder.nativeOrder()).asShortBuffer().get(got1)
        for (i in got1.indices) assertEquals("sample $i", (i % 4000 - 2000).toShort(), got1[i])

        // 第二块：比内部缓冲小，输出必须恰好是新数据长度，不能夹带残留垃圾字节
        val frames2 = 500
        val pcm2 = ByteBuffer.allocateDirect(frames2 * 4).order(ByteOrder.nativeOrder())
        val s2 = pcm2.asShortBuffer()
        for (i in 0 until frames2 * 2) s2.put(i, (3000 - i % 3000).toShort())
        pcm2.position(0)
        processor.queueInput(pcm2)
        val out2 = processor.getOutput()
        assertEquals("第二块输出应为 500 帧，不能把缓冲尾部残留当数据", frames2 * 4, out2.remaining())
        val got2 = ShortArray(frames2 * 2)
        out2.order(ByteOrder.nativeOrder()).asShortBuffer().get(got2)
        for (i in got2.indices) assertEquals("sample $i", (3000 - i % 3000).toShort(), got2[i])
    }

    /** float PCM 输入（24bit 解码后保留精度）：音效关闭时逐样本原样透传。 */
    @Test
    fun floatPcmPassesThroughExactlyWhenEffectsOff() {
        DspController.update(EffectParams().copy(enabled = false))
        val processor = DspAudioProcessor(DspEngine())
        val format = AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT)
        assertEquals(format, processor.configure(format))
        processor.flush()

        val frames = 300
        val pcm = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        val inF = pcm.asFloatBuffer()
        val expected = FloatArray(frames * 2)
        for (i in expected.indices) {
            expected[i] = ((i * 0.00137) % 1.0 - 0.5).toFloat() * 0.9f
            inF.put(i, expected[i])
        }
        pcm.position(0)
        processor.queueInput(pcm)
        val out = processor.getOutput()
        assertEquals(frames * 8, out.remaining())
        val got = FloatArray(frames * 2)
        out.order(ByteOrder.nativeOrder()).asFloatBuffer().get(got)
        for (i in got.indices) assertEquals("float sample $i", expected[i], got[i], 0f)
    }
}

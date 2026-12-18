package com.manting.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcTest {

    @Test
    fun parsesStandardLrcWithMultipleTimestampsAndOffset() {
        val text = """
            [ti:测试]
            [offset:500]
            [00:01.00]第一行
            [00:02.50][00:05.00]重复行
            [01:02:30]冒号毫秒
            [00:03]整秒
            [00:04.5]一位小数
            [00:06.123]三位小数
        """.trimIndent()
        val lines = Lrc.parse(text)
        // offset +500ms 应用到所有时间戳
        assertEquals(
            listOf(
                LrcLine(1500, "第一行"),
                LrcLine(3000, "重复行"),
                LrcLine(3500, "整秒"),
                LrcLine(5000, "一位小数"),
                LrcLine(5500, "重复行"),
                LrcLine(6623, "三位小数"),
                LrcLine(62800, "冒号毫秒") // [01:02:30] = 62300ms，再加 offset 500ms
            ),
            lines
        )
    }

    @Test
    fun negativeOffsetClampsToZero() {
        val lines = Lrc.parse("[offset:-5000]\n[00:02.00]晚点出现")
        assertEquals(1, lines.size)
        assertEquals(0L, lines[0].timeMs)
    }

    @Test
    fun ignoresMetadataAndBlankContent() {
        val lines = Lrc.parse("[ar:歌手]\n[00:10.00]\n\n[00:20.00]  有内容  ")
        assertEquals(listOf(LrcLine(20000, "有内容")), lines)
    }

    @Test
    fun blankOrNonLrcReturnsEmpty() {
        assertTrue(Lrc.parse("").isEmpty())
        assertTrue(Lrc.parse("   \n  ").isEmpty())
        assertTrue(Lrc.parse("这是一段普通文本\n没有时间标签").isEmpty())
    }

    @Test
    fun indexAtFindsLastLineNotAfterPosition() {
        val lines = listOf(
            LrcLine(1000, "a"),
            LrcLine(3000, "b"),
            LrcLine(3000, "b2"),
            LrcLine(5000, "c")
        )
        assertEquals(-1, Lrc.indexAt(lines, 0))
        assertEquals(-1, Lrc.indexAt(lines, 999))
        assertEquals(0, Lrc.indexAt(lines, 1000))
        assertEquals(0, Lrc.indexAt(lines, 2999))
        assertEquals(2, Lrc.indexAt(lines, 3000))
        assertEquals(2, Lrc.indexAt(lines, 4999))
        assertEquals(3, Lrc.indexAt(lines, 5000))
        assertEquals(3, Lrc.indexAt(lines, 999_999))
    }

    @Test
    fun indexAtOnEmptyListIsMinusOne() {
        assertEquals(-1, Lrc.indexAt(emptyList(), 12345))
    }

    @Test
    fun plainLinesSplitsAndTrims() {
        assertEquals(listOf("第一句", "第二句"), Lrc.plainLines("  第一句 \n\n  第二句\n"))
        assertTrue(Lrc.plainLines("  \n ").isEmpty())
    }
}
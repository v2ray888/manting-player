package com.manting.player.data

/** 一行 LRC 歌词。 */
data class LrcLine(val timeMs: Long, val text: String)

/**
 * LRC 歌词解析：支持 [mm:ss.xx]、[mm:ss:xx]、一行多个时间标签、[offset:ms] 偏移。
 * 同一时间戳的多行（例如原文 + 翻译）会全部保留。
 */
object Lrc {
    private val timeRegex = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val offsetRegex = Regex("\\[offset:\\s*([+-]?\\d+)]", RegexOption.IGNORE_CASE)

    fun parse(text: String): List<LrcLine> {
        if (text.isBlank()) return emptyList()
        var offset = 0L
        val lines = ArrayList<LrcLine>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val offsetMatch = offsetRegex.find(line)
            if (offsetMatch != null) {
                offset = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                continue
            }
            val matches = timeRegex.findAll(line).toList()
            if (matches.isEmpty()) continue
            val content = line.substring(matches.last().range.last + 1).trim()
            if (content.isEmpty()) continue
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].toLongOrNull() ?: continue
                val fracStr = m.groupValues[3]
                val frac = when (fracStr.length) {
                    0 -> 0L
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10
                    else -> (fracStr.substring(0, 3).toLongOrNull() ?: 0L)
                }
                val t = min * 60000L + sec * 1000L + frac
                lines.add(LrcLine(t, content))
            }
        }
        if (lines.isEmpty()) return emptyList()
        lines.sortBy { it.timeMs }
        return if (offset == 0L) lines else lines.map { it.copy(timeMs = (it.timeMs + offset).coerceAtLeast(0L)) }
    }

    /** 返回 <= positionMs 的最后一行下标；没有则返回 -1。 */
    fun indexAt(lines: List<LrcLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    /** 没有时间轴的纯文本歌词（按行拆分）。 */
    fun plainLines(text: String): List<String> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
}
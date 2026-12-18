package com.manting.player.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 独立歌词通道：LRCLIB（免费、无需 key、返回带时间轴的 LRC）。
 * 用作 JS 音源 lyric 动作失败时的兜底，覆盖中英文曲库都比较稳。
 */
object LrcRemote {

    private const val UA = "ManTingPlayer/1.10 (https://manting.local)"

    /** 按 歌名 + 歌手 + 时长 精确取一次，拿不到再走模糊搜索取最匹配的一条。 */
    fun fetch(title: String, artist: String, durationSec: Long, album: String = ""): String? {
        val t = title.trim()
        if (t.isEmpty()) return null
        val a = artist.trim().substringBefore('/').substringBefore('、').trim()

        exact(t, a, durationSec, album)?.let { return it }
        return search(t, a, durationSec)
    }

    private fun exact(title: String, artist: String, durationSec: Long, album: String): String? {
        val sb = StringBuilder("https://lrclib.net/api/get?track_name=")
            .append(enc(title))
        if (artist.isNotEmpty()) sb.append("&artist_name=").append(enc(artist))
        if (album.isNotEmpty()) sb.append("&album_name=").append(enc(album))
        if (durationSec > 0) sb.append("&duration=").append(durationSec)
        val body = get(sb.toString()) ?: return null
        return pickLyric(body)
    }

    private fun search(title: String, artist: String, durationSec: Long): String? {
        val q = if (artist.isNotEmpty()) "$title $artist" else title
        val url = "https://lrclib.net/api/search?q=" + enc(q)
        val body = get(url) ?: return null
        val arr = runCatching { org.json.JSONArray(body) }.getOrNull() ?: return null
        var best: String? = null
        var bestScore = Int.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val synced = o.optString("syncedLyrics").trim()
            if (synced.isEmpty()) continue
            val dur = o.optDouble("duration", 0.0).toLong()
            val score = if (durationSec > 0 && dur > 0) kotlin.math.abs(dur - durationSec).toInt() else 999
            if (score < bestScore) {
                bestScore = score
                best = synced
            }
        }
        // 时长差超过 12 秒视为不是同一首，宁可不显示也不显示错的
        return if (bestScore <= 12) best else null
    }

    private fun pickLyric(body: String): String? {
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val synced = o.optString("syncedLyrics").trim()
        if (synced.isNotEmpty()) return synced
        val plain = o.optString("plainLyrics").trim()
        return plain.ifEmpty { null }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 8000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}
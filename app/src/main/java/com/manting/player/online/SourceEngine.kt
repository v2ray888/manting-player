package com.manting.player.online

import com.manting.player.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

/**
 * 在线音源执行引擎：负责声明式模板的请求、字段抽取、播放地址解析、歌词获取与播放列表解析。
 * 纯 JVM 实现（不依赖 Android API），可以直接在单元测试里对本地 HTTP 服务做端到端验证。
 */
class SourceEngine(
    private val userAgent: String = "Mozilla/5.0 (Linux; Android 14; ManTing/1.0) AppleWebKit/537.36"
) {

    suspend fun search(source: OnlineSource, keyword: String, page: Int = 1): List<Track> =
        withContext(Dispatchers.IO) { searchBlocking(source, keyword, page) }

    fun searchBlocking(source: OnlineSource, keyword: String, page: Int = 1): List<Track> {
        val req = source.search ?: throw IOException("该音源不支持搜索")
        if (req.url.isBlank()) throw IOException("search.url 为空")
        val url = substitute(req.url, keyword, null, page.toString())
        val body = substitute(req.body, keyword, null, page.toString())
        val text = execute(url, req.method, req.headers, body)
        val root: Any = try {
            JSONTokener(text).nextValue()
        } catch (e: Exception) {
            throw IOException("接口返回的不是有效 JSON：${e.message}")
        }
        val listVal = JsonPath.resolve(root, req.list.trim().ifEmpty { "$" })
            ?: throw IOException("未在返回数据中找到列表路径「${req.list}」")
        val array: JSONArray = when (listVal) {
            is JSONArray -> listVal
            is JSONObject -> JSONArray().put(listVal)
            else -> throw IOException("列表路径「${req.list}」不是数组")
        }
        val out = ArrayList<Track>(array.length())
        for (i in 0 until array.length()) {
            buildTrack(array.opt(i), source, req)?.let { out.add(it) }
        }
        return out
    }

    /** 解析可播放地址；如果搜索阶段已给出直链则原样返回。 */
    suspend fun resolve(source: OnlineSource, track: Track): Track = withContext(Dispatchers.IO) {
        resolveBlocking(source, track)
    }

    fun resolveBlocking(source: OnlineSource, track: Track): Track {
        if (track.uri.startsWith("http") && !track.uri.contains("{id}")) return track
        val detail = source.detail ?: throw IOException("该音源未配置 detail，无法解析播放地址")
        val songId = songIdOf(source, track)
        val url = substitute(detail.url, null, songId, "1")
        val urlPath = detail.fields["url"]
        if (urlPath.isNullOrBlank()) {
            // 详情地址本身即音频流
            return track.copy(uri = url)
        }
        val body = substitute(detail.body, null, songId, "1")
        val text = execute(url, detail.method, detail.headers, body)
        val root: Any = try {
            JSONTokener(text).nextValue()
        } catch (e: Exception) {
            throw IOException("详情接口返回的不是有效 JSON：${e.message}")
        }
        val real = JsonPath.resolveString(root, urlPath)
            ?.let { substitute(it, null, songId, "1") }
            ?.trim()
            .orEmpty()
        if (real.isBlank() || (!real.startsWith("http") && !real.startsWith("//"))) {
            throw IOException("详情接口未返回有效的播放地址（${detail.fields["url"]}）")
        }
        return track.copy(uri = if (real.startsWith("//")) "https:$real" else real)
    }

    /** 获取歌词文本（LRC）。依次尝试：曲目内联歌词 → 曲目歌词链接 → 音源 lyric 模板。 */
    suspend fun fetchLyric(source: OnlineSource?, track: Track): String? = withContext(Dispatchers.IO) {
        if (track.lyric.isNotBlank()) return@withContext track.lyric
        if (track.lyricUrl.isNotBlank()) {
            return@withContext try {
                execute(track.lyricUrl, "GET", emptyMap(), "")
            } catch (_: Exception) { null }
        }
        val lyr = source?.lyric ?: return@withContext null
        if (lyr.url.isBlank()) return@withContext null
        try {
            val id = if (source.id.isNotEmpty()) songIdOf(source, track) else track.id.substringAfterLast(':')
            val url = substitute(lyr.url, null, id, "1")
            val text = execute(url, "GET", lyr.headers, "")
            if (lyr.path.isBlank()) return@withContext text
            val root: Any = JSONTokener(text).nextValue()
            JsonPath.resolveString(root, lyr.path)
        } catch (_: Exception) {
            null
        }
    }

    /** 拉取并解析在线播放列表（M3U / PLS / JSON 数组 / 纯链接列表）。 */
    suspend fun fetchPlaylist(url: String, headers: Map<String, String> = emptyMap()): List<Track> =
        withContext(Dispatchers.IO) {
            val text = execute(url, "GET", headers, "")
            parsePlaylist(text, url)
        }

    fun parsePlaylist(text: String, baseUrl: String = ""): List<Track> {
        val trimmed = text.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) throw IOException("播放列表内容为空")
        // JSON 列表
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            try {
                val root: Any = JSONTokener(trimmed).nextValue()
                val arr: JSONArray = when (root) {
                    is JSONArray -> root
                    is JSONObject -> root.optJSONArray("tracks") ?: root.optJSONArray("songs") ?: JSONArray().put(root)
                    else -> JSONArray()
                }
                val out = ArrayList<Track>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val url = (o.optString("url").ifBlank { o.optString("src").ifBlank { o.optString("uri") } }).trim()
                    if (url.isBlank()) continue
                    out.add(
                        Track(
                            id = "url:" + Integer.toHexString((baseUrl + "#" + i + url).hashCode()),
                            title = o.optString("title").ifBlank { o.optString("name").ifBlank { "在线曲目 ${i + 1}" } },
                            artist = o.optString("artist").ifBlank { o.optString("singer") },
                            album = o.optString("album"),
                            durationMs = o.optLong("durationMs", o.optLong("duration", 0) * 1000),
                            uri = absolutize(baseUrl, url),
                            cover = o.optString("cover").ifBlank { o.optString("pic") },
                            isOnline = true,
                            sourceId = "playlist",
                            sourceName = "播放列表"
                        )
                    )
                }
                if (out.isNotEmpty()) return out
            } catch (_: Exception) {
                // 继续按文本格式尝试
            }
        }

        // PLS
        if (trimmed.contains("[playlist]", ignoreCase = true)) {
            val files = sortedMapOf<Int, String>()
            val titles = HashMap<Int, String>()
            val lengths = HashMap<Int, Long>()
            trimmed.lineSequence().forEach { line ->
                val eq = line.indexOf('=')
                if (eq <= 0) return@forEach
                val key = line.substring(0, eq).trim().lowercase()
                val value = line.substring(eq + 1).trim()
                val idx = key.dropWhile { it.isLetter() }.toIntOrNull() ?: return@forEach
                when {
                    key.startsWith("file") -> files[idx] = value
                    key.startsWith("title") -> titles[idx] = value
                    key.startsWith("length") -> lengths[idx] = value.toLongOrNull() ?: 0L
                }
            }
            val out = ArrayList<Track>()
            files.forEach { (idx, u) ->
                val t = titles[idx].orEmpty()
                val split = splitArtistTitle(t)
                out.add(
                    Track(
                        id = "url:" + Integer.toHexString((baseUrl + "#pls" + idx + u).hashCode()),
                        title = split.second.ifBlank { "在线曲目 ${idx + 1}" },
                        artist = split.first,
                        durationMs = (lengths[idx] ?: 0L) * 1000,
                        uri = absolutize(baseUrl, u),
                        isOnline = true,
                        sourceId = "playlist",
                        sourceName = "播放列表"
                    )
                )
            }
            if (out.isNotEmpty()) return out
        }

        // M3U / M3U8 / 纯 URL 列表
        val out = ArrayList<Track>()
        var pendingTitle = ""
        var pendingArtist = ""
        var pendingDurationMs = 0L
        trimmed.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val colon = line.indexOf(':')
                val payload = if (colon >= 0) line.substring(colon + 1) else ""
                val comma = payload.indexOf(',')
                val durPart = (if (comma >= 0) payload.substring(0, comma) else payload).trim()
                pendingDurationMs = (durPart.toDoubleOrNull() ?: 0.0).toLong() * 1000
                val titlePart = if (comma >= 0) payload.substring(comma + 1).trim() else ""
                val split = splitArtistTitle(titlePart)
                pendingArtist = split.first
                pendingTitle = split.second
                return@forEach
            }
            if (line.startsWith("#")) return@forEach
            val url = absolutize(baseUrl, line)
            val titleVal = pendingTitle.ifBlank { titleFromUrl(url) }
            out.add(
                Track(
                    id = "url:" + Integer.toHexString((baseUrl + "#m3u" + out.size + url).hashCode()),
                    title = titleVal,
                    artist = pendingArtist,
                    durationMs = pendingDurationMs,
                    uri = url,
                    isOnline = true,
                    sourceId = "playlist",
                    sourceName = "播放列表"
                )
            )
            pendingTitle = ""; pendingArtist = ""; pendingDurationMs = 0L
        }
        if (out.isEmpty()) throw IOException("没有从播放列表中解析出任何曲目")
        return out
    }

    /** 把一个音源模板里的占位符替换为真实值。 */
    fun substitute(template: String, keyword: String?, id: String?, page: String?): String {
        var s = template
        if (keyword != null) {
            val encoded = URLEncoder.encode(keyword, "UTF-8")
            s = s.replace("{keyword}", encoded)
            s = s.replace("{keywordRaw}", keyword)
        }
        if (id != null) {
            val encoded = URLEncoder.encode(id, "UTF-8")
            s = s.replace("{id}", encoded)
            s = s.replace("{idRaw}", id)
        }
        if (page != null) s = s.replace("{page}", page)
        return s
    }

    // ------------------------------------------------------------------

    private fun buildTrack(item: Any?, source: OnlineSource, req: TemplateRequest): Track? {
        val obj = item as? JSONObject ?: return null
        fun raw(key: String): String? = req.fields[key]?.takeIf { it.isNotBlank() }?.let { JsonPath.resolveString(obj, it) }
        fun transformed(key: String): String = applyTransforms(key, raw(key).orEmpty(), req)

        val title = transformed("title").trim()
        if (title.isEmpty()) return null
        val artist = transformed("artist").trim()
        val album = transformed("album").trim()
        var songId = raw("id")?.trim().orEmpty()
        val rawUrl = raw("url").orEmpty().trim()
        if (songId.isEmpty()) {
            songId = Integer.toHexString((title + "|" + artist + "|" + rawUrl).hashCode()).ifBlank { "0" }
        }
        var cover = transformed("cover").trim()
        if (cover.startsWith("//")) cover = "https:$cover"
        var url = rawUrl
        if (url.contains("{")) url = substitute(url, null, songId, "1")
        if (url.startsWith("//")) url = "https:$url"
        var durationMs = 0L
        req.fields["durationMs"]?.takeIf { it.isNotBlank() }?.let { JsonPath.resolveLong(obj, it) }?.let { if (it > 0) durationMs = it }
        if (durationMs <= 0) {
            req.fields["durationSec"]?.takeIf { it.isNotBlank() }?.let { JsonPath.resolveLong(obj, it) }?.let { if (it > 0) durationMs = it * 1000 }
        }
        val lyric = raw("lyric").orEmpty()
        val lyricUrl = raw("lyricUrl").orEmpty().trim()
        return Track(
            id = "online:${source.id}:$songId",
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            uri = url,
            cover = cover,
            isOnline = true,
            sourceId = source.id,
            sourceName = source.name,
            lyricUrl = lyricUrl,
            lyric = lyric
        )
    }

    private fun applyTransforms(key: String, value: String, req: TemplateRequest): String {
        val rule = req.transforms[key] ?: return value
        var v = value
        rule.split(";;").forEach { pair ->
            val idx = pair.indexOf("=>")
            if (idx > 0) {
                val from = pair.substring(0, idx)
                val to = pair.substring(idx + 2)
                if (from.isNotEmpty()) v = v.replace(from, to)
            }
        }
        return v
    }

    private fun songIdOf(source: OnlineSource, track: Track): String {
        val prefix = "online:${source.id}:"
        return if (track.id.startsWith(prefix)) track.id.removePrefix(prefix) else track.id.substringAfterLast(':')
    }

    private fun splitArtistTitle(text: String): Pair<String, String> {
        val t = text.trim()
        if (t.isEmpty()) return "" to ""
        val dash = t.indexOf(" - ")
        return if (dash > 0) t.substring(0, dash).trim() to t.substring(dash + 3).trim() else "" to t
    }

    private fun titleFromUrl(url: String): String {
        val tail = url.substringBefore('?').substringAfterLast('/')
        val decoded = try { java.net.URLDecoder.decode(tail, "UTF-8") } catch (_: Exception) { tail }
        return decoded.substringBeforeLast('.').ifBlank { "在线曲目" }
    }

    private fun absolutize(baseUrl: String, raw: String): String {
        if (raw.startsWith("http://") || raw.startsWith("https://")) return raw
        if (baseUrl.isBlank()) return raw
        return try {
            URI(baseUrl).resolve(raw).toString()
        } catch (_: Exception) {
            raw
        }
    }

    /** 执行一次 HTTP 请求并返回文本。 */
    fun execute(url: String, method: String, headers: Map<String, String>, body: String): String {
        val finalUrl = if (url.startsWith("//")) "https:$url" else url
        if (!finalUrl.startsWith("http://") && !finalUrl.startsWith("https://")) {
            throw IOException("不支持的地址：$finalUrl")
        }
        var currentUrl = finalUrl
        var redirects = 0
        while (true) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method.uppercase().let { if (it == "GET" || it == "POST") it else "GET" }
                connectTimeout = 12000
                readTimeout = 20000
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Encoding", "gzip, identity")
                headers.forEach { (k, v) ->
                    if (!k.equals("Host", true) && !k.equals("Content-Length", true) && !k.equals("Accept-Encoding", true)) {
                        setRequestProperty(k, v)
                    }
                }
            }
            try {
                if (conn.requestMethod == "POST") {
                    conn.doOutput = true
                    if (headers.keys.none { it.equals("Content-Type", true) }) {
                        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    // 某些实现不会自动跟随跨协议跳转，这里手动兜底
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location != null && redirects < 5) {
                        currentUrl = absolutize(currentUrl, location)
                        redirects++
                        continue
                    }
                }
                if (code !in 200..299) {
                    val err = try { conn.errorStream?.bufferedReader()?.use { it.readText().take(200) } } catch (_: Exception) { null }
                    throw IOException("服务器返回 HTTP $code" + if (!err.isNullOrBlank()) "：$err" else "")
                }
                val encoding = conn.contentEncoding?.lowercase().orEmpty()
                val input = if (encoding.contains("gzip")) GZIPInputStream(conn.inputStream) else conn.inputStream
                val charset = charsetOf(conn.contentType)
                return input.bufferedReader(charset).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun charsetOf(contentType: String?): java.nio.charset.Charset {
        if (contentType != null) {
            val m = Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE).find(contentType)
            if (m != null) {
                try { return java.nio.charset.Charset.forName(m.groupValues[1]) } catch (_: Exception) {}
            }
        }
        return Charsets.UTF_8
    }
}
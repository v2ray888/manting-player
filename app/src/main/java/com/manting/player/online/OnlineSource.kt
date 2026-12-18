package com.manting.player.online

import com.manting.player.data.Track
import org.json.JSONArray
import org.json.JSONObject

/** 一个 HTTP 接口请求模板：URL 中可用 {keyword} {id} {page} 占位符。 */
data class TemplateRequest(
    val url: String = "",
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String = "",
    /** 列表中数组所在的 JSON 路径（仅搜索请求使用）。 */
    val list: String = "",
    /** 字段名 → JSON 路径。字段：id/title/artist/album/cover/durationMs/durationSec/url/lyric/lyricUrl */
    val fields: Map<String, String> = emptyMap(),
    /** 字段名 → "旧值=>新值"（可用 ;; 分隔多条），对抽取出的字符串做替换。 */
    val transforms: Map<String, String> = emptyMap()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("url", url)
        if (method != "GET") put("method", method)
        if (headers.isNotEmpty()) put("headers", JSONObject(headers as Map<*, *>))
        if (body.isNotBlank()) put("body", body)
        if (list.isNotBlank()) put("list", list)
        if (fields.isNotEmpty()) put("fields", JSONObject(fields as Map<*, *>))
        if (transforms.isNotEmpty()) put("transforms", JSONObject(transforms as Map<*, *>))
    }

    companion object {
        fun parse(o: JSONObject?): TemplateRequest? {
            if (o == null) return null
            val url = o.optString("url")
            if (url.isBlank()) return null
            return TemplateRequest(
                url = url,
                method = o.optString("method", "GET").uppercase().ifBlank { "GET" },
                headers = o.optJSONObject("headers").toStringMap(),
                body = o.optString("body", ""),
                list = o.optString("list", ""),
                fields = o.optJSONObject("fields").toStringMap(),
                transforms = o.optJSONObject("transforms").toStringMap()
            )
        }
    }
}

/** 歌词接口模板：[path] 为空表示整段返回即歌词文本，否则从 JSON 中按路径取字符串。 */
data class LyricRequest(
    val url: String = "",
    val headers: Map<String, String> = emptyMap(),
    val path: String = "",
    val format: String = "lrc"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("url", url)
        if (headers.isNotEmpty()) put("headers", JSONObject(headers as Map<*, *>))
        if (path.isNotBlank()) put("path", path)
        if (format != "lrc") put("format", format)
    }

    companion object {
        fun parse(o: JSONObject?): LyricRequest? {
            if (o == null) return null
            val url = o.optString("url")
            if (url.isBlank()) return null
            return LyricRequest(
                url = url,
                headers = o.optJSONObject("headers").toStringMap(),
                path = o.optString("path", ""),
                format = o.optString("format", "lrc")
            )
        }
    }
}

/**
 * 在线音源。
 * - type = "template"：声明式 API 模板（搜索 / 解析播放地址 / 歌词），JSON 导入；
 * - type = "playlist"：导入的 M3U / PLS / JSON 列表或单条直链，曲目内联保存；
 * - type = "js"：洛雪音乐（LX Music）自定义源 .js 脚本，在应用内 JS 沙箱中运行。
 */
data class OnlineSource(
    val id: String,
    val name: String,
    val description: String = "",
    val author: String = "",
    val version: Int = 1,
    val type: String = TYPE_TEMPLATE,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
    val search: TemplateRequest? = null,
    val detail: TemplateRequest? = null,
    val lyric: LyricRequest? = null,
    val tracks: List<Track> = emptyList(),
    val playlistUrl: String = "",
    /** JS 音源：脚本源码原文。 */
    val script: String = "",
    /** JS 音源：脚本来源链接（从链接导入时记录）。 */
    val scriptUrl: String = "",
    /** JS 音源：请求脚本时使用的音质 128k / 320k / flac。 */
    val quality: String = "320k",
    /** JS 音源：脚本声明且慢听已适配的平台（kw/kg/tx/wy/mg）。 */
    val jsPlatforms: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        if (description.isNotBlank()) put("description", description)
        if (author.isNotBlank()) put("author", author)
        put("version", version)
        put("type", type)
        put("enabled", enabled)
        if (builtIn) put("builtIn", true)
        search?.let { put("search", it.toJson()) }
        detail?.let { put("detail", it.toJson()) }
        lyric?.let { put("lyric", it.toJson()) }
        if (tracks.isNotEmpty()) {
            put("tracks", JSONArray().apply { tracks.forEach { put(it.toJson()) } })
        }
        if (playlistUrl.isNotBlank()) put("playlistUrl", playlistUrl)
        if (type == TYPE_JS) {
            put("script", script)
            if (scriptUrl.isNotBlank()) put("scriptUrl", scriptUrl)
            put("quality", quality)
            put("jsPlatforms", JSONArray().apply { jsPlatforms.forEach { put(it) } })
        }
    }

    /** 校验配置是否可用，返回错误提示；null 表示通过。 */
    fun validate(): String? {
        if (name.isBlank()) return "缺少 name（音源名称）"
        if (type == TYPE_TEMPLATE) {
            val s = search ?: return "template 音源必须提供 search 节点"
            if (s.url.isBlank()) return "search.url 不能为空"
            if (s.list.isBlank()) return "search.list 不能为空（结果数组的 JSON 路径，如 data 或 results）"
            if (s.fields["title"].isNullOrBlank()) return "search.fields.title 不能为空"
            if (s.fields["url"].isNullOrBlank() && detail?.url.isNullOrBlank()) {
                return "search.fields.url 与 detail.url 至少填写一个"
            }
        } else if (type == TYPE_PLAYLIST) {
            if (tracks.isEmpty()) return "playlist 音源没有可用曲目"
        } else if (type == TYPE_JS) {
            if (script.isBlank()) return "JS 音源缺少脚本内容"
            if (jsPlatforms.isEmpty()) return "JS 音源没有声明慢听支持的平台"
        } else {
            return "不支持的 type：$type（支持 template / playlist / js）"
        }
        return null
    }

    companion object {
        /** 固定音源：星海音源（洛雪 JS 脚本），随应用自动安装并保持启用。 */
        val PINNED_JS_URL: String = com.manting.player.BuildConfig.PINNED_JS_URL
        val PINNED_JS_NAME: String = com.manting.player.BuildConfig.PINNED_JS_NAME
    /** 固定音源默认请求无损（脚本会按平台自动降档，拿不到无损才回退）。 */
    const val PINNED_DEFAULT_QUALITY = "flac"

        const val TYPE_TEMPLATE = "template"
        const val TYPE_PLAYLIST = "playlist"
        const val TYPE_JS = "js"
        val JS_QUALITIES: List<String> = listOf("128k", "320k", "flac")

        fun parse(o: JSONObject, fallbackId: String? = null): OnlineSource {
            val rawType = o.optString("type", TYPE_TEMPLATE).lowercase()
            val type = when (rawType) {
                "playlist", "m3u", "url", "list" -> TYPE_PLAYLIST
                "js", "lx", "lxmusic", "script" -> TYPE_JS
                else -> TYPE_TEMPLATE
            }
            val tracks = mutableListOf<Track>()
            o.optJSONArray("tracks")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val t = arr.optJSONObject(i) ?: continue
                    tracks.add(Track.fromJson(t))
                }
            }
            val jsPlatforms = o.optJSONArray("jsPlatforms")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { p -> p.isNotBlank() } }
            }.orEmpty()
            return OnlineSource(
                id = o.optString("id").ifBlank { fallbackId ?: newId() },
                name = o.optString("name").ifBlank { "未命名音源" },
                description = o.optString("description", ""),
                author = o.optString("author", ""),
                version = o.optInt("version", 1),
                type = type,
                enabled = o.optBoolean("enabled", true),
                builtIn = o.optBoolean("builtIn", false),
                search = TemplateRequest.parse(o.optJSONObject("search")),
                detail = TemplateRequest.parse(o.optJSONObject("detail")),
                lyric = LyricRequest.parse(o.optJSONObject("lyric")),
                tracks = tracks,
                playlistUrl = o.optString("playlistUrl", ""),
                script = o.optString("script", ""),
                scriptUrl = o.optString("scriptUrl", ""),
                quality = o.optString("quality", "320k").takeIf { it in JS_QUALITIES } ?: "320k",
                jsPlatforms = jsPlatforms
            )
        }

        fun newId(): String = "src_" + System.currentTimeMillis().toString(36) + "_" +
            (1000..9999).random().toString(36)

        /**
         * 解析用户导入的文本：支持单个 JSON 对象、JSON 数组、或 {"sources":[...]} 合集。
         * 解析失败会抛出 [IllegalArgumentException]，附带可读原因。
         */
        fun parseMany(text: String): List<OnlineSource> {
            val trimmed = text.removePrefix("\uFEFF").trim()
            if (trimmed.isEmpty()) throw IllegalArgumentException("内容为空")
            val result = mutableListOf<OnlineSource>()
            try {
                when {
                    trimmed.startsWith("[") -> {
                        val arr = JSONArray(trimmed)
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            result.add(parse(o))
                        }
                    }
                    trimmed.startsWith("{") -> {
                        val o = JSONObject(trimmed)
                        val inner = o.optJSONArray("sources")
                        if (inner != null) {
                            for (i in 0 until inner.length()) {
                                val so = inner.optJSONObject(i) ?: continue
                                result.add(parse(so))
                            }
                        } else if (o.has("search") || o.has("tracks") || o.has("type")) {
                            result.add(parse(o))
                        } else if (o.has("name")) {
                            result.add(parse(o))
                        } else {
                            throw IllegalArgumentException("无法识别的音源格式：缺少 search / tracks / type 字段")
                        }
                    }
                    else -> throw IllegalArgumentException("不是有效的 JSON 文本")
                }
            } catch (e: org.json.JSONException) {
                throw IllegalArgumentException("JSON 解析失败：${e.message}")
            }
            if (result.isEmpty()) throw IllegalArgumentException("没有解析到任何音源")
            return result
        }

        fun fromListJson(json: String?): List<OnlineSource> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(json)
                (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { parse(it) } }
            } catch (_: Exception) { emptyList() }
        }

        fun listToJson(list: List<OnlineSource>): String =
            JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()

        // ------------------------------------------------------------------
        // 内置示例音源：均为公开、免登录、可合法试听/播放的官方开放接口
        // ------------------------------------------------------------------

        val BUILTIN_ITUNES = OnlineSource(
            id = "builtin_itunes",
            name = "iTunes 试听",
            description = "苹果 iTunes Search 公开接口，30 秒官方试听片段，仅用于验证在线搜索与播放",
            author = "Apple iTunes Search API",
            builtIn = true,
            search = TemplateRequest(
                // 注意：country=CN 的 iTunes 商店经常不返回 previewUrl，导致搜到歌却无法播放；US 商店对中文歌也有试听
                url = "https://itunes.apple.com/search?term={keyword}&media=music&limit=25&country=US",
                list = "results",
                fields = mapOf(
                    "id" to "trackId",
                    "title" to "trackName",
                    "artist" to "artistName",
                    "album" to "collectionName",
                    "cover" to "artworkUrl100",
                    "durationMs" to "trackTimeMillis",
                    "url" to "previewUrl"
                ),
                transforms = mapOf("cover" to "100x100bb=>600x600bb")
            )
        )

        val BUILTIN_AUDIUS = OnlineSource(
            id = "builtin_audius",
            name = "Audius 开放曲库",
            description = "Audius 去中心化音乐平台的公开 API，可在线播放独立音乐人的完整曲目",
            author = "Audius API",
            builtIn = true,
            search = TemplateRequest(
                url = "https://api.audius.co/v1/tracks/search?query={keyword}&app_name=ManTing&limit=25",
                list = "data",
                fields = mapOf(
                    "id" to "id",
                    "title" to "title",
                    "artist" to "user.name",
                    "album" to "genre",
                    "cover" to "artwork.480x480",
                    "durationSec" to "duration"
                )
            ),
            detail = TemplateRequest(
                url = "https://api.audius.co/v1/tracks/{id}/stream?app_name=ManTing",
                fields = emptyMap()
            )
        )

        val BUILTIN_CCMIXTER = OnlineSource(
            id = "builtin_ccmixter",
            name = "ccMixter 自由音乐",
            description = "CC 知识共享授权的自由音乐社区，可在线播放完整曲目，多为器乐、电子、摇滚和混音作品",
            author = "ccMixter",
            builtIn = true,
            search = TemplateRequest(
                url = "https://ccmixter.org/api/query?f=json&limit=25&search={keyword}",
                // ccMixter 的音频文件有防盗链，必须带 Referer
                headers = mapOf(
                    "Referer" to "https://ccmixter.org/",
                    "Accept" to "application/json"
                ),
                list = "$",
                fields = mapOf(
                    "id" to "upload_id",
                    "title" to "upload_name",
                    "artist" to "user_name",
                    "album" to "license_name",
                    "url" to "files.0.download_url"
                )
            )
        )

        val BUILTIN_RADIO = OnlineSource(
            id = "builtin_radio",
            name = "网络电台",
            description = "Radio Browser 公共电台目录，按电台名或类型搜索，播放的是 MP3 直播流（不是点播单曲）",
            author = "Radio Browser",
            builtIn = true,
            search = TemplateRequest(
                url = "https://de1.api.radio-browser.info/json/stations/search?name={keyword}&limit=25&hidebroken=true&order=clickcount&reverse=true&codec=MP3&is_https=true",
                list = "$",
                fields = mapOf(
                    "id" to "stationuuid",
                    "title" to "name",
                    "artist" to "country",
                    "cover" to "favicon",
                    "url" to "url_resolved"
                )
            )
        )

        val builtIns: List<OnlineSource> = listOf(BUILTIN_AUDIUS, BUILTIN_ITUNES, BUILTIN_CCMIXTER, BUILTIN_RADIO)

        /** 音源格式说明（在 App 内「格式说明」中展示，也写入 assets/source-format.json）。 */
        val FORMAT_SAMPLE: String = """
{
  "name": "我的自定义音源",
  "description": "说明文字（可选）",
  "author": "作者（可选）",
  "version": 1,
  "type": "template",
  "search": {
    "url": "https://api.example.com/search?q={keyword}&page={page}",
    "method": "GET",
    "headers": { "Authorization": "Bearer 你的令牌" },
    "list": "data.list",
    "fields": {
      "id": "id",
      "title": "name",
      "artist": "artist",
      "album": "album",
      "cover": "cover",
      "durationSec": "duration",
      "url": "play_url"
    },
    "transforms": { "cover": "http://=>https://" }
  },
  "detail": {
    "url": "https://api.example.com/song/{id}",
    "fields": { "url": "data.url" }
  },
  "lyric": {
    "url": "https://api.example.com/lyric/{id}",
    "path": "data.lyric"
  }
}
""".trimIndent()
    }
}

private fun JSONObject?.toStringMap(): Map<String, String> {
    if (this == null) return emptyMap()
    val map = LinkedHashMap<String, String>()
    val keys = keys()
    while (keys.hasNext()) {
        val k = keys.next()
        val v = opt(k)
        if (v != null && v != JSONObject.NULL) map[k] = v.toString()
    }
    return map
}
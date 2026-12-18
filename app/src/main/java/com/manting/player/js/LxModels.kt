package com.manting.player.js

import org.json.JSONObject

/**
 * 洛雪音乐（LX Music）自定义源脚本头部的元信息注释：
 * ```
 * 头部注释示例：
 *  * @name 长青SVIP音源
 *  * @description ...
 *  * @version 1.3.0
 *  * @author SVIP
 *  * @homepage ...
 *  * @update_url ...
 *  *\/
 * ```
 */
data class LxScriptMeta(
    val name: String = "",
    val description: String = "",
    val version: String = "",
    val author: String = "",
    val homepage: String = "",
    val updateUrl: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("description", description)
        put("version", version)
        put("author", author)
        put("homepage", homepage)
        put("updateUrl", updateUrl)
    }

    companion object {
        private val TAG_REGEX = Regex("""@([A-Za-z_][A-Za-z0-9_]*)[ \t]+([^\r\n*]+)""")

        /** 从脚本源码中解析头部注释；解析不到时 name 为空字符串。 */
        fun parse(script: String): LxScriptMeta {
            val head = script.take(4096)
            val start = head.indexOf("/*")
            val end = head.indexOf("*/", start + 2)
            val block = when {
                start >= 0 && end > start -> head.substring(start + 2, end)
                start >= 0 -> head.substring(start + 2)
                else -> {
                    // 也兼容 // 注释行
                    head.lineSequence().filter { it.trimStart().startsWith("//") }.joinToString("\n")
                }
            }
            val map = HashMap<String, String>()
            TAG_REGEX.findAll(block).forEach { m ->
                val key = m.groupValues[1].lowercase()
                if (!map.containsKey(key)) map[key] = m.groupValues[2].trim()
            }
            return LxScriptMeta(
                name = map["name"].orEmpty().take(40),
                description = map["description"].orEmpty().take(200),
                version = map["version"].orEmpty().take(20),
                author = map["author"].orEmpty().take(40),
                homepage = map["homepage"].orEmpty().take(120),
                updateUrl = map["update_url"].orEmpty().take(200)
            )
        }
    }
}

/** 脚本在 `inited` 事件中声明的单个平台。 */
data class LxSourceDecl(
    val name: String = "",
    val type: String = "music",
    val actions: List<String> = emptyList(),
    val qualitys: List<String> = emptyList()
)

/** 解析后的 `inited` 事件负载。 */
data class LxInitedInfo(
    val openDevTools: Boolean = false,
    val sources: Map<String, LxSourceDecl> = emptyMap()
) {
    companion object {
        fun parse(o: JSONObject): LxInitedInfo {
            val map = LinkedHashMap<String, LxSourceDecl>()
            o.optJSONObject("sources")?.let { sources ->
                val keys = sources.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = sources.optJSONObject(k) ?: continue
                    map[k] = LxSourceDecl(
                        name = v.optString("name", k),
                        type = v.optString("type", "music"),
                        actions = v.optJSONArray("actions")?.let { arr ->
                            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                        }.orEmpty(),
                        qualitys = v.optJSONArray("qualitys")?.let { arr ->
                            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                        }.orEmpty()
                    )
                }
            }
            return LxInitedInfo(openDevTools = o.optBoolean("openDevTools", false), sources = map)
        }
    }
}

/** 慢听整理的一份可由脚本解析出播放地址的在线歌曲（LX 音源的乐库适配结果）。 */
data class LxSong(
    val platform: String,
    val songmid: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val durationSec: Long = 0L,
    val cover: String = "",
    val hash128: String = "",
    val hash320: String = "",
    val hashFlac: String = ""
) {
    /** 写入 Track.extras 的 JSON，解析播放地址时再还原成 musicInfo。 */
    fun toExtrasJson(): String = JSONObject().apply {
        put("platform", platform)
        put("songmid", songmid)
        put("name", title)
        put("artist", artist)
        put("album", album)
        put("durationSec", durationSec)
        if (cover.isNotBlank()) put("cover", cover)
        if (hash128.isNotBlank()) put("hash128", hash128)
        if (hash320.isNotBlank()) put("hash320", hash320)
        if (hashFlac.isNotBlank()) put("hashFlac", hashFlac)
    }.toString()
}
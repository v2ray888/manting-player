package com.manting.player.online

import com.manting.player.js.LxSong
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URLEncoder

/**
 * 洛雪音乐（LX Music）自定义源 JS 脚本本身只负责「平台歌曲 id → 播放地址」，
 * 搜索需要宿主端完成。这里为脚本常见的五个平台（酷我 kw / 酷狗 kg / QQ 音乐 tx /
 * 网易云 wy / 咪咕 mg）提供公开接口适配，并把结果整理成脚本可用的 musicInfo。
 *
 * 所有解析函数都是纯函数，便于用固定样本在单元测试里回归。
 */
object LxSearch {

    val PLATFORMS: List<String> = listOf("kw", "kg", "tx", "wy", "mg")

    private val LABELS = mapOf(
        "kw" to "酷我",
        "kg" to "酷狗",
        "tx" to "QQ音乐",
        "wy" to "网易云",
        "mg" to "咪咕"
    )

    fun platformLabel(platform: String): String = LABELS[platform] ?: platform

    /** 实际发起搜索；网络异常会抛出，由调用方决定是否继续其他平台。 */
    fun search(platform: String, keyword: String, page: Int = 1): List<LxSong> {
        val kw = URLEncoder.encode(keyword, "UTF-8")
        val p = page.coerceAtLeast(1)
        return when (platform) {
            "kw" -> parseKw(
                http(
                    "http://search.kuwo.cn/r.s?all=$kw&ft=music&itemset=web_2013&client=kt&pn=${(p - 1) * 20}&rn=20&rformat=json&encoding=utf8",
                    mapOf("Referer" to "http://www.kuwo.cn/")
                )
            )
            "kg" -> parseKg(
                http(
                    "http://mobilecdn.kugou.com/api/v3/search/song?keyword=$kw&page=$p&pagesize=20&showtype=1",
                    emptyMap()
                )
            )
            "wy" -> parseWy(
                http(
                    // /api/search/get 与 /api/cloudsearch/pc 会触发 -462 人机校验，v1 端点仍可直接返回
                    "https://music.163.com/api/v1/search/get?s=$kw&type=1&limit=20&offset=${(p - 1) * 20}",
                    mapOf("Referer" to "https://music.163.com/", "User-Agent" to MOBILE_UA)
                )
            )
            "tx" -> parseTx(
                http(
                    "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?w=$kw&format=json&p=$p&n=20&cr=1&new_json=1",
                    mapOf("Referer" to "https://y.qq.com/")
                )
            )
            "mg" -> parseMg(
                http(
                    "https://app.c.nf.migu.cn/MIGUM2.0/v1.0/content/search_all.do?pageNo=$p&pageSize=20&searchSwitch=%7B%22song%22%3A1%7D&sort=1&text=$kw&isCorrect=1&isCopyright=1",
                    mapOf("Referer" to "https://music.migu.cn/")
                )
            )
            else -> emptyList()
        }
    }

    private fun http(url: String, headers: Map<String, String>): String =
        SourceEngine().execute(url, "GET", headers, "")

    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    // ------------------------------------------------------------------
    // 酷我
    // ------------------------------------------------------------------

    fun parseKw(body: String): List<LxSong> {
        val text = clean(body).trim()
        val root = try {
            JSONTokener(text).nextValue() as? JSONObject
        } catch (_: Exception) {
            null
        } ?: return emptyList()
        val arr = root.optJSONArray("abslist") ?: return emptyList()
        val out = ArrayList<LxSong>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val songmid = o.optString("DC_TARGETID").ifBlank {
                o.optString("MUSICRID").removePrefix("MUSIC_")
            }
            val title = clean(o.optString("SONGNAME"))
            if (songmid.isBlank() || title.isBlank()) continue
            out.add(
                LxSong(
                    platform = "kw",
                    songmid = songmid,
                    title = title,
                    artist = clean(o.optString("ARTIST")),
                    album = clean(o.optString("ALBUM")),
                    durationSec = o.optString("DURATION").toLongOrNull() ?: 0L
                )
            )
        }
        return out
    }

    // ------------------------------------------------------------------
    // 酷狗
    // ------------------------------------------------------------------

    fun parseKg(body: String): List<LxSong> {
        val root = try { JSONObject(body) } catch (_: Exception) { return emptyList() }
        val arr = root.optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
        val out = ArrayList<LxSong>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = clean(o.optString("songname"))
            val hash128 = o.optString("hash")
            val hash320 = o.optString("320hash")
            val hashFlac = o.optString("sqhash")
            if (title.isBlank() || (hash128.isBlank() && hash320.isBlank() && hashFlac.isBlank())) continue
            out.add(
                LxSong(
                    platform = "kg",
                    songmid = hash128.ifBlank { hash320.ifBlank { hashFlac } },
                    title = title,
                    artist = clean(o.optString("singername")),
                    album = clean(o.optString("album_name")),
                    durationSec = o.optLong("duration", 0L),
                    hash128 = hash128,
                    hash320 = hash320,
                    hashFlac = hashFlac
                )
            )
        }
        return out
    }

    // ------------------------------------------------------------------
    // 网易云
    // ------------------------------------------------------------------

    fun parseWy(body: String): List<LxSong> {
        val root = try { JSONObject(body) } catch (_: Exception) { return emptyList() }
        val arr = root.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        val out = ArrayList<LxSong>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val songmid = o.opt("id")?.toString().orEmpty()
            val title = clean(o.optString("name"))
            if (songmid.isBlank() || songmid == "null" || title.isBlank()) continue
            val artists = joinNames(o.optJSONArray("artists"))
            val album = o.optJSONObject("album")
            out.add(
                LxSong(
                    platform = "wy",
                    songmid = songmid,
                    title = title,
                    artist = artists,
                    album = clean(album?.optString("name").orEmpty()),
                    durationSec = (o.optLong("duration", 0L) / 1000L).coerceAtLeast(0L),
                    cover = album?.optString("picUrl").orEmpty().takeIf { it.startsWith("http") }.orEmpty()
                )
            )
        }
        return out
    }

    // ------------------------------------------------------------------
    // QQ 音乐
    // ------------------------------------------------------------------

    fun parseTx(body: String): List<LxSong> {
        val root = try { JSONObject(body) } catch (_: Exception) { return emptyList() }
        val song = root.optJSONObject("data")?.optJSONObject("song") ?: return emptyList()
        val arr = song.optJSONArray("list") ?: return emptyList()
        val out = ArrayList<LxSong>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val songmid = o.optString("songmid").ifBlank { o.optString("mid") }
            val title = clean(o.optString("songname").ifBlank { o.optString("name") })
            if (songmid.isBlank() || title.isBlank()) continue
            val albummid = o.optString("albummid").ifBlank {
                o.optJSONObject("album")?.optString("mid").orEmpty()
            }
            out.add(
                LxSong(
                    platform = "tx",
                    songmid = songmid,
                    title = title,
                    artist = joinNames(o.optJSONArray("singer")),
                    album = clean(o.optString("albumname").ifBlank { o.optJSONObject("album")?.optString("name").orEmpty() }),
                    durationSec = o.optLong("interval", 0L).coerceAtLeast(0L),
                    cover = if (albummid.isNotBlank()) "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albummid.jpg" else ""
                )
            )
        }
        return out
    }

    // ------------------------------------------------------------------
    // 咪咕
    // ------------------------------------------------------------------

    fun parseMg(body: String): List<LxSong> {
        val root = try { JSONObject(body) } catch (_: Exception) { return emptyList() }
        val data = root.optJSONObject("songResultData") ?: return emptyList()
        val arr = data.optJSONArray("result") ?: return emptyList()
        val out = ArrayList<LxSong>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val songmid = o.optString("copyrightId").ifBlank { o.optString("contentId").ifBlank { o.optString("id") } }
            val title = clean(o.optString("name").ifBlank { o.optString("songName") })
            if (songmid.isBlank() || title.isBlank()) continue
            val album = o.optJSONArray("albums")?.optJSONObject(0)?.optString("name").orEmpty()
            val cover = o.optJSONArray("imgItems")?.optJSONObject(0)?.optString("img").orEmpty()
            out.add(
                LxSong(
                    platform = "mg",
                    songmid = songmid,
                    title = title,
                    artist = joinNames(o.optJSONArray("singers")),
                    album = clean(album),
                    cover = cover.takeIf { it.startsWith("http") }.orEmpty()
                )
            )
        }
        return out
    }

    // ------------------------------------------------------------------
    // musicInfo 组装（供脚本的 musicUrl 动作使用）
    // ------------------------------------------------------------------

    /**
     * 把 Track.extras 还原成脚本期望的 `musicInfo`：
     * - kg：按音质选择 128k `hash` / 320k `hash` / flac `hash`，同时附带 types 列表；
     * - tx / wy / kw / mg：songmid 即脚本需要的 id，hash 兜底为 songmid。
     */
    fun buildMusicInfo(extrasJson: String, quality: String): JSONObject {
        val ex = try { JSONObject(extrasJson.ifBlank { "{}" }) } catch (_: Exception) { JSONObject() }
        val platform = ex.optString("platform")
        val songmid = ex.optString("songmid")
        val h128 = ex.optString("hash128")
        val h320 = ex.optString("hash320")
        val hFlac = ex.optString("hashFlac")
        val q = quality.lowercase().ifBlank { "128k" }
        val hash = when (q) {
            "flac", "lossless", "flac24bit" -> hFlac.ifBlank { h320.ifBlank { h128.ifBlank { songmid } } }
            "320k", "exhigh", "high" -> h320.ifBlank { h128.ifBlank { songmid } }
            else -> h128.ifBlank { h320.ifBlank { songmid } }
        }
        val types = JSONArray()
        fun addType(type: String, h: String) {
            if (h.isNotBlank()) {
                types.put(JSONObject().put("type", type).put("hash", h).put("songmid", songmid).put("size", 0))
            }
        }
        addType("128k", h128.ifBlank { songmid })
        addType("320k", h320)
        addType("flac", hFlac)
        return JSONObject().apply {
            put("platform", platform)
            put("songmid", songmid)
            put("hash", hash)
            put("name", ex.optString("name"))
            put("singer", ex.optString("artist"))
            put("albumName", ex.optString("album"))
            put("interval", ex.optLong("durationSec", 0L))
            put("types", types)
        }
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private fun joinNames(arr: JSONArray?): String {
        if (arr == null) return ""
        val names = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val n = o.optString("name").ifBlank { o.optString("singerName") }
            if (n.isNotBlank()) names.add(clean(n))
        }
        return names.joinToString("/")
    }

    private fun clean(s: String): String =
        s.replace("&nbsp;", " ").replace("&amp;", "&").replace(Regex("</?[a-zA-Z][^>]*>"), "").trim()
}
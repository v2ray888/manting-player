package com.manting.player.online

import com.manting.player.data.Track
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OnlineSourceTest {

    private val validTemplate = """
        {
          "id": "my_src",
          "name": "我的音源",
          "description": "测试用",
          "author": "tester",
          "version": 2,
          "type": "template",
          "search": {
            "url": "https://api.example.com/search?q={keyword}&page={page}",
            "method": "get",
            "headers": {"Authorization": "Bearer abc", "X-Count": 3},
            "list": "data.list",
            "fields": {"id": "id", "title": "name", "artist": "artist", "cover": "pic", "durationSec": "duration"},
            "transforms": {"cover": "http://=>https://;;_small=>_big"}
          },
          "detail": {
            "url": "https://api.example.com/song/{id}",
            "fields": {"url": "data.url"}
          },
          "lyric": {
            "url": "https://api.example.com/lyric/{id}",
            "path": "data.lyric"
          }
        }
    """.trimIndent()

    @Test
    fun parseManySingleObject() {
        val list = OnlineSource.parseMany(validTemplate)
        assertEquals(1, list.size)
        val s = list[0]
        assertEquals("my_src", s.id)
        assertEquals("我的音源", s.name)
        assertEquals("测试用", s.description)
        assertEquals("tester", s.author)
        assertEquals(2, s.version)
        assertEquals(OnlineSource.TYPE_TEMPLATE, s.type)
        assertTrue(s.enabled)
        assertFalse(s.builtIn)
        val req = s.search!!
        assertEquals("GET", req.method) // method 被规范为大写
        assertEquals("data.list", req.list)
        assertEquals(mapOf("Authorization" to "Bearer abc", "X-Count" to "3"), req.headers)
        assertEquals("id", req.fields["id"])
        assertEquals("http://=>https://;;_small=>_big", req.transforms["cover"])
        assertEquals("data.url", s.detail!!.fields["url"])
        assertEquals("data.lyric", s.lyric!!.path)
        assertNull("合法模板应通过校验", s.validate())
    }

    @Test
    fun parseManyArrayAndSourcesCollection() {
        val arr = "[${validTemplate}, ${validTemplate.replace("my_src", "second_src").replace("我的音源", "第二音源")}]"
        val two = OnlineSource.parseMany(arr)
        assertEquals(2, two.size)
        assertEquals(listOf("my_src", "second_src"), two.map { it.id })

        val wrapped = """{"sources": [$validTemplate]}"""
        val one = OnlineSource.parseMany(wrapped)
        assertEquals(1, one.size)
        assertEquals("my_src", one[0].id)
    }

    @Test
    fun parseManyStripsBomAndWhitespace() {
        val list = OnlineSource.parseMany("\uFEFF\n  $validTemplate  \n")
        assertEquals(1, list.size)
    }

    @Test
    fun parseManyRejectsInvalidInput() {
        val badInputs = listOf(
            "",
            "   ",
            "not json at all",
            "{\"foo\": \"bar\"}",
            "[]",
            "{ bad json"
        )
        for (bad in badInputs) {
            try {
                OnlineSource.parseMany(bad)
                fail("应拒绝非法输入：$bad")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!.isNotBlank())
            }
        }
    }

    @Test
    fun playlistTypeIsNormalizedFromAliases() {
        for (alias in listOf("playlist", "M3U", "url", "List")) {
            val o = JSONObject("""{"name":"n","type":"$alias","tracks":[{"id":"url:1","title":"t","uri":"https://x/a.mp3","isOnline":true}]}""")
            val s = OnlineSource.parse(o)
            assertEquals(OnlineSource.TYPE_PLAYLIST, s.type)
            assertEquals(1, s.tracks.size)
            assertNull(s.validate())
        }
        // 未知 type 按模板处理，但缺少 search 时校验报错
        val unknown = OnlineSource.parse(JSONObject("""{"name":"n","type":"whatever"}"""))
        assertEquals(OnlineSource.TYPE_TEMPLATE, unknown.type)
        assertNotNull(unknown.validate())
    }

    @Test
    fun validateReportsReadableErrors() {
        assertNotNull(OnlineSource(id = "x", name = " ", search = null).validate())
        // 模板缺少 search
        assertTrue(OnlineSource(id = "x", name = "n").validate()!!.contains("search"))
        // search.url 为空
        assertTrue(
            OnlineSource(id = "x", name = "n", search = TemplateRequest(url = "", list = "data", fields = mapOf("title" to "t", "url" to "u"))).validate()!!
                .contains("search.url")
        )
        // search.list 为空
        assertTrue(
            OnlineSource(id = "x", name = "n", search = TemplateRequest(url = "https://a", list = "", fields = mapOf("title" to "t", "url" to "u"))).validate()!!
                .contains("search.list")
        )
        // 缺少 title 字段
        assertTrue(
            OnlineSource(id = "x", name = "n", search = TemplateRequest(url = "https://a", list = "d", fields = mapOf("url" to "u"))).validate()!!
                .contains("title")
        )
        // url 与 detail.url 都缺失
        assertTrue(
            OnlineSource(id = "x", name = "n", search = TemplateRequest(url = "https://a", list = "d", fields = mapOf("title" to "t"))).validate()!!
                .contains("detail.url")
        )
        // 仅 detail 提供 url 是允许的（Audius 模式）
        assertNull(
            OnlineSource(
                id = "x", name = "n",
                search = TemplateRequest(url = "https://a", list = "d", fields = mapOf("title" to "t")),
                detail = TemplateRequest(url = "https://a/{id}")
            ).validate()
        )
        // 播放列表为空
        assertTrue(OnlineSource(id = "x", name = "n", type = OnlineSource.TYPE_PLAYLIST).validate()!!.contains("曲目"))
        // 不在支持范围内的 type（通过 copy 构造）
        assertTrue(OnlineSource(id = "x", name = "n", type = "weird").validate()!!.contains("type"))
    }

    @Test
    fun toJsonRoundTripPreservesAllFields() {
        val original = OnlineSource.parseMany(validTemplate).single()
        val restored = OnlineSource.parse(JSONObject(original.toJson().toString()))
        assertEquals(original.id, restored.id)
        assertEquals(original.name, restored.name)
        assertEquals(original.description, restored.description)
        assertEquals(original.author, restored.author)
        assertEquals(original.version, restored.version)
        assertEquals(original.type, restored.type)
        assertEquals(original.enabled, restored.enabled)
        assertEquals(original.search, restored.search)
        assertEquals(original.detail, restored.detail)
        assertEquals(original.lyric, restored.lyric)
        assertNull(restored.validate())
    }

    @Test
    fun playlistRoundTripPreservesTracks() {
        val track = Track(id = "url:abc", title = "歌", artist = "手", uri = "https://cdn/a.mp3", isOnline = true, sourceId = "s", sourceName = "源")
        val src = OnlineSource(id = "pl1", name = "列", type = OnlineSource.TYPE_PLAYLIST, tracks = listOf(track))
        val restored = OnlineSource.parse(JSONObject(src.toJson().toString()))
        assertEquals(1, restored.tracks.size)
        assertEquals(track.id, restored.tracks[0].id)
        assertEquals(track.title, restored.tracks[0].title)
        assertEquals(track.uri, restored.tracks[0].uri)
        assertTrue(restored.tracks[0].isOnline)
    }

    @Test
    fun listJsonRoundTrip() {
        val all = listOf(OnlineSource.BUILTIN_AUDIUS, OnlineSource.BUILTIN_ITUNES)
        val json = OnlineSource.listToJson(all)
        val back = OnlineSource.fromListJson(json)
        assertEquals(all.map { it.id }, back.map { it.id })
        assertEquals(all.map { it.name }, back.map { it.name })
        assertTrue(back.all { it.builtIn })
        assertTrue(OnlineSource.fromListJson("broken").isEmpty())
        assertTrue(OnlineSource.fromListJson(null).isEmpty())
    }

    @Test
    fun builtInSourcesAreValidAndUseExpectedEndpoints() {
        assertEquals(
            listOf("builtin_audius", "builtin_itunes", "builtin_ccmixter", "builtin_radio"),
            OnlineSource.builtIns.map { it.id }
        )
        for (b in OnlineSource.builtIns) {
            assertNull("内置音源 ${b.id} 校验失败：${b.validate()}", b.validate())
            assertTrue(b.builtIn)
            assertTrue(b.enabled)
        }
        val audius = OnlineSource.BUILTIN_AUDIUS
        assertTrue(audius.search!!.url.startsWith("https://api.audius.co/v1/tracks/search"))
        assertEquals("data", audius.search!!.list)
        assertEquals("user.name", audius.search!!.fields["artist"])
        assertEquals("artwork.480x480", audius.search!!.fields["cover"])
        assertEquals("duration", audius.search!!.fields["durationSec"])
        assertTrue(audius.detail!!.url.contains("/v1/tracks/{id}/stream"))

        val itunes = OnlineSource.BUILTIN_ITUNES
        assertTrue(itunes.search!!.url.startsWith("https://itunes.apple.com/search"))
        assertEquals("results", itunes.search!!.list)
        assertEquals("previewUrl", itunes.search!!.fields["url"])
        assertEquals("trackTimeMillis", itunes.search!!.fields["durationMs"])
        assertEquals("100x100bb=>600x600bb", itunes.search!!.transforms["cover"])
        assertTrue("iTunes 必须用 US 商店才有 previewUrl", itunes.search!!.url.contains("country=US"))

        val cc = OnlineSource.BUILTIN_CCMIXTER
        assertTrue(cc.search!!.url.startsWith("https://ccmixter.org/api/query"))
        assertEquals("files.0.download_url", cc.search!!.fields["url"])
        assertEquals("https://ccmixter.org/", cc.search!!.headers["Referer"])

        val radio = OnlineSource.BUILTIN_RADIO
        assertTrue(radio.search!!.url.startsWith("https://de1.api.radio-browser.info/json/stations/search"))
        assertEquals("url_resolved", radio.search!!.fields["url"])
        assertTrue(radio.search!!.url.contains("codec=MP3"))
    }

    @Test
    fun formatSampleIsAParsableValidSource() {
        val list = OnlineSource.parseMany(OnlineSource.FORMAT_SAMPLE)
        assertEquals(1, list.size)
        val s = list[0]
        assertEquals("我的自定义音源", s.name)
        assertEquals("data.list", s.search!!.list)
        assertEquals("Bearer 你的令牌", s.search!!.headers["Authorization"])
        assertEquals("http://=>https://", s.search!!.transforms["cover"])
        assertNull(s.validate())
    }

    @Test
    fun parseUsesFallbackIdWhenMissing() {
        val s = OnlineSource.parse(JSONObject(validTemplate.replace("\"id\": \"my_src\",", "")), fallbackId = "fallback_1")
        assertEquals("fallback_1", s.id)
        val generated = OnlineSource.parse(JSONObject(validTemplate.replace("\"id\": \"my_src\",", "")))
        assertTrue(generated.id.startsWith("src_"))
    }
}
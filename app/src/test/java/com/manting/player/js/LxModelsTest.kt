package com.manting.player.js

import com.manting.player.online.OnlineSource
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LxModelsTest {

    private val header = """
        /**
         * @name 长青SVIP音源
         * @description 音源更新，关注微信公众号: 元力菌
         * @version 1.3.0
         * @author SVIP
         * @mail 微信公众号: 元力菌
         * @homepage 微信公众号: 元力菌
         * @update_url https://13413.kstore.vip/lxmusic/changqing.json
         */
        const{EVENT_NAMES:_pVHY,request:_Upx,on:_ej,send:_MBDf}=globalThis.lx;
    """.trimIndent()

    @Test fun parseScriptHeaderMeta() {
        val meta = LxScriptMeta.parse(header)
        assertEquals("长青SVIP音源", meta.name)
        assertEquals("音源更新，关注微信公众号: 元力菌", meta.description)
        assertEquals("1.3.0", meta.version)
        assertEquals("SVIP", meta.author)
        assertEquals("https://13413.kstore.vip/lxmusic/changqing.json", meta.updateUrl)
    }

    @Test fun parseScriptHeaderMissingFields() {
        val meta = LxScriptMeta.parse("const x = 1;")
        assertEquals("", meta.name)
        assertEquals("", meta.author)
        assertNotNull(meta)
    }

    @Test fun parseInitedSources() {
        val payload = """
            {"openDevTools":false,"sources":{
              "kg":{"name":"kg音乐","type":"music","actions":["musicUrl","lyric"],"qualitys":["128k","320k","flac"]},
              "kw":{"name":"kw音乐","type":"music","actions":["musicUrl"],"qualitys":["128k"]}
            }}
        """.trimIndent()
        val info = LxInitedInfo.parse(JSONObject(payload))
        assertFalse(info.openDevTools)
        assertEquals(2, info.sources.size)
        val kg = info.sources.getValue("kg")
        assertEquals("kg音乐", kg.name)
        assertEquals(listOf("musicUrl", "lyric"), kg.actions)
        assertEquals(listOf("128k", "320k", "flac"), kg.qualitys)
        assertEquals(listOf("musicUrl"), info.sources.getValue("kw").actions)
    }

    @Test fun parseInitedToleratesEmptyPayload() {
        val info = LxInitedInfo.parse(JSONObject("{}"))
        assertTrue(info.sources.isEmpty())
    }

    @Test fun jsSourceValidatesAndRoundTrips() {
        val src = OnlineSource(
            id = "src_js",
            name = "长青SVIP音源",
            description = "desc",
            author = "SVIP",
            type = OnlineSource.TYPE_JS,
            script = header,
            scriptUrl = "https://raw.githubusercontent.com/pdone/lx-music-source/main/changqing/latest.js",
            quality = "flac",
            jsPlatforms = listOf("kg", "tx", "wy", "kw", "mg")
        )
        assertNull(src.validate())
        val json = src.toJson()
        val back = OnlineSource.parse(JSONObject(json.toString()))
        assertEquals(OnlineSource.TYPE_JS, back.type)
        assertEquals(src.script, back.script)
        assertEquals(src.scriptUrl, back.scriptUrl)
        assertEquals("flac", back.quality)
        assertEquals(listOf("kg", "tx", "wy", "kw", "mg"), back.jsPlatforms)
        // 非法音质回退到 320k
        val badQuality = JSONObject(json.toString()).put("quality", "999k")
        assertEquals("320k", OnlineSource.parse(badQuality).quality)
    }

    @Test fun jsSourceValidationRejectsIncompleteSources() {
        val noScript = OnlineSource(id = "a", name = "JS", type = OnlineSource.TYPE_JS, jsPlatforms = listOf("kw"))
        assertNotNull(noScript.validate())
        val noPlatform = OnlineSource(id = "b", name = "JS", type = OnlineSource.TYPE_JS, script = "lx.on('request',()=>{})")
        assertNotNull(noPlatform.validate())
    }

    @Test fun parseManyAcceptsJsTypeAliases() {
        val list = OnlineSource.parseMany("""{"name":"脚本源","type":"lx","script":"x","jsPlatforms":["kw"],"quality":"128k"}""")
        assertEquals(1, list.size)
        assertEquals(OnlineSource.TYPE_JS, list[0].type)
        assertEquals("128k", list[0].quality)
        // 模板/列表类型不写入 JS 字段
        val tpl = OnlineSource.parse(JSONObject("""{"name":"模板","type":"template","search":{"url":"https://a/{keyword}","list":"data","fields":{"title":"n","url":"u"}}}"""))
        assertEquals(OnlineSource.TYPE_TEMPLATE, tpl.type)
        assertFalse(tpl.toJson().has("script"))
    }
}
package com.manting.player.online

import com.manting.player.data.Track
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LxSearchTest {

    // ------------------------------------------------------------------
    // 固定样本（取自真实接口响应的字段结构，已裁剪无关字段）
    // ------------------------------------------------------------------

    private val kwSample = """
        {'ARTISTPIC':'','HIT':'2','PN':'0','RN':'2','abslist':[
          {'AARTIST':'Jay&nbsp;Chou','ALBUM':'叶惠美','ARTIST':'周杰伦','DC_TARGETID':'51685512','DC_TARGETTYPE':'music','DURATION':'269','MUSICRID':'MUSIC_51685512','SONGNAME':'晴天&nbsp;(Live)'},
          {'ALBUM':'七里香','ARTIST':'周杰伦','DC_TARGETID':'','DURATION':'299','MUSICRID':'MUSIC_186290','SONGNAME':'七里香'}
        ]}
    """.trimIndent()

    private val kgSample = """
        {"status":1,"error_code":0,"data":{"total":2,"info":[
          {"hash":"b3a52a7a958bf0aed0ebfba2e9a818b7","320hash":"1b56126a8a03924f1dd066259c095cbc","sqhash":"0a69169202de95aaf24a9944ccf0730d","songname":"晴天","singername":"周杰伦","album_name":"叶惠美","duration":269},
          {"hash":"","320hash":"","sqhash":"","songname":"无版权","singername":"某人","album_name":"","duration":10}
        ]}}
    """.trimIndent()

    private val wySample = """
        {"result":{"songCount":2,"songs":[
          {"id":2668397359,"name":"晴天","duration":270738,"artists":[{"id":1,"name":"RyaVocal"}],"album":{"id":9,"name":"晴天","picUrl":"http://p1.music.126.net/a.jpg"}},
          {"id":51685512,"name":"晴天","duration":269000,"artists":[{"name":"周杰伦"},{"name":"伴奏"}],"album":{"name":"叶惠美"}}
        ]},"code":200}
    """.trimIndent()

    private val txSample = """
        {"code":0,"data":{"keyword":"晴天","song":{"list":[
          {"songmid":"0039MnYb0qxYhV","songname":"晴天","albumname":"叶惠美","albummid":"000MkMU9m94xYF","interval":269,"singer":[{"id":4558,"name":"周杰伦"}]},
          {"songmid":"","songname":"空","interval":1,"singer":[]}
        ]}}}
    """.trimIndent()

    private val mgSample = """
        {"songResultData":{"result":[
          {"id":"3790007","copyrightId":"60054701923","contentId":"600902000006889366","name":"晴天","singers":[{"name":"周杰伦"}],"albums":[{"name":"叶惠美"}],"imgItems":[{"img":"https://d.musicapp.migu.cn/pic.jpg"}]},
          {"id":"1","copyrightId":"","contentId":"","name":"","singers":[]}
        ]}}
    """.trimIndent()

    // ------------------------------------------------------------------
    // 五个平台解析
    // ------------------------------------------------------------------

    @Test fun parseKwHandlesSingleQuotedBodyAndEntities() {
        val list = LxSearch.parseKw(kwSample)
        assertEquals(2, list.size)
        val a = list[0]
        assertEquals("kw", a.platform)
        assertEquals("51685512", a.songmid)
        assertEquals("晴天 (Live)", a.title)
        assertEquals("周杰伦", a.artist)
        assertEquals("叶惠美", a.album)
        assertEquals(269L, a.durationSec)
        // DC_TARGETID 为空时回退到 MUSICRID 去掉 MUSIC_ 前缀
        assertEquals("186290", list[1].songmid)
        assertEquals("七里香", list[1].title)
    }

    @Test fun parseKwReturnsEmptyOnGarbage() {
        assertTrue(LxSearch.parseKw("not json").isEmpty())
        assertTrue(LxSearch.parseKw("{}").isEmpty())
    }

    @Test fun parseKgKeepsAllQualityHashes() {
        val list = LxSearch.parseKg(kgSample)
        assertEquals(1, list.size)
        val s = list[0]
        assertEquals("kg", s.platform)
        assertEquals("b3a52a7a958bf0aed0ebfba2e9a818b7", s.songmid)
        assertEquals("b3a52a7a958bf0aed0ebfba2e9a818b7", s.hash128)
        assertEquals("1b56126a8a03924f1dd066259c095cbc", s.hash320)
        assertEquals("0a69169202de95aaf24a9944ccf0730d", s.hashFlac)
        assertEquals("晴天", s.title)
        assertEquals("周杰伦", s.artist)
        assertEquals("叶惠美", s.album)
        assertEquals(269L, s.durationSec)
    }

    @Test fun parseWyMapsArtistsAlbumDurationCover() {
        val list = LxSearch.parseWy(wySample)
        assertEquals(2, list.size)
        val a = list[0]
        assertEquals("wy", a.platform)
        assertEquals("2668397359", a.songmid)
        assertEquals("RyaVocal", a.artist)
        assertEquals("晴天", a.title)
        assertEquals("晴天", a.album)
        assertEquals(270L, a.durationSec)
        assertEquals("http://p1.music.126.net/a.jpg", a.cover)
        val b = list[1]
        assertEquals("周杰伦/伴奏", b.artist)
        assertEquals("", b.cover)
        assertTrue(b.hash128.isEmpty())
    }

    @Test fun parseTxBuildsCoverFromAlbumMid() {
        val list = LxSearch.parseTx(txSample)
        assertEquals(1, list.size)
        val s = list[0]
        assertEquals("tx", s.platform)
        assertEquals("0039MnYb0qxYhV", s.songmid)
        assertEquals("晴天", s.title)
        assertEquals("周杰伦", s.artist)
        assertEquals("叶惠美", s.album)
        assertEquals(269L, s.durationSec)
        assertEquals("https://y.gtimg.cn/music/photo_new/T002R300x300M000000MkMU9m94xYF.jpg", s.cover)
    }

    @Test fun parseMgUsesCopyrightIdAsSongMid() {
        val list = LxSearch.parseMg(mgSample)
        assertEquals(1, list.size)
        val s = list[0]
        assertEquals("mg", s.platform)
        assertEquals("60054701923", s.songmid)
        assertEquals("晴天", s.title)
        assertEquals("周杰伦", s.artist)
        assertEquals("叶惠美", s.album)
        assertEquals("https://d.musicapp.migu.cn/pic.jpg", s.cover)
    }

    // ------------------------------------------------------------------
    // extras ↔ musicInfo
    // ------------------------------------------------------------------

    @Test fun buildMusicInfoSelectsHashByQualityForKugou() {
        val song = LxSearch.parseKg(kgSample)[0]
        val extras = song.toExtrasJson()

        val info128 = LxSearch.buildMusicInfo(extras, "128k")
        assertEquals("b3a52a7a958bf0aed0ebfba2e9a818b7", info128.getString("hash"))
        assertEquals("晴天", info128.getString("name"))
        assertEquals("周杰伦", info128.getString("singer"))
        assertEquals(269L, info128.getLong("interval"))

        val info320 = LxSearch.buildMusicInfo(extras, "320k")
        assertEquals("1b56126a8a03924f1dd066259c095cbc", info320.getString("hash"))

        val infoFlac = LxSearch.buildMusicInfo(extras, "flac")
        assertEquals("0a69169202de95aaf24a9944ccf0730d", infoFlac.getString("hash"))
        assertEquals(3, infoFlac.getJSONArray("types").length())
    }

    @Test fun buildMusicInfoFallsBackWhenRequestedQualityMissing() {
        // 酷狗没有 SQ 时请求 flac → 回退 320k，再没有则回退 128k
        val extras = JSONObject()
            .put("platform", "kg")
            .put("songmid", "h128")
            .put("hash128", "h128")
            .put("hash320", "h320")
            .toString()
        assertEquals("h320", LxSearch.buildMusicInfo(extras, "flac").getString("hash"))
        val only128 = JSONObject().put("platform", "kg").put("songmid", "h128").put("hash128", "h128").toString()
        assertEquals("h128", LxSearch.buildMusicInfo(only128, "flac").getString("hash"))
    }

    @Test fun buildMusicInfoUsesSongMidForNonKugouPlatforms() {
        val song = LxSearch.parseTx(txSample)[0]
        val info = LxSearch.buildMusicInfo(song.toExtrasJson(), "320k")
        assertEquals("0039MnYb0qxYhV", info.getString("songmid"))
        assertEquals("0039MnYb0qxYhV", info.getString("hash"))
        assertEquals("tx", info.getString("platform"))
        // 没有 320k / flac hash 时 types 只包含 128k 一项
        assertEquals(1, info.getJSONArray("types").length())

        val mgInfo = LxSearch.buildMusicInfo(LxSearch.parseMg(mgSample)[0].toExtrasJson(), "128k")
        assertEquals("60054701923", mgInfo.getString("hash"))
    }

    @Test fun buildMusicInfoToleratesBlankExtras() {
        val info = LxSearch.buildMusicInfo("", "320k")
        assertEquals("", info.getString("songmid"))
        assertNotNull(info.getJSONArray("types"))
    }

    // ------------------------------------------------------------------
    // Track.extras 持久化
    // ------------------------------------------------------------------

    @Test fun trackExtrasRoundTripsThroughJson() {
        val song = LxSearch.parseKg(kgSample)[0]
        val t = Track(id = "online:s1:kg:${song.songmid}", title = song.title, artist = song.artist, isOnline = true, extras = song.toExtrasJson())
        val back = Track.fromJson(JSONObject(t.toJson().toString()))
        assertEquals(t.extras, back.extras)
        assertEquals(song.hashFlac, JSONObject(back.extras).getString("hashFlac"))
        // 普通曲目不会多出 extras 字段
        val plain = Track(id = "local:1", title = "本地")
        assertFalse(JSONObject(plain.toJson().toString()).has("extras"))
        assertEquals("", Track.fromJson(JSONObject(plain.toJson().toString())).extras)
    }
}
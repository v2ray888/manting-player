package com.manting.player.online

import com.manting.player.data.Lrc
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/**
 * 用纯 JDK 的 ServerSocket 起一个本地假音源（避免依赖 jdk.httpserver 模块），端到端验证：
 * 搜索 → 字段抽取 / transforms → 详情解析播放地址 → 歌词 → 播放列表(M3U/PLS/JSON) → 错误处理。
 */
class SourceEngineTest {

    private lateinit var server: MiniHttpServer
    private lateinit var base: String
    private val engine = SourceEngine()
    private val lastSearchQuery = AtomicReference("")
    private val lastAuthHeader = AtomicReference("")

    private val searchJson = """
        {
          "data": {
            "list": [
              {"id": "t1", "name": "晴天", "artist": "周杰伦", "album": "叶惠美", "cover": "http://img.example.com/100x100bb.jpg", "duration": 215, "small": "a_small"},
              {"id": "t2", "name": "第二首", "artist": "歌手乙", "album": "专辑乙", "cover": "//img.example.com/2.jpg", "duration": 90},
              {"id": "t3", "name": ""}
            ]
          },
          "code": 0
        }
    """.trimIndent()

    private val m3u = """
        #EXTM3U
        #EXTINF:123,歌手甲 - 歌曲甲
        song1.mp3
        #EXTINF:0,歌曲乙
        https://cdn.example.com/song2.mp3
        # 注释行应被忽略
        https://cdn.example.com/song3.mp3
    """.trimIndent()

    private val pls = """
        [playlist]
        File1=https://cdn.example.com/pls1.mp3
        Title1=PL歌手 - PL歌曲
        Length1=180
        File2=https://cdn.example.com/pls2.mp3
        Title2=只有标题
        Length2=60
        NumberOfEntries=2
        Version=2
    """.trimIndent()

    @Before
    fun setUp() {
        server = MiniHttpServer()
        server.route("/search2") {
            MiniHttpServer.Resp(
                200,
                """{"data":{"list":[{"id":"d1","name":"直链歌曲","play":"https://cdn.example.com/direct.mp3","lyricText":"[00:01.00]内联歌词"},{"id":"d2","name":"需要解析"}]}}"""
            )
        }
        server.route("/search") { req ->
            lastSearchQuery.set(req.rawQuery)
            lastAuthHeader.set(req.headers["authorization"] ?: "")
            MiniHttpServer.Resp(200, searchJson)
        }
        server.route("/detail/") { req ->
            when (req.path) {
                "/detail/t1" -> MiniHttpServer.Resp(200, """{"data":{"url":"https://cdn.example.com/t1.mp3?sig=abc"}}""")
                "/detail/t2" -> MiniHttpServer.Resp(200, """{"data":{"url":"//cdn.example.com/t2.mp3"}}""")
                else -> MiniHttpServer.Resp(404, """{"error":"not found"}""")
            }
        }
        server.route("/lyric/") { req ->
            val id = req.path.substringAfterLast('/')
            MiniHttpServer.Resp(200, """{"data":{"lyric":"[00:01.00]$id 歌词第一句\n[00:03.50]$id 歌词第二句"}}""")
        }
        server.route("/list.m3u") { MiniHttpServer.Resp(200, m3u, "audio/x-mpegurl; charset=utf-8") }
        server.route("/broken.json") { MiniHttpServer.Resp(200, "<html>not json</html>", "text/html") }
        server.route("/fail") { MiniHttpServer.Resp(500, """{"message":"boom"}""") }
        server.start()
        base = "http://127.0.0.1:${server.port}"
    }

    @After
    fun tearDown() {
        server.stop()
    }

    private fun fullSource() = OnlineSource(
        id = "test_src",
        name = "本地测试源",
        type = OnlineSource.TYPE_TEMPLATE,
        enabled = true,
        search = TemplateRequest(
            url = "$base/search?q={keyword}&page={page}",
            headers = mapOf("Authorization" to "Bearer token-1"),
            list = "data.list",
            fields = mapOf(
                "id" to "id",
                "title" to "name",
                "artist" to "artist",
                "album" to "album",
                "cover" to "cover",
                "durationSec" to "duration"
            ),
            transforms = mapOf("cover" to "100x100bb=>600x600bb")
        ),
        detail = TemplateRequest(url = "$base/detail/{id}", fields = mapOf("url" to "data.url")),
        lyric = LyricRequest(url = "$base/lyric/{id}", path = "data.lyric")
    )

    // ------------------------------------------------------------ 搜索

    @Test
    fun searchExtractsFieldsAndAppliesTransforms() {
        val source = fullSource()
        val tracks = engine.searchBlocking(source, "周杰伦 晴天")

        // t3 标题为空应被过滤
        assertEquals(2, tracks.size)

        val t1 = tracks[0]
        assertEquals("online:test_src:t1", t1.id)
        assertEquals("晴天", t1.title)
        assertEquals("周杰伦", t1.artist)
        assertEquals("叶惠美", t1.album)
        assertEquals("http://img.example.com/600x600bb.jpg", t1.cover) // transform 生效
        assertEquals(215_000L, t1.durationMs) // durationSec → ms
        assertTrue(t1.isOnline)
        assertEquals("test_src", t1.sourceId)
        assertEquals("本地测试源", t1.sourceName)
        assertEquals("", t1.uri) // 搜索阶段未给直链，等待 detail 解析

        val t2 = tracks[1]
        assertEquals("online:test_src:t2", t2.id)
        assertEquals("https://img.example.com/2.jpg", t2.cover) // 协议相对地址补全
        assertEquals(90_000L, t2.durationMs)
    }

    @Test
    fun searchEncodesKeywordAndSendsHeadersAndPage() {
        engine.searchBlocking(fullSource(), "周杰伦 晴天", page = 3)
        val q = lastSearchQuery.get()
        assertTrue("缺少 page 参数：$q", q.contains("page=3"))
        val rawQ = q.substringAfter("q=").substringBefore("&")
        assertEquals("周杰伦 晴天", URLDecoder.decode(rawQ, "UTF-8"))
        assertEquals("Bearer token-1", lastAuthHeader.get())
    }

    @Test
    fun searchWithDirectUrlFieldFillsUriWithoutDetail() {
        val src = OnlineSource(
            id = "direct_src",
            name = "直链模板",
            search = TemplateRequest(
                url = "$base/search2?q={keyword}",
                list = "data.list",
                fields = mapOf("id" to "id", "title" to "name", "url" to "play", "lyric" to "lyricText")
            )
        )
        val tracks = engine.searchBlocking(src, "x")
        assertEquals(2, tracks.size)
        assertEquals("https://cdn.example.com/direct.mp3", tracks[0].uri)
        assertEquals("[00:01.00]内联歌词", tracks[0].lyric)
        // 没有 play 字段的曲目：uri 保持为空，等待 detail 解析
        assertEquals("", tracks[1].uri)
        // 已是直链时 resolve 原样返回，无需 detail
        assertNull(src.detail)
        assertEquals("https://cdn.example.com/direct.mp3", engine.resolveBlocking(src, tracks[0]).uri)
    }

    @Test
    fun searchErrorsAreReadable() {
        // 非 JSON 响应
        val notJson = fullSource().copy(search = fullSource().search!!.copy(url = "$base/broken.json?q={keyword}"))
        try {
            engine.searchBlocking(notJson, "a")
            fail("非 JSON 应报错")
        } catch (e: IOException) {
            val msg = e.message!!
            assertTrue("错误信息应可读：$msg", msg.contains("JSON") || msg.contains("列表"))
        }
        // 列表路径不存在
        val badPath = fullSource().copy(search = fullSource().search!!.copy(list = "data.nope"))
        try {
            engine.searchBlocking(badPath, "a")
            fail("列表路径不存在应报错")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("data.nope"))
        }
        // HTTP 500
        val http500 = fullSource().copy(search = fullSource().search!!.copy(url = "$base/fail?q={keyword}"))
        try {
            engine.searchBlocking(http500, "a")
            fail("HTTP 500 应报错")
        } catch (e: IOException) {
            assertTrue(e.message!!.isNotBlank())
        }
        // 未配置 search
        val noSearch = OnlineSource(id = "x", name = "n")
        try {
            engine.searchBlocking(noSearch, "a")
            fail("未配置 search 应报错")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("搜索"))
        }
    }

    // ------------------------------------------------------------ 播放地址

    @Test
    fun resolveFetchesStreamUrlFromDetail() {
        val source = fullSource()
        val t1 = engine.searchBlocking(source, "x")[0]
        val resolved = engine.resolveBlocking(source, t1)
        assertEquals("https://cdn.example.com/t1.mp3?sig=abc", resolved.uri)
        assertEquals(t1.id, resolved.id)
        assertEquals(t1.title, resolved.title)

        // 协议相对地址补全 https
        val t2 = engine.searchBlocking(source, "x")[1]
        assertEquals("https://cdn.example.com/t2.mp3", engine.resolveBlocking(source, t2).uri)
    }

    @Test
    fun resolvePassesThroughExistingDirectUrl() {
        val source = fullSource()
        val direct = com.manting.player.data.Track(
            id = "online:test_src:t1", title = "直链", uri = "https://cdn.example.com/direct.mp3", isOnline = true, sourceId = "test_src"
        )
        assertEquals("https://cdn.example.com/direct.mp3", engine.resolveBlocking(source, direct).uri)
        // 不调用 detail 接口也不报错（即使 detail 为空）
        assertEquals("https://cdn.example.com/direct.mp3", engine.resolveBlocking(source.copy(detail = null), direct).uri)
    }

    @Test
    fun resolveUsesDetailUrlDirectlyWhenNoFields() {
        val source = fullSource().copy(detail = TemplateRequest(url = "$base/stream/{id}"))
        val t = engine.searchBlocking(source, "x")[0]
        assertEquals("$base/stream/t1", engine.resolveBlocking(source, t).uri)
    }

    @Test
    fun resolveErrorsWhenDetailMissingOrInvalid() {
        val source = fullSource()
        val t1 = engine.searchBlocking(source, "x")[0]
        try {
            engine.resolveBlocking(source.copy(detail = null), t1)
            fail("缺少 detail 应报错")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("detail"))
        }
        val badDetail = source.copy(detail = TemplateRequest(url = "$base/detail/missing/{id}", fields = mapOf("url" to "data.url")))
        try {
            engine.resolveBlocking(badDetail, t1)
            fail("detail 返回非法内容应报错")
        } catch (e: IOException) {
            assertTrue(e.message!!.isNotBlank())
        }
    }

    @Test
    fun resolveIsSuspendFriendly() = runBlocking {
        val source = fullSource()
        val t1 = engine.search(source, "x")[0]
        assertEquals("https://cdn.example.com/t1.mp3?sig=abc", engine.resolve(source, t1).uri)
    }

    // ------------------------------------------------------------ 歌词

    @Test
    fun fetchesLyricFromTemplateAndParsesWithLrc() = runBlocking {
        val source = fullSource()
        val t1 = engine.searchBlocking(source, "x")[0]
        val text = engine.fetchLyric(source, t1)
        assertTrue(text != null && text.contains("t1 歌词第一句"))
        val lines = Lrc.parse(text!!)
        assertEquals(2, lines.size)
        assertEquals(1000L, lines[0].timeMs)
        assertEquals("t1 歌词第一句", lines[0].text)
        assertEquals(3500L, lines[1].timeMs)
    }

    @Test
    fun inlineLyricWinsWithoutNetwork() = runBlocking {
        val track = com.manting.player.data.Track(id = "online:test_src:t9", title = "x", lyric = "[00:01.00]内联歌词", isOnline = true)
        assertEquals("[00:01.00]内联歌词", engine.fetchLyric(null, track))
    }

    @Test
    fun lyricWithoutPathReturnsWholeBody() = runBlocking {
        val source = fullSource()
        val t1 = engine.searchBlocking(source, "x")[0]
        val plainSource = source.copy(lyric = LyricRequest(url = "$base/list.m3u"))
        val text = engine.fetchLyric(plainSource, t1)
        assertTrue(text != null && text.contains("#EXTM3U"))
    }

    @Test
    fun lyricFailureReturnsNull() = runBlocking {
        val source = fullSource()
        val t1 = engine.searchBlocking(source, "x")[0]
        val bad = source.copy(lyric = LyricRequest(url = "$base/fail/{id}", path = "data.lyric"))
        assertEquals(null, engine.fetchLyric(bad, t1))
        assertEquals(null, engine.fetchLyric(source.copy(lyric = null), t1))
    }

    // ------------------------------------------------------------ 播放列表

    @Test
    fun parseM3uWithRelativeUrlsAndTitles() {
        val tracks = engine.parsePlaylist(m3u, "https://cdn.example.com/lists/list.m3u")
        assertEquals(3, tracks.size)

        assertEquals("https://cdn.example.com/lists/song1.mp3", tracks[0].uri)
        assertEquals("歌曲甲", tracks[0].title)
        assertEquals("歌手甲", tracks[0].artist)
        assertEquals(123_000L, tracks[0].durationMs)

        assertEquals("https://cdn.example.com/song2.mp3", tracks[1].uri)
        assertEquals("歌曲乙", tracks[1].title)
        assertEquals("", tracks[1].artist)

        // 没有 EXTINF 的链接用文件名作标题
        assertEquals("https://cdn.example.com/song3.mp3", tracks[2].uri)
        assertEquals("song3", tracks[2].title)

        assertTrue(tracks.all { it.isOnline })
        assertTrue(tracks.all { it.id.startsWith("url:") })
    }

    @Test
    fun parsePlsPlaylist() {
        val tracks = engine.parsePlaylist(pls, "https://cdn.example.com/list.pls")
        assertEquals(2, tracks.size)
        assertEquals("https://cdn.example.com/pls1.mp3", tracks[0].uri)
        assertEquals("PL歌曲", tracks[0].title)
        assertEquals("PL歌手", tracks[0].artist)
        assertEquals(180_000L, tracks[0].durationMs)
        assertEquals("只有标题", tracks[1].title)
        assertEquals(60_000L, tracks[1].durationMs)
    }

    @Test
    fun parseJsonPlaylistAndPlainUrlList() {
        val json = """
            [
              {"url": "a.mp3", "title": "甲", "artist": "A", "duration": 12},
              {"src": "/abs/b.mp3", "name": "乙"},
              {"title": "没有地址的应跳过"}
            ]
        """.trimIndent()
        val tracks = engine.parsePlaylist(json, "https://cdn.example.com/dir/x.json")
        assertEquals(2, tracks.size)
        assertEquals("https://cdn.example.com/dir/a.mp3", tracks[0].uri)
        assertEquals("甲", tracks[0].title)
        assertEquals(12_000L, tracks[0].durationMs)
        assertEquals("https://cdn.example.com/abs/b.mp3", tracks[1].uri)
        assertEquals("乙", tracks[1].title)

        val plain = engine.parsePlaylist("https://cdn.example.com/x.mp3\n\nhttps://cdn.example.com/y.mp3")
        assertEquals(2, plain.size)
        assertEquals("x", plain[0].title)
        assertEquals("y", plain[1].title)
    }

    @Test
    fun playlistErrors() {
        try {
            engine.parsePlaylist("   ")
            fail("空播放列表应报错")
        } catch (e: IOException) {
            assertTrue(e.message!!.isNotBlank())
        }
        try {
            engine.parsePlaylist("#EXTM3U\n# 只有注释")
            fail("无曲目应报错")
        } catch (e: IOException) {
            assertTrue(e.message!!.isNotBlank())
        }
    }

    @Test
    fun fetchPlaylistOverHttp() = runBlocking {
        val tracks = engine.fetchPlaylist("$base/list.m3u")
        assertEquals(3, tracks.size)
        // 相对地址按播放列表 URL 解析
        assertEquals("$base/song1.mp3", tracks[0].uri)
    }

    // ------------------------------------------------------------ 占位符替换

    @Test
    fun substituteHandlesAllPlaceholders() {
        val tpl = "https://h/s?q={keyword}&raw={keywordRaw}&id={id}&rid={idRaw}&p={page}"
        val out = engine.substitute(tpl, "周 杰伦", "a/b", "2")
        assertTrue(out.contains("q=%E5%91%A8+%E6%9D%B0%E4%BC%A6"))
        assertTrue(out.contains("raw=周 杰伦"))
        assertTrue(out.contains("id=a%2Fb"))
        assertTrue(out.contains("rid=a/b"))
        assertTrue(out.endsWith("p=2"))
        // 不需要替换的占位符保持原样（不同时提供 keyword / id）
        assertEquals("q={keyword}&id=x", engine.substitute("q={keyword}&id={id}", null, "x", null))
    }
}
/** 极简 HTTP/1.1 测试服务器：按最长前缀匹配路由，每个连接处理一个请求后关闭。 */
private class MiniHttpServer {
    data class Req(val path: String, val rawQuery: String, val headers: Map<String, String>)
    data class Resp(val code: Int, val body: String, val contentType: String = "application/json; charset=utf-8")

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newCachedThreadPool()
    private val routes = ConcurrentHashMap<String, (Req) -> Resp>()

    @Volatile
    private var running = true

    val port: Int get() = socket.localPort

    fun route(prefix: String, handler: (Req) -> Resp) {
        routes[prefix] = handler
    }

    fun start() {
        pool.execute {
            while (running) {
                try {
                    val client = socket.accept()
                    pool.execute { handle(client) }
                } catch (_: Exception) {
                    if (!running) break
                }
            }
        }
    }

    fun stop() {
        running = false
        runCatching { socket.close() }
        pool.shutdownNow()
    }

    private fun handle(client: Socket) {
        client.use { s ->
            try {
                val inp = s.getInputStream()
                val out = s.getOutputStream()
                val requestLine = readLine(inp) ?: return
                val parts = requestLine.split(" ")
                val target = parts.getOrElse(1) { "/" }
                val headers = HashMap<String, String>()
                while (true) {
                    val line = readLine(inp) ?: break
                    if (line.isEmpty()) break
                    val i = line.indexOf(':')
                    if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
                }
                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                if (contentLength > 0) {
                    val buf = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val r = inp.read(buf, read, contentLength - read)
                        if (r < 0) break
                        read += r
                    }
                }
                val path = target.substringBefore('?')
                val rawQuery = target.substringAfter('?', "")
                val handler = routes.entries.filter { path.startsWith(it.key) }.maxByOrNull { it.key.length }?.value
                val resp = handler?.invoke(Req(path, rawQuery, headers)) ?: Resp(404, """{"error":"not found"}""")
                val bytes = resp.body.toByteArray(Charsets.UTF_8)
                val status = when (resp.code) {
                    200 -> "OK"
                    404 -> "Not Found"
                    500 -> "Internal Server Error"
                    else -> "Status"
                }
                val head = "HTTP/1.1 ${resp.code} $status\r\nContent-Type: ${resp.contentType}\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.US_ASCII))
                out.write(bytes)
                out.flush()
            } catch (_: Exception) {
            }
        }
    }

    private fun readLine(inp: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = inp.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString().removeSuffix("\r")
            if (c == '\n'.code) return sb.toString().removeSuffix("\r")
            sb.append(c.toChar())
        }
    }
}

package com.manting.player.js

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

/**
 * 洛雪音乐（LX Music）自定义源 JS 运行时。
 *
 * 实现方式：
 * - 一个不挂载到界面的 WebView 作为 JS 沙箱，加载 assets/lx/harness.html；
 * - 垫片在该页面里构造 `globalThis.lx`（EVENT_NAMES / request / on / send / env / version /
 *   currentScriptInfo / utils），脚本通过 `(0, eval)` 在全局作用域执行；
 * - 脚本的所有网络请求经由 `lx.request` → `ManTingLx.http` 走原生 HttpURLConnection，
 *   页面不允许任何导航，也不暴露任何本地文件；
 * - 脚本执行与调用都必须在主线程发起（WebView 的要求），等待结果时挂起协程，不阻塞 UI。
 */
object LxRuntime {

    private const val TAG = "LxRuntime"
    private const val BASE_URL = "https://lx.manting.local/"
    private const val PAGE_READY_TIMEOUT_MS = 8_000L
    private const val INIT_TIMEOUT_MS = 15_000L
    private const val EVAL_TIMEOUT_MS = 15_000L
    private const val INVOKE_TIMEOUT_MS = 20_000L

    @Volatile
    private var appContext: Context? = null

    private var webView: WebView? = null
    private var pageReady: CompletableDeferred<Boolean>? = null
    private var initedDeferred: CompletableDeferred<LxInitedInfo>? = null
    private var loadedKey: String? = null
    private val callbacks = ConcurrentHashMap<String, CompletableDeferred<Pair<Boolean, String>>>()
    private val callSeq = AtomicLong(0)

    /** 在 Application.onCreate 中调用。 */
    fun init(context: Context) {
        appContext = context.applicationContext
    }

    val isInitialized: Boolean get() = appContext != null

    /**
     * 加载并初始化脚本：执行源码、等待 `inited` 事件，返回脚本声明的平台与能力。
     * 抛出 [IOException] 时 message 可直接展示给用户。
     */
    suspend fun inspect(script: String, meta: LxScriptMeta): LxInitedInfo = withContext(Dispatchers.Main) {
        val web = ensureWebView()
        awaitPageReady(web)

        val deferred = CompletableDeferred<LxInitedInfo>()
        initedDeferred = deferred

        val info = meta.toJson().apply { put("rawScript", script.take(2048)) }
        evalNoWait(web, "window.__mtSetInfo(" + JSONObject.quote(info.toString()) + ")")

        val evalRaw = withTimeoutOrNull(EVAL_TIMEOUT_MS) { evalAwait(web, "__mtEval(" + JSONObject.quote(script) + ")") }
            ?: throw IOException("脚本执行超时")
        val evalStr = (runCatching { JSONTokener(evalRaw ?: "null").nextValue() as? String }.getOrNull()) ?: ""
        val result = runCatching { JSONObject(evalStr) }.getOrNull()
            ?: throw IOException("JS 引擎未返回有效结果")
        if (!result.optBoolean("ok", false)) {
            val msg = result.optString("error").lineSequence().firstOrNull().orEmpty().take(180)
            throw IOException("脚本执行出错" + if (msg.isNotBlank()) "：$msg" else "")
        }

        // inited 可能在脚本同步执行时发出，也可能在更新检查等 Promise 回调里异步发出
        if (!deferred.isCompleted) {
            val inline = result.opt("inited")
            if (inline is JSONObject) {
                deferred.complete(LxInitedInfo.parse(inline))
            }
        }
        val inited = withTimeoutOrNull(INIT_TIMEOUT_MS) { deferred.await() }
            ?: throw IOException("脚本未发送 inited 事件（可能不是洛雪音乐自定义源脚本，或初始化超时）")
        loadedKey = keyOf(script, meta)
        inited
    }

    /**
     * 调用脚本注册的 request 处理器，例如 action = "musicUrl"。
     * 返回脚本给出的字符串（播放地址等）；抛 [IOException] 表示脚本报错或超时。
     */
    suspend fun invoke(
        script: String,
        meta: LxScriptMeta,
        source: String,
        action: String,
        info: JSONObject
    ): String = withContext(Dispatchers.Main) {
        val web = ensureWebView()
        awaitPageReady(web)
        if (loadedKey != keyOf(script, meta)) inspect(script, meta)

        val callId = "c" + callSeq.incrementAndGet()
        val deferred = CompletableDeferred<Pair<Boolean, String>>()
        callbacks[callId] = deferred
        try {
            val js = "__mtInvoke(" + JSONObject.quote(callId) + "," + JSONObject.quote(source) + "," +
                JSONObject.quote(action) + "," + JSONObject.quote(info.toString()) + ")"
            evalNoWait(web, js)
            val r = withTimeoutOrNull(INVOKE_TIMEOUT_MS) { deferred.await() }
                ?: throw IOException("音源响应超时")
            if (!r.first) throw IOException(r.second.ifBlank { "音源返回错误" })
            r.second
        } finally {
            callbacks.remove(callId)
        }
    }

    /** 当前 WebView 中加载的脚本是否与给定脚本一致。 */
    fun isLoaded(script: String, meta: LxScriptMeta): Boolean = loadedKey == keyOf(script, meta)

    private fun keyOf(script: String, meta: LxScriptMeta): String = meta.name + ":" + script.hashCode() + ":" + script.length

    // ------------------------------------------------------------------
    // WebView 管理（以下调用都必须在主线程）
    // ------------------------------------------------------------------

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(): WebView {
        webView?.let { return it }
        val ctx = appContext ?: throw IOException("JS 运行时未初始化")
        val w = try {
            WebView(ctx)
        } catch (e: Throwable) {
            throw IOException("当前系统 WebView 不可用，无法运行 JS 音源")
        }
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = false
            mediaPlaybackRequiresUserGesture = true
            blockNetworkLoads = true // 页面本身不加载任何网络资源；脚本需经 lx.request 走原生桥
        }
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = true
            override fun onPageFinished(view: WebView?, url: String?) {
                pageReady?.complete(true)
            }
        }
        w.addJavascriptInterface(Bridge(), "ManTingLx")
        val html = try {
            ctx.assets.open("lx/harness.html").use { String(it.readBytes(), Charsets.UTF_8) }
        } catch (e: Exception) {
            throw IOException("JS 运行时资源缺失：${e.message}")
        }
        val ready = CompletableDeferred<Boolean>()
        pageReady = ready
        loadedKey = null
        w.loadDataWithBaseURL(BASE_URL, html, "text/html", "utf-8", null)
        webView = w
        return w
    }

    private suspend fun awaitPageReady(web: WebView) {
        val ready = pageReady ?: throw IOException("JS 运行时尚未就绪")
        if (ready.isCompleted) return
        val ok = withTimeoutOrNull(PAGE_READY_TIMEOUT_MS) { ready.await() }
        if (ok == null) {
            throw IOException("JS 引擎启动超时")
        }
    }

    private fun evalNoWait(web: WebView, js: String) {
        web.evaluateJavascript(js, null)
    }

    private suspend fun evalAwait(web: WebView, js: String): String? = suspendCancellableCoroutine { cont ->
        web.evaluateJavascript(js) { value ->
            if (cont.isActive) cont.resume(value)
        }
    }

    // ------------------------------------------------------------------
    // JS 桥
    // ------------------------------------------------------------------

    private class Bridge {

        /** 同步 HTTP：运行在 WebView JavaBridge 线程，不占用主线程和 JS 渲染线程之外的资源。 */
        @JavascriptInterface
        fun http(rawUrl: String, optionsJson: String): String {
            return try {
                doHttp(rawUrl, optionsJson).toString()
            } catch (e: Throwable) {
                JSONObject().put("error", e.message ?: e.javaClass.simpleName).toString()
            }
        }

        @JavascriptInterface
        fun notifyInited(json: String) {
            val info = try {
                LxInitedInfo.parse(JSONObject(json))
            } catch (_: Exception) {
                return
            }
            initedDeferred?.complete(info)
        }

        @JavascriptInterface
        fun onInvokeResult(callId: String, ok: Boolean, data: String?) {
            callbacks.remove(callId)?.complete(ok to (data ?: ""))
        }

        @JavascriptInterface
        fun log(msg: String?) {
            if (msg != null) Log.d(TAG, msg.take(400))
        }
    }

    // ------------------------------------------------------------------
    // 供 lx.request 使用的原生 HTTP
    // ------------------------------------------------------------------

    private fun doHttp(rawUrl: String, optionsJson: String): JSONObject {
        val opt = try {
            if (optionsJson.isBlank()) JSONObject() else JSONObject(optionsJson)
        } catch (_: Exception) {
            JSONObject()
        }
        var currentUrl = rawUrl.trim().let { if (it.startsWith("//")) "https:$it" else it }
        if (!currentUrl.startsWith("http://") && !currentUrl.startsWith("https://")) {
            return JSONObject().put("error", "不支持的请求地址")
        }
        val method = opt.optString("method", "GET").uppercase().let { if (it == "POST") "POST" else "GET" }
        val timeout = opt.optInt("timeout", 8_000).coerceIn(2_000, 30_000)
        val headerJson = opt.optJSONObject("headers") ?: JSONObject()
        var body: String? = null
        if (opt.has("body") && !opt.isNull("body")) {
            val b = opt.opt("body")
            body = if (b is String) b else b.toString()
        }
        var contentType = opt.optString("contentType", "")
        if (contentType.isBlank() && body != null) {
            contentType = if (body.trimStart().startsWith("{") || body.trimStart().startsWith("[")) {
                "application/json; charset=utf-8"
            } else {
                "application/x-www-form-urlencoded"
            }
        }

        var redirects = 0
        while (true) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = timeout
                readTimeout = timeout
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "*/*")
                val keys = headerJson.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = headerJson.optString(k)
                    if (v.isNotEmpty() && !k.equals("Host", true) && !k.equals("Content-Length", true)) {
                        setRequestProperty(k, v)
                    }
                }
                if (method == "POST") {
                    doOutput = true
                    if (getRequestProperty("Content-Type").isNullOrBlank()) {
                        setRequestProperty("Content-Type", contentType.ifBlank { "application/json; charset=utf-8" })
                    }
                }
            }
            try {
                if (method == "POST") {
                    val payload = (body ?: "").toByteArray(Charsets.UTF_8)
                    conn.outputStream.use { it.write(payload) }
                }
                val code = conn.responseCode
                if (code in 300..399 && code != 304) {
                    val location = conn.getHeaderField("Location")
                    if (location != null && redirects < 5) {
                        currentUrl = resolveUrl(currentUrl, location)
                        redirects++
                        continue
                    }
                }
                val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
                var bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
                val encoding = conn.contentEncoding.orEmpty().lowercase()
                if (encoding.contains("gzip") && bytes.isNotEmpty()) {
                    bytes = runCatching {
                        java.util.zip.GZIPInputStream(bytes.inputStream()).use { it.readBytes() }
                    }.getOrDefault(bytes)
                }
                val headers = JSONObject()
                conn.headerFields?.forEach { (k, v) ->
                    if (k != null && v != null) headers.put(k.lowercase(), v.joinToString(", "))
                }
                val peek = bytes.copyOfRange(0, minOf(bytes.size, 512))
                val oneline = String(peek, Charsets.UTF_8).lineSequence().joinToString(" ")
                Log.d(TAG, "http $code $method ${currentUrl.take(120)} -> ${oneline.take(140)}")
                return JSONObject()
                    .put("statusCode", code)
                    .put("headers", headers)
                    .put("body", String(bytes, Charsets.UTF_8))
            } catch (e: IOException) {
                return JSONObject().put("error", e.message ?: "网络请求失败")
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun resolveUrl(base: String, location: String): String {
        return try {
            URI(base).resolve(location).toString()
        } catch (_: Exception) {
            location
        }
    }

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
}
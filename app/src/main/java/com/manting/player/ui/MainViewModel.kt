package com.manting.player.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.manting.player.data.ArtworkLoader
import com.manting.player.data.EffectUiState
import com.manting.player.data.LibraryRepository
import com.manting.player.data.Lrc
import com.manting.player.data.LrcRemote
import com.manting.player.data.Playlist
import com.manting.player.data.LrcLine
import com.manting.player.data.QueueState
import com.manting.player.data.Store
import com.manting.player.data.Track
import com.manting.player.dsp.EffectParams
import com.manting.player.dsp.Presets
import com.manting.player.js.LxRuntime
import com.manting.player.js.LxScriptMeta
import com.manting.player.js.LxSong
import com.manting.player.online.LxSearch
import com.manting.player.online.OnlineSource
import com.manting.player.online.SourceEngine
import com.manting.player.player.DspController
import com.manting.player.player.PlaybackService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import kotlin.math.abs
import kotlin.math.roundToInt
import org.json.JSONObject

data class OnlineSearchState(
    val keyword: String = "",
    val sourceId: String = "",
    val loading: Boolean = false,
    val results: List<Track> = emptyList(),
    val error: String? = null
)

data class ImportResult(val added: Int = 0, val updated: Int = 0, val error: String? = null) {
    val success: Boolean get() = error == null && (added + updated) > 0
}

/** 首页「风格频道」触发的搜索请求：seq 递增保证连续点同一个风格也能重新触发。 */
data class StyleRequest(val keyword: String = "", val seq: Long = 0L)

/** 首页歌单排行榜的一个榜单：用固定音源按关键词检索，按顺序作为名次展示。 */
data class ChartSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val keyword: String,
    val tint: Long
)

data class ChartState(
    val spec: ChartSpec? = null,
    val open: Boolean = false,
    val loading: Boolean = false,
    val tracks: List<Track> = emptyList(),
    val error: String? = null
)

/**
 * 应用级 ViewModel：音乐库、播放控制（通过 MediaController 连接 PlaybackService）、
 * 在线音源、歌词与音效状态全部汇聚于此。
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val appContext: Application get() = getApplication()
    private val store = Store(app)
    private val repo = LibraryRepository(app)
    private val engine = SourceEngine()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var lastStartedTrackId: String? = null
    private var searchJob: Job? = null

    // ---------------- 音乐库 / 收藏 / 最近 ----------------
    val hasAudioPermission = MutableStateFlow(repo.hasAudioPermission())
    val library = MutableStateFlow<List<Track>>(emptyList())
    val libraryLoaded = MutableStateFlow(false)
    val favorites = MutableStateFlow<List<Track>>(emptyList())
    val favoriteIds = MutableStateFlow<Set<String>>(emptySet())
    val recent = MutableStateFlow<List<Track>>(emptyList())
    /** 用户自建歌单 */
    val playlists = MutableStateFlow<List<Playlist>>(emptyList())
    /** 歌单详情覆盖层：空串表示关闭 */
    val openPlaylistId = MutableStateFlow("")
    /** 正在“加入歌单”的歌曲（非空时弹选择框） */
    val playlistPickerTrack = MutableStateFlow<Track?>(null)
    /** 每条最近播放的时间戳（id -> 毫秒），用于显示“刚刚 / 昨天” */
    val recentTimes = MutableStateFlow<Map<String, Long>>(emptyMap())

    // ---------------- 音源 ----------------
    val sources = MutableStateFlow<List<OnlineSource>>(emptyList())
    val onlineSourceId = MutableStateFlow("")
    val onlineSearch = MutableStateFlow(OnlineSearchState())
    val preparingOnline = MutableStateFlow(false)
    val styleRequest = MutableStateFlow(StyleRequest())

    // ---------------- 音效 / 主题 ----------------
    val effectState = MutableStateFlow(EffectUiState())
    /** 最近一次播放错误（用于音效自检页排查“音源能不能放、走到哪一步”） */
    val lastPlaybackError = MutableStateFlow<String?>(null)
    /** 播放页音效指示的刷新脉冲（由 ViewModel 定时推进，避免界面自己拉协程漏刷新） */
    val dspPulse = MutableStateFlow(0L)
    /** 音效 A/B 对比：true 时仅临时旁路引擎输出原声，不改动持久化的音效开关。 */
    val abBypass = MutableStateFlow(false)

    /** 首页歌单排行榜。 */
    val chartSpecs: List<ChartSpec> = listOf(
        ChartSpec("hot", "华语热歌榜", "当下最常被点播的流行热歌", "流行歌曲", 0xFFC8F560),
        ChartSpec("dj", "DJ 舞曲榜", "强节奏、适合开车和健身", "DJ舞曲", 0xFF6EE7F5),
        ChartSpec("canto", "粤语金曲榜", "港乐经典与新作", "粤语经典", 0xFF7AD7FF),
        ChartSpec("piano", "钢琴纯音榜", "安静的钢琴与轻音乐", "钢琴纯音乐", 0xFFB79CFF),
        ChartSpec("folk", "民谣榜", "木吉他与故事感嗓音", "民谣", 0xFFD8C38A),
        ChartSpec("rap", "说唱榜", "押韵与律动", "说唱嘻哈", 0xFFFF8A5B),
        ChartSpec("old", "经典老歌榜", "父母那一代的旋律", "经典老歌", 0xFFE0B084),
        ChartSpec("light", "轻音乐榜", "背景音乐、助眠放松", "轻音乐", 0xFF8FE3C0)
    )

    val chartState = MutableStateFlow(ChartState())
    private var chartJob: Job? = null
    val themeMode = MutableStateFlow("system")

    // ---------------- 播放状态 ----------------
    val nowPlaying = MutableStateFlow<Track?>(null)
    val isPlaying = MutableStateFlow(false)
    val isBuffering = MutableStateFlow(false)
    val positionMs = MutableStateFlow(0L)
    val durationMs = MutableStateFlow(0L)
    val shuffle = MutableStateFlow(false)
    val repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val queue = MutableStateFlow<List<Track>>(emptyList())
    val queueIndex = MutableStateFlow(-1)

    // ---------------- 歌词 ----------------
    val lyrics = MutableStateFlow<List<LrcLine>>(emptyList())
    val plainLyrics = MutableStateFlow<List<String>>(emptyList())
    val lyricLoading = MutableStateFlow(false)
    /** 歌词对齐微调（毫秒，正数=歌词提前显示） */
    val lyricOffsetMs = MutableStateFlow(0L)
    /** 当前歌词来源说明 / 失败原因，显示在歌词页 */
    val lyricNote = MutableStateFlow("")

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        favorites.value = store.loadFavorites()
        favoriteIds.value = favorites.value.map { it.id }.toSet()
        recent.value = store.loadRecent()
        recentTimes.value = store.loadRecentTimes()
        playlists.value = store.loadPlaylists()
        // 内置音源随版本升级自动刷新定义（保留用户的启用/停用状态），避免旧版内置地址失效
        val loadedSources = store.loadSources().map { it }
        val mergedSources = ArrayList<OnlineSource>(loadedSources)
        OnlineSource.builtIns.forEach { b ->
            val idx = mergedSources.indexOfFirst { it.id == b.id }
            if (idx >= 0) {
                mergedSources[idx] = b.copy(enabled = mergedSources[idx].enabled)
            } else {
                mergedSources.add(b.copy(enabled = true))
            }
        }
        sources.value = mergedSources
        if (mergedSources.size != loadedSources.size) store.saveSources(mergedSources)
        val savedActive = store.loadActiveSourceId()
        onlineSourceId.value = sources.value.firstOrNull { it.id == savedActive && it.enabled }?.id
            ?: sources.value.firstOrNull { it.enabled }?.id.orEmpty()
        themeMode.value = store.loadSettings().themeMode
        ensurePinnedSource()

        // 音效存档自检：全新安装默认开启「3D 音效」；旧版本残留/损坏的存档自动校正，避免“音效失效”
        val loadedEffect = store.loadEffectState()
        val resolved = Presets.resolveSavedEffect(
            hasSaved = store.hasEffectState(),
            masterEnabled = loadedEffect.masterEnabled,
            presetId = loadedEffect.presetId,
            eqPresetId = loadedEffect.eqPresetId,
            custom = loadedEffect.custom,
            storedCurrent = loadedEffect.current
        )
        val normalized = loadedEffect.copy(
            masterEnabled = resolved.masterEnabled,
            presetId = resolved.presetId,
            eqPresetId = resolved.eqPresetId,
            current = resolved.current,
            custom = resolved.custom
        )
        effectState.value = normalized
        applyEffectToEngine(normalized)
        if (resolved.changed) store.saveEffectState(normalized)

        refreshLibrary()
        viewModelScope.launch { ticker() }
    }

    // =====================================================================
    // 播放服务连接
    // =====================================================================

    fun connect() {
        if (controller != null || controllerFuture != null) return
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener({
            try {
                val c = future.get()
                controller = c
                c.addListener(controllerListener)
                syncFromController()
                restoreQueueIfNeeded()
            } catch (e: Exception) {
                controllerFuture = null
                _messages.tryEmit("播放服务连接失败：${e.message ?: "未知错误"}")
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    private var errorStreak = 0
    private var lastErrorAt = 0L

    private val controllerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player.playbackState == Player.STATE_READY && player.isPlaying) errorStreak = 0
            syncFromController()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val t = mediaItem?.mediaMetadata?.let { Track.fromMediaMetadata(it) }
            nowPlaying.value = t
            lastPlaybackError.value = null
            syncFromController()
            if (t != null) onTrackStarted(t)
            persistQueue()
        }

        override fun onPlayerError(error: PlaybackException) {
            val name = error.errorCodeName
            val hint = when {
                name.contains("NETWORK") || name.contains("IO") -> "网络异常，请检查网络或音源是否可用"
                name.contains("SOURCE") || name.contains("DECOD") -> "音频地址无效或格式不支持"
                else -> error.message?.take(60) ?: "未知错误"
            }
            lastPlaybackError.value = "$name · " + (error.message?.take(90) ?: "")
            val c = controller
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastErrorAt > 15000L) errorStreak = 0
            lastErrorAt = now
            // 出错时自动跳到下一首；连续整队列都失败（30 首内）才停下，避免死循环
            if (c != null && c.hasNextMediaItem() && errorStreak < 30) {
                errorStreak++
                c.seekToNextMediaItem()
                c.prepare()
                c.play()
                _messages.tryEmit("播放失败：$hint，已自动切到下一首")
            } else {
                _messages.tryEmit("播放失败：$hint")
            }
        }
    }

    private fun syncFromController() {
        val c = controller ?: return
        val t = c.currentMediaItem?.mediaMetadata?.let { Track.fromMediaMetadata(it) }
        if (nowPlaying.value?.id != t?.id) nowPlaying.value = t
        isPlaying.value = c.isPlaying
        isBuffering.value = c.playbackState == Player.STATE_BUFFERING
        shuffle.value = c.shuffleModeEnabled
        repeatMode.value = c.repeatMode
        val qIdx = if (c.mediaItemCount > 0) c.currentMediaItemIndex else -1
        queueIndex.value = qIdx
        if (queue.value.size != c.mediaItemCount) {
            val list = ArrayList<Track>(c.mediaItemCount)
            for (i in 0 until c.mediaItemCount) {
                Track.fromMediaMetadata(c.getMediaItemAt(i).mediaMetadata)?.let { list.add(it) }
            }
            if (list.size == c.mediaItemCount) queue.value = list
        }
        val d = c.duration
        if (d > 0 && d != C.TIME_UNSET) durationMs.value = d
    }

    private suspend fun ticker() {
        var ticks = 0
        while (true) {
            val c = controller
            if (c != null) {
                val d = c.duration
                if (d > 0 && d != C.TIME_UNSET) {
                    durationMs.value = d
                } else if (durationMs.value <= 0L) {
                    durationMs.value = nowPlaying.value?.durationMs ?: 0L
                }
                if (isPlaying.value) positionMs.value = c.currentPosition.coerceAtLeast(0L)
                ticks++
                if (ticks % 2 == 0) dspPulse.value = dspPulse.value + 1
                if (ticks % 20 == 0) persistQueue()
            }
            delay(250)
        }
    }

    private fun persistQueue() {
        val c = controller ?: return
        if (queue.value.isEmpty()) return
        store.saveQueueState(
            QueueState(
                tracks = queue.value,
                index = queueIndex.value.coerceAtLeast(0),
                positionMs = c.currentPosition.coerceAtLeast(0L)
            )
        )
    }

    private fun restoreQueueIfNeeded() {
        val c = controller ?: return
        if (c.mediaItemCount > 0) return
        val saved = store.loadQueueState()
        val playable = saved.tracks.filter { it.uri.isNotBlank() }
        if (playable.isEmpty()) return
        val idx = saved.index.coerceIn(0, playable.size - 1)
        queue.value = playable
        queueIndex.value = idx
        nowPlaying.value = playable[idx]
        durationMs.value = playable[idx].durationMs
        positionMs.value = saved.positionMs.coerceAtLeast(0L)
        c.setMediaItems(playable.map { it.toMediaItem() }, idx, saved.positionMs.coerceAtLeast(0L))
        c.prepare()
    }

    // =====================================================================
    // 本地音乐库
    // =====================================================================

    fun onPermissionResult(granted: Boolean) {
        hasAudioPermission.value = granted || repo.hasAudioPermission()
        refreshLibrary()
    }

    /** 应用回到前台时调用：重新检测音频权限，权限发生变化时刷新曲库。 */
    fun onAppResume() {
        val now = repo.hasAudioPermission()
        if (now != hasAudioPermission.value) {
            hasAudioPermission.value = now
            refreshLibrary()
        } else if (now && !libraryLoaded.value) {
            refreshLibrary()
        }
    }

    fun refreshLibrary() {
        hasAudioPermission.value = repo.hasAudioPermission()
        if (!hasAudioPermission.value) {
            library.value = emptyList()
            libraryLoaded.value = true
            return
        }
        viewModelScope.launch {
            val list = repo.scan()
            library.value = list
            libraryLoaded.value = true
        }
    }

    // =====================================================================
    // 队列与播放控制
    // =====================================================================

    private fun Track.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setUri(uri)
            .setMediaMetadata(toMediaMetadata())
            .build()

    private fun onTrackStarted(track: Track) {
        if (lastStartedTrackId == track.id) return
        lastStartedTrackId = track.id
        recent.value = (listOf(track) + recent.value.filterNot { it.id == track.id }).take(100)
        store.saveRecent(recent.value)
        val now = System.currentTimeMillis()
        val times = recentTimes.value.toMutableMap()
        times[track.id] = now
        // 只保留还在列表里的时间戳，避免无限增长
        val ids = recent.value.map { it.id }.toSet()
        times.keys.retainAll(ids)
        recentTimes.value = times
        store.saveRecentTimes(times)
        loadLyrics(track)
    }

    private fun startQueue(tracks: List<Track>, index: Int) {
        val c = controller
        if (c == null) {
            _messages.tryEmit("播放器还在连接，请稍后再试")
            return
        }
        val playable = tracks.filter { it.uri.isNotBlank() }
        if (playable.isEmpty()) {
            _messages.tryEmit("没有可播放的曲目")
            return
        }
        val targetId = tracks.getOrNull(index)?.id
        val startIndex = playable.indexOfFirst { it.id == targetId }.let { if (it >= 0) it else 0 }
        lastStartedTrackId = null
        queue.value = playable
        queueIndex.value = startIndex
        nowPlaying.value = playable[startIndex]
        positionMs.value = 0L
        durationMs.value = playable[startIndex].durationMs
        c.setMediaItems(playable.map { it.toMediaItem() }, startIndex, 0L)
        c.prepare()
        c.play()
        onTrackStarted(playable[startIndex])
    }

    /** 播放本地/已解析的曲目列表。 */
    fun playFromList(tracks: List<Track>, index: Int) {
        val t = tracks.getOrNull(index) ?: return
        if (t.isOnline && (t.uri.isBlank() || t.uri.contains("{id}"))) {
            val src = sources.value.find { it.id == t.sourceId }
            if (src == null) {
                _messages.tryEmit("找不到对应的在线音源")
                return
            }
            if (src.type == OnlineSource.TYPE_JS) {
                playJsFromList(tracks, index, src)
                return
            }
            viewModelScope.launch {
                preparingOnline.value = true
                try {
                    val resolved = resolveTracks(tracks, src)
                    val newIdx = resolved.indexOfFirst { it.id == t.id }
                    if (newIdx < 0) {
                        _messages.tryEmit("解析在线播放地址失败，请检查音源与网络")
                        return@launch
                    }
                    startQueue(resolved, newIdx)
                } finally {
                    preparingOnline.value = false
                }
            }
        } else {
            startQueue(tracks, index)
        }
    }

    /** 在线搜索结果的播放：先并发解析本批结果的播放地址（最多 6 路并发），再开始播放。 */
    fun playOnlineResults(results: List<Track>, index: Int, sourceId: String) {
        val src = sources.value.find { it.id == sourceId } ?: return
        val target = results.getOrNull(index) ?: return
        if (src.type == OnlineSource.TYPE_JS) {
            playJsFromList(results, index, src)
            return
        }
        viewModelScope.launch {
            preparingOnline.value = true
            try {
                val resolved = if (src.type == OnlineSource.TYPE_PLAYLIST) results.filter { it.uri.startsWith("http") }
                else resolveTracks(results, src)
                val newIdx = resolved.indexOfFirst { it.id == target.id }
                if (newIdx < 0) {
                    _messages.tryEmit("解析在线播放地址失败，请检查音源配置或网络")
                    return@launch
                }
                startQueue(resolved, newIdx)
            } finally {
                preparingOnline.value = false
            }
        }
    }

    private var lazyQueueJob: Job? = null

    /**
     * JS 音源的按需解析播放：只先解析当前点击的这一首，拿到地址立即出声；
     * 其余搜索结果在后台逐首解析（JS 线程单线程串行，不能一次全发），解析成功再追加进队列。
     */
    private fun playJsFromList(results: List<Track>, index: Int, src: OnlineSource) {
        val target = results.getOrNull(index) ?: return
        lazyQueueJob?.cancel()
        viewModelScope.launch {
            preparingOnline.value = true
            val resolvedTarget: Track? = try {
                if (target.uri.startsWith("http") && !target.uri.contains("{id}")) target else resolveJs(src, target)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _messages.tryEmit("解析播放地址失败：${(e.message ?: "网络异常").take(80)}")
                null
            } finally {
                preparingOnline.value = false
            }
            if (resolvedTarget == null) return@launch
            startQueue(listOf(resolvedTarget), 0)
            lazyQueueJob = viewModelScope.launch { appendResolvedRemainder(results, resolvedTarget.id, src) }
        }
    }

    /** 后台补全队列：按搜索结果顺序解析剩余曲目，成功一首追加一首，不打断当前播放。 */
    private suspend fun appendResolvedRemainder(results: List<Track>, firstId: String, src: OnlineSource) {
        val c = controller ?: return
        val seen = HashSet<String>()
        queue.value.firstOrNull { it.id == firstId }?.let { seen.add(it.title + "\u0001" + it.artist) }
        for (t in results) {
            if (t.id == firstId) continue
            if (queue.value.none { it.id == firstId }) break
            val key = t.title + "\u0001" + t.artist
            if (!seen.add(key)) continue // 同名同歌手跨平台只留一首
            val r = runCatching { resolveJs(src, t) }.getOrNull() ?: continue
            if (!r.uri.startsWith("http")) continue
            if (queue.value.none { it.id == firstId }) break
            if (queue.value.any { it.id == r.id }) continue
            c.addMediaItem(r.toMediaItem())
            queue.value = queue.value + r
        }
    }

    private suspend fun resolveTracks(tracks: List<Track>, src: OnlineSource): List<Track> = coroutineScope {
        val semaphore = Semaphore(6)
        tracks.map { t ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val needsResolve = t.uri.isBlank() || t.uri.contains("{id}")
                    val r = if (needsResolve) runCatching {
                        if (src.type == OnlineSource.TYPE_JS) resolveJs(src, t) else engine.resolve(src, t)
                    }.getOrNull() else t
                    r?.takeIf { it.uri.startsWith("http") }
                }
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun resolveOne(track: Track): Track? {
        if (!track.isOnline) return track
        if (track.uri.startsWith("http") && !track.uri.contains("{id}")) return track
        val src = sources.value.find { it.id == track.sourceId } ?: return null
        return runCatching {
            if (src.type == OnlineSource.TYPE_JS) resolveJs(src, track) else engine.resolve(src, track)
        }.getOrNull()?.takeIf { it.uri.startsWith("http") }
    }

    /**
     * 洛雪 JS 音源解析：把搜索阶段保存的 extras 还原为脚本需要的 musicInfo，
     * 在应用内 JS 沙箱中调用脚本的 musicUrl 动作，拿到真实播放地址。
     */
    private suspend fun resolveJs(src: OnlineSource, track: Track): Track {
        if (src.script.isBlank()) throw java.io.IOException("JS 音源缺少脚本内容")
        val meta = LxScriptMeta.parse(src.script)
        val quality = src.quality.takeIf { it in OnlineSource.JS_QUALITIES } ?: "320k"
        val platform = try { JSONObject(track.extras.ifBlank { "{}" }).optString("platform") } catch (_: Exception) { "" }
        val info = JSONObject().apply {
            put("type", quality)
            put("musicInfo", LxSearch.buildMusicInfo(track.extras, quality))
        }
        val raw = LxRuntime.invoke(src.script, meta, platform, "musicUrl", info).trim()
        val url = if (raw.startsWith("{")) {
            try { JSONObject(raw).optString("url") } catch (_: Exception) { "" }
        } else raw
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw java.io.IOException("音源未返回有效的播放地址" + if (raw.isNotBlank()) "：${raw.take(100)}" else "")
        }
        return track.copy(uri = url)
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
        } else if (c.mediaItemCount > 0) {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() {
        val c = controller ?: return
        if (c.hasNextMediaItem()) c.seekToNextMediaItem()
    }

    fun previous() {
        val c = controller ?: return
        if (c.currentPosition > 3000L) {
            c.seekTo(0L)
        } else if (c.hasPreviousMediaItem()) {
            c.seekToPreviousMediaItem()
        } else {
            c.seekTo(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        val c = controller ?: return
        c.seekTo(positionMs.coerceAtLeast(0L))
        this.positionMs.value = positionMs.coerceAtLeast(0L)
    }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
    }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun jumpToQueue(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) {
            c.seekTo(index, 0L)
            c.play()
        }
    }

    fun removeFromQueue(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) {
            c.removeMediaItem(index)
            queue.value = queue.value.toMutableList().also { if (index in it.indices) it.removeAt(index) }
            syncFromController()
            persistQueue()
        }
    }

    fun addNext(track: Track) = enqueue(track, next = true)

    fun addToQueue(track: Track) = enqueue(track, next = false)

    private fun enqueue(track: Track, next: Boolean) {
        viewModelScope.launch {
            val c = controller ?: return@launch
            val resolved = resolveOne(track)
            if (resolved == null) {
                _messages.tryEmit("解析在线播放地址失败，无法加入队列")
                return@launch
            }
            if (c.mediaItemCount == 0) {
                startQueue(listOf(resolved), 0)
                return@launch
            }
            val insertAt = if (next) (c.currentMediaItemIndex + 1).coerceIn(0, c.mediaItemCount) else c.mediaItemCount
            c.addMediaItem(insertAt, resolved.toMediaItem())
            val q = queue.value.toMutableList()
            val qi = insertAt.coerceIn(0, q.size)
            q.add(qi, resolved)
            queue.value = q
            _messages.tryEmit(if (next) "已设为下一首播放" else "已加入播放队列")
        }
    }

    /** 列表级播放：整张收藏 / 最近列表一起播，可随机起播。 */
    fun playAll(tracks: List<Track>, shuffled: Boolean = false) {
        if (tracks.isEmpty()) {
            _messages.tryEmit("列表还是空的")
            return
        }
        val c = controller ?: run {
            _messages.tryEmit("播放器还在连接，请稍后再试")
            return
        }
        c.shuffleModeEnabled = shuffled
        shuffle.value = shuffled
        val start = if (shuffled) (0 until tracks.size).random() else 0
        playFromList(tracks, start)
    }

    // ---------------- 自建歌单 ----------------

    private fun persistPlaylists(list: List<Playlist>) {
        playlists.value = list
        store.savePlaylists(list)
    }

    fun createPlaylist(name: String, firstTrack: Track? = null): String {
        val clean = name.trim().ifBlank { "我的歌单" }
        val id = "pl_" + System.currentTimeMillis().toString(36)
        val pl = Playlist(
            id = id,
            name = clean,
            tracks = if (firstTrack != null) listOf(firstTrack) else emptyList(),
            createdAt = System.currentTimeMillis()
        )
        persistPlaylists(listOf(pl) + playlists.value)
        _messages.tryEmit("已创建歌单「$clean」")
        return id
    }

    fun renamePlaylist(id: String, name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        persistPlaylists(playlists.value.map { if (it.id == id) it.copy(name = clean) else it })
        _messages.tryEmit("歌单已重命名为「$clean」")
    }

    fun deletePlaylist(id: String) {
        val target = playlists.value.find { it.id == id } ?: return
        persistPlaylists(playlists.value.filterNot { it.id == id })
        if (openPlaylistId.value == id) openPlaylistId.value = ""
        _messages.tryEmit("已删除歌单「${target.name}」")
    }

    fun addToPlaylist(id: String, track: Track) {
        val target = playlists.value.find { it.id == id } ?: return
        if (target.tracks.any { it.id == track.id }) {
            _messages.tryEmit("「${target.name}」里已经有这首了")
            return
        }
        persistPlaylists(playlists.value.map {
            if (it.id == id) it.copy(tracks = it.tracks + track) else it
        })
        _messages.tryEmit("已加入「${target.name}」")
    }

    fun removeFromPlaylist(id: String, trackId: String) {
        persistPlaylists(playlists.value.map {
            if (it.id == id) it.copy(tracks = it.tracks.filterNot { t -> t.id == trackId }) else it
        })
    }

    fun playPlaylist(id: String, shuffled: Boolean = false) {
        val pl = playlists.value.find { it.id == id } ?: return
        if (pl.tracks.isEmpty()) {
            _messages.tryEmit("这个歌单还是空的")
            return
        }
        playAll(pl.tracks, shuffled)
    }

    fun openPlaylist(id: String) { openPlaylistId.value = id }
    fun closePlaylist() { openPlaylistId.value = "" }
    fun askAddToPlaylist(track: Track) { playlistPickerTrack.value = track }
    fun dismissPlaylistPicker() { playlistPickerTrack.value = null }

    /** 清空最近播放记录（不动收藏、不动播放队列）。 */
    fun clearRecent() {
        recent.value = emptyList()
        recentTimes.value = emptyMap()
        store.saveRecent(emptyList())
        store.saveRecentTimes(emptyMap())
        _messages.tryEmit("已清空最近播放")
    }

    fun toggleFavorite(track: Track) {
        val exists = favoriteIds.value.contains(track.id)
        favorites.value = if (exists) favorites.value.filterNot { it.id == track.id } else listOf(track) + favorites.value
        favoriteIds.value = favorites.value.map { it.id }.toSet()
        store.saveFavorites(favorites.value)
        _messages.tryEmit(if (exists) "已取消收藏" else "已收藏")
    }

    // =====================================================================
    // 歌词
    // =====================================================================

    private fun loadLyrics(track: Track) {
        lyrics.value = emptyList()
        plainLyrics.value = emptyList()
        lyricLoading.value = true
        lyricNote.value = ""
        viewModelScope.launch {
            // 1) 内置歌词 / 缓存
            val cached = withContext(Dispatchers.IO) {
                if (track.lyric.isNotBlank()) track.lyric else store.loadLyricCache(track.id)
            }
            if (nowPlaying.value?.id != track.id) return@launch
            if (!cached.isNullOrBlank()) {
                applyLyricText(cached, if (track.lyric.isNotBlank()) "内置歌词" else "已缓存歌词")
                lyricLoading.value = false
                return@launch
            }
            // 2) 本地同名 lrc / JS 音源 / 引擎
            val text = withContext(Dispatchers.IO) { loadLyricText(track) }
            if (nowPlaying.value?.id != track.id) return@launch
            if (!text.isNullOrBlank()) {
                applyLyricText(text, "来自当前音源")
                withContext(Dispatchers.IO) { store.saveLyricCache(track.id, text) }
                lyricLoading.value = false
                return@launch
            }
            // 3) 独立歌词库兜底
            val remote = withContext(Dispatchers.IO) {
                runCatching {
                    LrcRemote.fetch(track.title, track.artist, track.durationMs / 1000, track.album)
                }.getOrNull()
            }
            if (nowPlaying.value?.id != track.id) return@launch
            if (!remote.isNullOrBlank()) {
                applyLyricText(remote, "来自歌词库")
                withContext(Dispatchers.IO) { store.saveLyricCache(track.id, remote) }
            } else {
                lyricNote.value = if (track.isOnline) "这个音源没返回歌词，歌词库也没找到" else "本地没有同名 .lrc 文件"
            }
            lyricLoading.value = false
        }
    }

    private fun applyLyricText(text: String, note: String) {
        val parsed = Lrc.parse(text)
        if (parsed.isNotEmpty()) {
            lyrics.value = parsed
            plainLyrics.value = emptyList()
        } else {
            lyrics.value = emptyList()
            plainLyrics.value = Lrc.plainLines(text)
        }
        lyricNote.value = note
    }

    /** 歌词页「重试」：清掉缓存重新取一遍。 */
    fun retryLyrics() {
        val t = nowPlaying.value ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.saveLyricCache(t.id, "") }
            loadLyrics(t.copy(lyric = ""))
        }
    }

    /** 手动粘贴 LRC 文本（找不到歌词时救急，会记住）。 */
    fun importLyricText(text: String) {
        val t = nowPlaying.value ?: return
        val clean = text.trim()
        if (clean.isBlank()) return
        applyLyricText(clean, "手动导入")
        viewModelScope.launch { withContext(Dispatchers.IO) { store.saveLyricCache(t.id, clean) } }
    }

    fun nudgeLyricOffset(deltaMs: Long) {
        lyricOffsetMs.value = (lyricOffsetMs.value + deltaMs).coerceIn(-8000L, 8000L)
    }

    fun resetLyricOffset() { lyricOffsetMs.value = 0L }

    /** 内置 / 本地同名 lrc / 当前音源（JS 脚本或引擎接口）取歌词。 */
    private suspend fun loadLyricText(track: Track): String? {
        if (track.lyric.isNotBlank()) return track.lyric
        if (!track.isOnline) {
            val p = track.path
            if (p.isNotBlank()) {
                val f = File(p)
                val parent = f.parentFile
                if (parent != null) {
                    val base = f.nameWithoutExtension
                    for (name in listOf("$base.lrc", "$base.LRC", "$base.Lrc")) {
                        val c = File(parent, name)
                        if (c.exists() && c.canRead()) {
                            try { return decodeText(c.readBytes()) } catch (_: Exception) {}
                        }
                    }
                }
            }
            return null
        }
        val src = sources.value.find { it.id == track.sourceId }
        return try {
            if (src != null && src.type == OnlineSource.TYPE_JS) resolveJsLyric(src, track)
            else engine.fetchLyric(src, track)
        } catch (_: Exception) { null }
    }

    /** 洛雪 JS 音源的歌词：调用脚本的 lyric 动作，返回 LRC 文本或 {lyric, tlyric} JSON。 */
    private suspend fun resolveJsLyric(src: OnlineSource, track: Track): String? {
        if (src.script.isBlank()) return null
        val meta = LxScriptMeta.parse(src.script)
        val quality = src.quality.takeIf { it in OnlineSource.JS_QUALITIES } ?: "320k"
        val platform = try { JSONObject(track.extras.ifBlank { "{}" }).optString("platform") } catch (_: Exception) { "" }
        val info = JSONObject().apply {
            put("type", "lyric")
            put("musicInfo", LxSearch.buildMusicInfo(track.extras, quality))
        }
        val raw = LxRuntime.invoke(src.script, meta, platform, "lyric", info).trim()
        if (raw.isBlank()) return null
        if (!raw.startsWith("{") && !raw.startsWith("[")) return unwrapLyric(raw)
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return unwrapLyric(raw)
        // 常见几种返回结构：{lyric,tlyric} / {data:{lyric}} / {data:"..."} / {lrc}
        val candidates = listOf(
            o.optString("lyric"),
            o.optString("tlyric"),
            o.optString("lrc"),
            o.optString("lyrics")
        )
        candidates.firstOrNull { it.isNotBlank() }?.let { return unwrapLyric(it) }
        val data = o.opt("data")
        when (data) {
            is JSONObject -> listOf("lyric", "tlyric", "lrc", "lyrics")
                .map { data.optString(it) }
                .firstOrNull { it.isNotBlank() }
                ?.let { return unwrapLyric(it) }
            is String -> if (data.isNotBlank()) return unwrapLyric(data)
            else -> Unit
        }
        return null
    }

    /** 部分音源把 LRC 做 base64 编码返回。 */
    private fun unwrapLyric(text: String): String? {
        val t = text.trim()
        if (t.isEmpty()) return null
        if (t.contains("[") && t.contains("]")) return t
        return try {
            val decoded = String(android.util.Base64.decode(t, android.util.Base64.DEFAULT), Charsets.UTF_8)
            if (decoded.contains("[") && decoded.contains("]")) decoded else t
        } catch (_: Exception) {
            t
        }
    }

    private fun decodeText(bytes: ByteArray): String {
        return try {
            val dec = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            dec.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            String(bytes, charset("GBK"))
        }
    }

    // =====================================================================
    // 在线音源管理
    // =====================================================================

    fun selectOnlineSource(id: String) {
        // 点一下就是「用它」：顺带把被关掉的音源启用回来，避免选了却不生效
        val target = sources.value.find { it.id == id } ?: return
        if (!target.enabled) {
            val updated = sources.value.map { if (it.id == id) it.copy(enabled = true) else it }
            sources.value = updated
            store.saveSources(updated)
        }
        if (onlineSourceId.value == id) return
        onlineSourceId.value = id
        store.saveActiveSourceId(id)
        onlineSearch.value = OnlineSearchState(sourceId = id)
    }

    /**
     * 首页风格频道：把风格关键词交给搜索页并立即用当前在线音源搜索。
     * 本地曲库里若有标题/歌手/专辑命中该关键词的歌曲，也会一并前置展示（非 JS 音源本地优先）。
     */
    fun requestStyleSearch(keyword: String) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return
        styleRequest.value = StyleRequest(kw, styleRequest.value.seq + 1)
        searchOnline(kw)
    }

    fun searchOnline(keyword: String) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return
        val list = sources.value
        var src = list.find { it.id == onlineSourceId.value && it.enabled }
        if (src == null) src = list.firstOrNull { it.enabled }
        if (src == null) {
            _messages.tryEmit("请先在「音源」页启用或导入一个在线音源")
            return
        }
        onlineSourceId.value = src.id
        searchJob?.cancel()
        if (src.type == OnlineSource.TYPE_PLAYLIST) {
            val hits = src.tracks.filter { t ->
                t.title.contains(kw, ignoreCase = true) || t.artist.contains(kw, ignoreCase = true) || t.album.contains(kw, ignoreCase = true)
            }
            onlineSearch.value = OnlineSearchState(keyword = kw, sourceId = src.id, loading = false, results = hits)
            return
        }
        if (src.type == OnlineSource.TYPE_JS) {
            onlineSearch.value = OnlineSearchState(keyword = kw, sourceId = src.id, loading = true)
            searchJob = viewModelScope.launch {
                try {
                    val res = withContext(Dispatchers.IO) { searchJs(src, kw) }
                    val cur = onlineSearch.value
                    if (cur.keyword == kw && cur.sourceId == src.id) {
                        onlineSearch.value = cur.copy(loading = false, results = res, error = null)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val cur = onlineSearch.value
                    if (cur.keyword == kw && cur.sourceId == src.id) {
                        onlineSearch.value = cur.copy(loading = false, error = e.message ?: "搜索失败")
                    }
                }
            }
            return
        }
        onlineSearch.value = OnlineSearchState(keyword = kw, sourceId = src.id, loading = true)
        searchJob = viewModelScope.launch {
            try {
                val res = engine.search(src, kw)
                val cur = onlineSearch.value
                if (cur.keyword == kw && cur.sourceId == src.id) {
                    onlineSearch.value = cur.copy(loading = false, results = res, error = null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val cur = onlineSearch.value
                if (cur.keyword == kw && cur.sourceId == src.id) {
                    onlineSearch.value = cur.copy(loading = false, error = e.message ?: "搜索失败")
                }
            }
        }
    }

    /** 洛雪 JS 音源的搜索：逐个平台调用公开搜索接口，按平台轮询交错合并结果。 */
    private fun searchJs(src: OnlineSource, kw: String): List<Track> {
        val platforms = src.jsPlatforms.ifEmpty { LxSearch.PLATFORMS }
        if (platforms.isEmpty()) throw java.io.IOException("该 JS 音源没有可用的搜索平台")
        val outcomes = platforms.map { p -> p to runCatching { LxSearch.search(p, kw, 1) } }
        val merged = ArrayList<Track>()
        val maxSize = outcomes.maxOfOrNull { it.second.getOrNull()?.size ?: 0 } ?: 0
        for (i in 0 until maxSize) {
            for ((p, r) in outcomes) {
                val song = r.getOrNull()?.getOrNull(i) ?: continue
                merged.add(jsSongToTrack(src, song))
            }
        }
        if (merged.isEmpty()) {
            val errs = outcomes.mapNotNull { it.second.exceptionOrNull()?.message }.distinct()
            if (errs.isNotEmpty() && outcomes.all { it.second.isFailure }) {
                throw java.io.IOException("搜索失败：${errs.first()}")
            }
            throw java.io.IOException("没有搜索到「$kw」的结果")
        }
        return merged
    }

    private fun jsSongToTrack(src: OnlineSource, song: LxSong): Track = Track(
        id = "online:${src.id}:${song.platform}:${song.songmid}",
        title = song.title,
        artist = song.artist,
        album = song.album,
        durationMs = song.durationSec * 1000L,
        cover = song.cover,
        isOnline = true,
        sourceId = src.id,
        sourceName = "${src.name} · ${LxSearch.platformLabel(song.platform)}",
        extras = song.toExtrasJson()
    )

    fun addSourcesFromText(text: String): ImportResult {
        val parsed = try {
            OnlineSource.parseMany(text)
        } catch (e: Exception) {
            return ImportResult(error = e.message ?: "解析失败")
        }
        val errors = ArrayList<String>()
        val valid = ArrayList<OnlineSource>()
        parsed.forEachIndexed { i, s ->
            val err = s.validate()
            if (err != null) errors.add("第 ${i + 1} 个：$err") else valid.add(s)
        }
        if (valid.isEmpty()) return ImportResult(error = errors.joinToString("；").ifBlank { "没有可导入的音源" })
        val current = sources.value.toMutableList()
        var added = 0
        var updated = 0
        valid.forEach { src ->
            val idx = current.indexOfFirst { it.id == src.id || (!it.builtIn && !src.builtIn && it.name == src.name) }
            if (idx >= 0) {
                current[idx] = src.copy(id = current[idx].id, builtIn = current[idx].builtIn, enabled = true)
                updated++
            } else {
                current.add(src.copy(enabled = true))
                added++
            }
        }
        sources.value = current
        store.saveSources(current)
        fixOnlineSelection()
        _messages.tryEmit("导入成功：新增 $added 个" + if (updated > 0) "，更新 $updated 个" else "")
        if (errors.isNotEmpty()) _messages.tryEmit("部分条目无效：" + errors.joinToString("；"))
        return ImportResult(added = added, updated = updated)
    }

    fun importSourcesFromUri(uri: Uri) {
        viewModelScope.launch {
            val text = try {
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                } ?: throw IllegalStateException("无法读取文件")
            } catch (e: Exception) {
                _messages.tryEmit("读取文件失败：${e.message}")
                return@launch
            }
            val trimmed = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                val r = addSourcesFromText(text)
                if (r.error != null) _messages.tryEmit("导入失败：${r.error}")
            } else if (trimmed.isNotBlank()) {
                importJsSourceFromText(text)
            } else {
                _messages.tryEmit("导入失败：文件内容为空")
            }
        }
    }

    fun importSourceFromUrl(url: String) {
        val u = url.trim()
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            _messages.tryEmit("请输入 http(s) 开头的音源配置地址")
            return
        }
        viewModelScope.launch {
            try {
                val text = withContext(Dispatchers.IO) { engine.execute(u, "GET", emptyMap(), "") }
                val r = addSourcesFromText(text)
                if (r.error != null) _messages.tryEmit("导入失败：${r.error}")
            } catch (e: Exception) {
                _messages.tryEmit("导入失败：${e.message}")
            }
        }
    }

    // ---------------------------------------------------------------------
    // 洛雪音乐（LX Music）JS 自定义源
    // ---------------------------------------------------------------------

    fun importJsSourceFromUrl(url: String) {
        val u = url.trim()
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            _messages.tryEmit("请输入 http(s) 开头的 JS 脚本地址")
            return
        }
        viewModelScope.launch {
            _messages.tryEmit("正在下载 JS 音源脚本…")
            val text = try {
                withContext(Dispatchers.IO) {
                    engine.execute(u, "GET", mapOf("Accept" to "application/javascript, text/javascript, */*"), "")
                }
            } catch (e: Exception) {
                _messages.tryEmit("下载脚本失败：${e.message}")
                return@launch
            }
            importJsSourceFromText(text, u)
        }
    }

    fun importJsSourceFromText(text: String, sourceUrl: String = "") {
        val script = text.removePrefix("\uFEFF").trim()
        if (script.isBlank()) {
            _messages.tryEmit("脚本内容为空")
            return
        }
        if (script.length > 2_000_000) {
            _messages.tryEmit("脚本过大（超过 2MB），已拒绝导入")
            return
        }
        if (!LxRuntime.isInitialized) {
            _messages.tryEmit("JS 运行时未初始化")
            return
        }
        viewModelScope.launch {
            _messages.tryEmit("正在应用内 JS 沙箱中初始化脚本…")
            val meta = LxScriptMeta.parse(script)
            val result = runCatching { LxRuntime.inspect(script, meta) }
            val inited = result.getOrNull()
            if (inited == null) {
                _messages.tryEmit("JS 音源初始化失败：${result.exceptionOrNull()?.message ?: "未知错误"}")
                return@launch
            }
            val known = inited.sources.keys.filter { it in LxSearch.PLATFORMS && inited.sources[it]?.actions?.contains("musicUrl") == true }
            if (known.isEmpty()) {
                val declared = inited.sources.keys.joinToString("/").ifBlank { "无" }
                _messages.tryEmit("脚本已加载，但没有慢听支持的平台（声明：$declared；支持 kw/kg/tx/wy/mg 的 musicUrl）")
                return@launch
            }
            val scriptName = meta.name.ifBlank { "JS 音源" }
            val existing = sources.value.firstOrNull { it.type == OnlineSource.TYPE_JS && ((sourceUrl.isNotBlank() && it.scriptUrl == sourceUrl) || it.name == scriptName) }
            val qualitys = inited.sources.values.flatMap { it.qualitys }.toSet()
            val pinned = sourceUrl == OnlineSource.PINNED_JS_URL || scriptName == OnlineSource.PINNED_JS_NAME
            val defaultQuality = existing?.quality ?: when {
                pinned && (OnlineSource.PINNED_DEFAULT_QUALITY in qualitys || qualitys.isEmpty()) -> OnlineSource.PINNED_DEFAULT_QUALITY
                qualitys.isEmpty() || "320k" in qualitys -> "320k"
                "128k" in qualitys -> "128k"
                else -> qualitys.first()
            }
            val desc = buildString {
                append(meta.description.ifBlank { "洛雪音乐（LX Music）自定义源" })
                if (meta.version.isNotBlank()) append(" · v").append(meta.version)
                append(" · 平台 ").append(known.joinToString("/"))
            }
            val src = OnlineSource(
                id = existing?.id ?: OnlineSource.newId(),
                name = scriptName,
                description = desc,
                author = meta.author.ifBlank { meta.homepage },
                type = OnlineSource.TYPE_JS,
                enabled = true,
                script = script,
                scriptUrl = sourceUrl,
                quality = defaultQuality,
                jsPlatforms = known
            )
            val updated = sources.value.filterNot { it.id == src.id } + src
            sources.value = updated
            store.saveSources(updated)
            fixOnlineSelection()
            _messages.tryEmit((if (existing != null) "已更新 JS 音源「${src.name}」" else "已导入 JS 音源「${src.name}」") + "：${known.joinToString(" / ")}")
        }
    }

    fun setSourceQuality(id: String, quality: String) {
        if (quality !in OnlineSource.JS_QUALITIES) return
        val updated = sources.value.map { if (it.id == id && it.type == OnlineSource.TYPE_JS) it.copy(quality = quality) else it }
        sources.value = updated
        store.saveSources(updated)
        _messages.tryEmit("已切换音质：$quality（下次解析播放地址生效）")
    }

    fun importPlaylistFromUrl(url: String, name: String = "") {
        val u = url.trim()
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            _messages.tryEmit("请输入 http(s) 开头的播放列表地址")
            return
        }
        viewModelScope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) { engine.fetchPlaylist(u) }
                val src = OnlineSource(
                    id = OnlineSource.newId(),
                    name = name.trim().ifBlank { "在线列表 · ${tracks.size} 首" },
                    description = "从链接导入的播放列表",
                    type = OnlineSource.TYPE_PLAYLIST,
                    tracks = tracks.map { it.copy(sourceId = "pending", sourceName = "") },
                    playlistUrl = u,
                    enabled = true
                )
                val fixed = src.copy(tracks = src.tracks.map { it.copy(sourceId = src.id, sourceName = src.name) })
                sources.value = sources.value + fixed
                store.saveSources(sources.value)
                onlineSourceId.value = fixed.id
                _messages.tryEmit("已导入播放列表：${tracks.size} 首")
            } catch (e: Exception) {
                _messages.tryEmit("导入失败：${e.message}")
            }
        }
    }

    fun importDirectUrl(url: String, title: String = "") {
        val u = url.trim()
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            _messages.tryEmit("请输入 http(s) 开头的音频地址")
            return
        }
        val name = title.trim().ifBlank { u.substringBefore('?').substringAfterLast('/').ifBlank { "在线音频" } }
        val srcId = OnlineSource.newId()
        val track = Track(
            id = "online:$srcId:direct",
            title = name,
            artist = "音频直链",
            uri = u,
            isOnline = true,
            sourceId = srcId,
            sourceName = "直链"
        )
        val src = OnlineSource(
            id = srcId,
            name = "直链 · " + name.take(12),
            description = "单条音频直链，可在搜索页直接播放",
            type = OnlineSource.TYPE_PLAYLIST,
            tracks = listOf(track),
            enabled = true
        )
        sources.value = sources.value + src
        store.saveSources(sources.value)
        fixOnlineSelection()
        _messages.tryEmit("已添加音频直链")
    }

    fun deleteSource(id: String) {
        sources.value = sources.value.filterNot { it.id == id }
        store.saveSources(sources.value)
        fixOnlineSelection()
    }

    fun setSourceEnabled(id: String, enabled: Boolean) {
        sources.value = sources.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        store.saveSources(sources.value)
        fixOnlineSelection()
    }

    fun restoreBuiltinSources() {
        val current = sources.value.toMutableList()
        var added = 0
        OnlineSource.builtIns.forEach { b ->
            if (current.none { it.id == b.id }) {
                current.add(b.copy(enabled = true))
                added++
            }
        }
        sources.value = current
        store.saveSources(current)
        fixOnlineSelection()
        _messages.tryEmit(if (added > 0) "已恢复 $added 个内置示例音源" else "内置示例音源都在")
    }

    private fun fixOnlineSelection() {
        val list = sources.value
        val cur = onlineSourceId.value
        if (list.none { it.id == cur && it.enabled }) {
            onlineSourceId.value = list.firstOrNull { it.enabled }?.id.orEmpty()
            onlineSearch.value = OnlineSearchState(sourceId = onlineSourceId.value)
        }
    }

    // =====================================================================
    // 音效
    // =====================================================================

    private fun applyEffectToEngine(s: EffectUiState) {
        DspController.update(s.current.copy(enabled = s.masterEnabled, presetId = s.presetId))
    }

    private fun setEffectState(newState: EffectUiState) {
        abBypass.value = false
        val applied = newState.current.copy(enabled = newState.masterEnabled, presetId = newState.presetId)
        val state = newState.copy(current = applied)
        effectState.value = state
        DspController.update(applied)
        store.saveEffectState(state)
    }

    /** A/B 对比：临时在原声与当前音效之间切换，不动已保存的音效设置。 */
    fun toggleAbBypass() {
        val s = effectState.value
        if (!s.masterEnabled) {
            _messages.tryEmit("先开启一个音效预设，再对比原声")
            return
        }
        val bypass = !abBypass.value
        abBypass.value = bypass
        DspController.update(s.current.copy(enabled = !bypass, presetId = s.presetId))
    }

    /** 手动重新挂载音效：把当前参数重新推给引擎并强制重建系数（排查“音效像没开”用）。 */
    fun forceReapplyEffects() {
        val s = effectState.value
        DspController.update(s.current.copy(enabled = s.masterEnabled, presetId = s.presetId))
        DspController.engine.requestReapply()
        _messages.tryEmit("已重新挂载音效：${if (s.masterEnabled) (Presets.soundById(s.presetId)?.name ?: "自定义") else "音效关闭"}")
    }

    /** 播放页音质/格式标签：优先按音源设置的品质，其次按实际文件/流地址后缀判断。 */
    fun qualityLabel(t: Track): String {
        fun extOf(s: String): String {
            val clean = s.substringBefore('?').substringBefore('#')
            val name = clean.substringAfterLast('/')
            return if (name.contains('.')) name.substringAfterLast('.').lowercase() else ""
        }
        val fmt = mapOf(
            "flac" to "FLAC 无损", "ape" to "APE 无损", "wav" to "WAV 无损",
            "dsf" to "DSF", "mp3" to "MP3", "m4a" to "M4A", "aac" to "AAC",
            "ogg" to "OGG", "opus" to "OPUS", "wma" to "WMA"
        )
        if (t.isOnline) {
            val src = sources.value.firstOrNull { it.id == t.sourceId }
            if (src != null && src.type == OnlineSource.TYPE_JS) {
                when (src.quality.lowercase()) {
                    "flac" -> return "FLAC 无损"
                    "320k" -> return "320K"
                    "128k" -> return "128K"
                }
            }
            fmt[extOf(t.uri)]?.let { return it }
            return when (t.sourceId) {
                "builtin_itunes" -> "AAC 256K"
                "builtin_audius" -> "MP3 在线"
                "builtin_ccmixter" -> "MP3 在线"
                "builtin_radio" -> "电台 MP3"
                else -> "在线音源"
            }
        }
        return fmt[extOf(t.path.ifBlank { t.uri })] ?: "本地音频"
    }

    private fun matchEqPreset(gains: List<Float>): String =
        Presets.eqPresets.firstOrNull { p -> p.gains.size == gains.size && p.gains.zip(gains).all { (a, b) -> abs(a - b) < 0.06f } }?.id ?: Presets.ID_CUSTOM

    fun selectSoundPreset(id: String) {
        val preset = Presets.soundById(id) ?: return
        val s = effectState.value
        val params = preset.params.copy(enabled = true, presetId = id)
        setEffectState(
            s.copy(
                masterEnabled = true,
                presetId = id,
                current = params,
                eqPresetId = matchEqPreset(params.eqGains)
            )
        )
        _messages.tryEmit("音效已切换：${preset.name}")
    }

    fun selectCustomPreset() {
        val s = effectState.value
        val p = s.custom.copy(enabled = true, presetId = Presets.ID_CUSTOM)
        setEffectState(
            s.copy(
                masterEnabled = true,
                presetId = Presets.ID_CUSTOM,
                current = p,
                eqPresetId = matchEqPreset(p.eqGains)
            )
        )
    }

    fun setMasterEnabled(on: Boolean) {
        val s = effectState.value
        if (on) {
            when {
                s.presetId == Presets.ID_FLAT -> selectSoundPreset("smart")
                s.presetId == Presets.ID_CUSTOM -> {
                    val p = s.custom.copy(enabled = true, presetId = Presets.ID_CUSTOM)
                    setEffectState(s.copy(masterEnabled = true, current = p))
                }
                else -> setEffectState(s.copy(masterEnabled = true, current = s.current.copy(enabled = true)))
            }
        } else {
            setEffectState(s.copy(masterEnabled = false, current = s.current.copy(enabled = false)))
        }
    }

    private fun updateCustom(transform: (EffectParams) -> EffectParams) {
        val s = effectState.value
        val base = if (s.presetId == Presets.ID_CUSTOM) s.custom else {
            val b = s.current.copy(presetId = Presets.ID_CUSTOM, enabled = true)
            if (s.presetId == Presets.ID_FLAT) b.copy(eqGains = EffectParams.ZERO_EQ) else b
        }
        val updated = transform(base).copy(presetId = Presets.ID_CUSTOM, enabled = true)
        setEffectState(
            s.copy(
                masterEnabled = true,
                presetId = Presets.ID_CUSTOM,
                custom = updated,
                current = updated,
                eqPresetId = matchEqPreset(updated.eqGains)
            )
        )
    }

    fun setEqBand(index: Int, db: Float) {
        if (index !in 0 until EffectParams.EQ_BAND_COUNT) return
        val v = ((db.coerceIn(-10f, 10f)) * 2f).roundToInt() / 2f
        updateCustom { p ->
            p.copy(eqGains = p.eqGains.toMutableList().also { it[index] = v })
        }
    }

    fun applyEqPreset(id: String) {
        val eq = Presets.eqById(id) ?: return
        updateCustom { it.copy(eqGains = eq.gains) }
    }

    fun resetEq() = applyEqPreset("flat")

    fun setBassBoost(v: Float) = updateCustom { it.copy(bassBoost = v) }
    fun setClarity(v: Float) = updateCustom { it.copy(clarity = v) }
    fun setWidth(v: Float) = updateCustom { it.copy(width = v) }
    fun setSurround(v: Float) = updateCustom { it.copy(surround = v) }
    fun setReverb(v: Float) = updateCustom { it.copy(reverb = v) }
    fun setReverbSize(v: Float) = updateCustom { it.copy(reverbSize = v) }
    fun setReverbDamp(v: Float) = updateCustom { it.copy(reverbDamp = v) }
    fun setCompressor(v: Float) = updateCustom { it.copy(compressor = v) }
    fun setLoudness(v: Float) = updateCustom { it.copy(loudness = v) }
    fun setWarmth(v: Float) = updateCustom { it.copy(warmth = v) }
    fun setGainDb(v: Float) = updateCustom { it.copy(gainDb = v.coerceIn(-6f, 6f)) }

    fun resetEffects() {
        val s = EffectUiState()
        effectState.value = s
        DspController.update(s.current.copy(enabled = false))
        store.saveEffectState(s)
    }

    // =====================================================================
    // 主题与其他
    // =====================================================================

    fun setTheme(mode: String) {
        themeMode.value = mode
        store.saveTheme(mode)
    }

    fun currentEffectLabel(): String {
        val s = effectState.value
        if (!s.masterEnabled) return "音效已关闭"
        return when (s.presetId) {
            Presets.ID_CUSTOM -> "自定义音效"
            Presets.ID_FLAT -> "原声"
            else -> Presets.soundById(s.presetId)?.name ?: "原声"
        }
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { persistQueue() }
        runCatching { controller?.removeListener(controllerListener) }
        runCatching { controller?.release() }
        controller = null
        controllerFuture = null
    }

    // =====================================================================
    // 首页歌单排行榜
    // =====================================================================

    /** 榜单使用的音源：优先固定音源（星海），其次当前选中/第一个可用音源。 */
    private fun chartSource(): OnlineSource? {
        val list = sources.value
        return list.firstOrNull { it.type == OnlineSource.TYPE_JS && it.scriptUrl == OnlineSource.PINNED_JS_URL && it.enabled && it.script.isNotBlank() }
            ?: list.firstOrNull { it.id == onlineSourceId.value && it.enabled }
            ?: list.firstOrNull { it.enabled }
    }

    fun openChart(spec: ChartSpec) {
        chartState.value = ChartState(spec = spec, open = true, loading = true)
        chartJob?.cancel()
        chartJob = viewModelScope.launch {
            val src = chartSource()
            if (src == null) {
                chartState.value = chartState.value.copy(loading = false, error = "请先在「音源」页启用一个在线音源")
                return@launch
            }
            try {
                val res = withContext(Dispatchers.IO) {
                    if (src.type == OnlineSource.TYPE_JS) searchJs(src, spec.keyword) else engine.search(src, spec.keyword)
                }
                if (chartState.value.spec?.id != spec.id) return@launch
                chartState.value = chartState.value.copy(loading = false, tracks = res.take(60), error = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (chartState.value.spec?.id != spec.id) return@launch
                chartState.value = chartState.value.copy(loading = false, error = e.message ?: "榜单加载失败")
            }
        }
    }

    fun closeChart() {
        chartJob?.cancel()
        chartState.value = ChartState()
    }

    fun playChart(index: Int) {
        val st = chartState.value
        val t = st.tracks.getOrNull(index) ?: return
        playOnlineResults(st.tracks, index, t.sourceId)
    }

    fun playChartAll() {
        val st = chartState.value
        if (st.tracks.isEmpty()) return
        playOnlineResults(st.tracks, 0, st.tracks.first().sourceId)
    }

    // =====================================================================
    // 固定音源（星海）
    // =====================================================================

    /** 启动时保证固定音源存在且可用：缺失则自动下载脚本导入，脚本为空则重新拉取。 */
    private fun ensurePinnedSource() {
        // 未配置内置音源（开源构建默认如此）时不做任何事
        if (OnlineSource.PINNED_JS_URL.isBlank()) return
        val existing = sources.value.firstOrNull {
            it.type == OnlineSource.TYPE_JS && it.scriptUrl == OnlineSource.PINNED_JS_URL
        }
        if (existing != null && existing.script.isNotBlank() && existing.enabled) {
            // 星海作为默认音源；首次升级时把音质默认切到 FLAC（用户之后手动改过就不再覆盖）
            if (!store.isPinnedQualityMigrated()) {
                store.markPinnedQualityMigrated()
                if (existing.quality != OnlineSource.PINNED_DEFAULT_QUALITY) {
                    val updated = sources.value.map {
                        if (it.id == existing.id) it.copy(quality = OnlineSource.PINNED_DEFAULT_QUALITY) else it
                    }
                    sources.value = updated
                    store.saveSources(updated)
                }
            }
            if (onlineSourceId.value.isBlank() || sources.value.none { it.id == onlineSourceId.value && it.enabled }) {
                onlineSourceId.value = existing.id
                store.saveActiveSourceId(existing.id)
            }
            return
        }
        viewModelScope.launch {
            _messages.tryEmit("正在安装固定音源「${OnlineSource.PINNED_JS_NAME}」…")
            val text = runCatching {
                withContext(Dispatchers.IO) {
                    engine.execute(
                        OnlineSource.PINNED_JS_URL,
                        "GET",
                        mapOf("Accept" to "application/javascript, text/javascript, */*"),
                        ""
                    )
                }
            }.getOrNull()
            if (text.isNullOrBlank()) {
                _messages.tryEmit("固定音源下载失败，请检查网络后重试")
                return@launch
            }
            importJsSourceFromText(text, OnlineSource.PINNED_JS_URL)
        }
    }

    /** 手动重新获取固定音源脚本（脚本失效时用）。 */
    fun refreshPinnedSource() {
        val existing = sources.value.firstOrNull { it.scriptUrl == OnlineSource.PINNED_JS_URL }
        if (existing != null) {
            val updated = sources.value.filterNot { it.id == existing.id }
            sources.value = updated
            store.saveSources(updated)
        }
        ensurePinnedSource()
    }
}
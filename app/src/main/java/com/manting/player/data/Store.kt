package com.manting.player.data

import android.content.Context
import com.manting.player.dsp.EffectParams
import com.manting.player.dsp.Presets
import com.manting.player.online.OnlineSource
import org.json.JSONArray
import org.json.JSONObject

/** 音效页的完整状态（持久化保存）。 */
data class EffectUiState(
    val masterEnabled: Boolean = false,
    val presetId: String = Presets.ID_FLAT,
    val eqPresetId: String = "flat",
    val custom: EffectParams = Presets.customDefaultParams,
    /** 最近一次应用于引擎的完整参数（enabled 与 masterEnabled 同步）。 */
    val current: EffectParams = EffectParams()
) {
    /** 当前选中的音效卡片 id：没有选任何预设时为 "flat"。 */
    val activePresetId: String get() = if (masterEnabled) presetId else Presets.ID_FLAT
}

data class QueueState(
    val tracks: List<Track> = emptyList(),
    val index: Int = 0,
    val positionMs: Long = 0L
)

data class AppSettings(
    val themeMode: String = "system" // system / dark / light
)

/** 基于 SharedPreferences 的轻量持久化（全部为小体量 JSON，不引入数据库依赖）。 */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("manting_store", Context.MODE_PRIVATE)

    // ---------------- 收藏 / 最近播放 / 队列 ----------------

    fun loadFavorites(): List<Track> = parseTrackArray(prefs.getString(KEY_FAVORITES, null))

    fun saveFavorites(list: List<Track>) = prefs.edit().putString(KEY_FAVORITES, trackArrayToJson(list).toString()).apply()

    fun loadRecent(): List<Track> = parseTrackArray(prefs.getString(KEY_RECENT, null))

    // ---------------- 自建歌单 ----------------

    fun loadPlaylists(): List<Playlist> {
        val raw = prefs.getString(KEY_PLAYLISTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { Playlist.fromJson(it) } }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun savePlaylists(list: List<Playlist>) {
        val arr = JSONArray().apply { list.forEach { put(it.toJson()) } }
        prefs.edit().putString(KEY_PLAYLISTS, arr.toString()).apply()
    }

    // ---------------- 歌词缓存 ----------------

    fun loadLyricCache(trackId: String): String? =
        prefs.getString(KEY_LYRIC_CACHE + trackId, null)

    fun saveLyricCache(trackId: String, text: String) {
        if (trackId.isBlank() || text.isBlank()) return
        prefs.edit().putString(KEY_LYRIC_CACHE + trackId, text.take(60_000)).apply()
    }

    /** 最近播放的时间戳：id -> 毫秒时间。用来显示“刚刚 / 3 分钟前 / 昨天”。 */
    fun loadRecentTimes(): Map<String, Long> {
        val raw = prefs.getString(KEY_RECENT_TIMES, null) ?: return emptyMap()
        return try {
            val o = JSONObject(raw)
            val map = HashMap<String, Long>()
            o.keys().forEach { k -> map[k] = o.optLong(k, 0L) }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveRecentTimes(map: Map<String, Long>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString(KEY_RECENT_TIMES, o.toString()).apply()
    }

    fun saveRecent(list: List<Track>) = prefs.edit().putString(KEY_RECENT, trackArrayToJson(list).toString()).apply()

    fun loadQueueState(): QueueState {
        val raw = prefs.getString(KEY_QUEUE, null) ?: return QueueState()
        return try {
            val o = JSONObject(raw)
            QueueState(
                tracks = parseTrackArray(o.optJSONArray("tracks")?.toString()),
                index = o.optInt("index", 0),
                positionMs = o.optLong("positionMs", 0L)
            )
        } catch (_: Exception) { QueueState() }
    }

    fun saveQueueState(state: QueueState) {
        if (state.tracks.isEmpty()) {
            prefs.edit().remove(KEY_QUEUE).apply()
            return
        }
        try {
            val o = JSONObject()
                .put("tracks", trackArrayToJson(state.tracks))
                .put("index", state.index)
                .put("positionMs", state.positionMs)
            prefs.edit().putString(KEY_QUEUE, o.toString()).apply()
        } catch (_: Exception) {}
    }

    // ---------------- 在线音源 ----------------

    /** 首次启动（无记录）时返回内置示例音源；用户删空后返回空列表。 */
    fun loadSources(): List<OnlineSource> {
        val raw = prefs.getString(KEY_SOURCES, null) ?: return defaultSources()
        return OnlineSource.fromListJson(raw)
    }

    fun saveSources(list: List<OnlineSource>) {
        prefs.edit().putString(KEY_SOURCES, OnlineSource.listToJson(list)).apply()
    }

    private fun defaultSources(): List<OnlineSource> = OnlineSource.builtIns.map { it.copy(enabled = true) }

    // ---------------- 音效 ----------------

    /** 是否保存过音效状态（区分“全新安装”与“用户主动关掉音效”）。 */
    fun hasEffectState(): Boolean = prefs.contains(KEY_EFFECT)

    fun loadEffectState(): EffectUiState {
        val raw = prefs.getString(KEY_EFFECT, null) ?: return EffectUiState()
        return try {
            val o = JSONObject(raw)
            val custom = o.optJSONObject("custom")?.let { effectParamsFromJson(it) } ?: Presets.customDefaultParams
            val current = o.optJSONObject("current")?.let { effectParamsFromJson(it) } ?: EffectParams()
            EffectUiState(
                masterEnabled = o.optBoolean("masterEnabled", false),
                presetId = o.optString("presetId", Presets.ID_FLAT),
                eqPresetId = o.optString("eqPresetId", "flat"),
                custom = custom,
                current = current
            )
        } catch (_: Exception) { EffectUiState() }
    }

    fun saveEffectState(s: EffectUiState) {
        try {
            val o = JSONObject()
                .put("masterEnabled", s.masterEnabled)
                .put("presetId", s.presetId)
                .put("eqPresetId", s.eqPresetId)
                .put("custom", effectParamsToJson(s.custom))
                .put("current", effectParamsToJson(s.current))
            prefs.edit().putString(KEY_EFFECT, o.toString()).apply()
        } catch (_: Exception) {}
    }

    // ---------------- 设置 ----------------

    fun loadActiveSourceId(): String = prefs.getString(KEY_ACTIVE_SOURCE, "") ?: ""

    fun saveActiveSourceId(id: String) = prefs.edit().putString(KEY_ACTIVE_SOURCE, id).apply()

    fun isPinnedQualityMigrated(): Boolean = prefs.getBoolean(KEY_PINNED_QUALITY_MIGRATED, false)

    fun markPinnedQualityMigrated() = prefs.edit().putBoolean(KEY_PINNED_QUALITY_MIGRATED, true).apply()

    fun loadSettings(): AppSettings = AppSettings(themeMode = prefs.getString(KEY_THEME, "system") ?: "system")

    fun saveTheme(mode: String) = prefs.edit().putString(KEY_THEME, mode).apply()

    // ---------------- 序列化辅助 ----------------

    private fun parseTrackArray(raw: String?): List<Track> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { Track.fromJson(it) } }
        } catch (_: Exception) { emptyList() }
    }

    private fun trackArrayToJson(list: List<Track>): JSONArray =
        JSONArray().apply { list.forEach { put(it.toJson()) } }

    companion object {
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_RECENT = "recent"
        private const val KEY_RECENT_TIMES = "recent_times"
        private const val KEY_PLAYLISTS = "playlists"
        private const val KEY_LYRIC_CACHE = "lyric_"
        private const val KEY_QUEUE = "queue"
        private const val KEY_SOURCES = "sources"
        private const val KEY_EFFECT = "effect"
        private const val KEY_THEME = "theme"
    private const val KEY_ACTIVE_SOURCE = "active_online_source"
    private const val KEY_PINNED_QUALITY_MIGRATED = "pinned_quality_migrated"

        fun effectParamsToJson(p: EffectParams): JSONObject = JSONObject().apply {
            put("enabled", p.enabled)
            put("presetId", p.presetId)
            put("eqGains", JSONArray().apply { p.eqGains.forEach { put(it.toDouble()) } })
            put("bassBoost", p.bassBoost.toDouble())
            put("clarity", p.clarity.toDouble())
            put("width", p.width.toDouble())
            put("surround", p.surround.toDouble())
            put("reverb", p.reverb.toDouble())
            put("reverbSize", p.reverbSize.toDouble())
            put("reverbDamp", p.reverbDamp.toDouble())
            put("compressor", p.compressor.toDouble())
            put("loudness", p.loudness.toDouble())
            put("warmth", p.warmth.toDouble())
            put("gainDb", p.gainDb.toDouble())
        }

        fun effectParamsFromJson(o: JSONObject): EffectParams {
            val gainsArr = o.optJSONArray("eqGains")
            val gains = List(EffectParams.EQ_BAND_COUNT) { i -> gainsArr?.optDouble(i, 0.0)?.toFloat() ?: 0f }
            return EffectParams(
                enabled = o.optBoolean("enabled", false),
                presetId = o.optString("presetId", Presets.ID_FLAT),
                eqGains = gains,
                bassBoost = o.optDouble("bassBoost", 0.0).toFloat(),
                clarity = o.optDouble("clarity", 0.0).toFloat(),
                width = o.optDouble("width", 0.0).toFloat(),
                surround = o.optDouble("surround", 0.0).toFloat(),
                reverb = o.optDouble("reverb", 0.0).toFloat(),
                reverbSize = o.optDouble("reverbSize", 0.6).toFloat(),
                reverbDamp = o.optDouble("reverbDamp", 0.45).toFloat(),
                compressor = o.optDouble("compressor", 0.0).toFloat(),
                loudness = o.optDouble("loudness", 0.0).toFloat(),
                warmth = o.optDouble("warmth", 0.0).toFloat(),
                gainDb = o.optDouble("gainDb", 0.0).toFloat()
            )
        }
    }
}
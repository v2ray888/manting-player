package com.manting.player.data

import org.json.JSONArray
import org.json.JSONObject

/** 用户自建歌单（本地/在线歌曲都能放进来）。 */
data class Playlist(
    val id: String,
    val name: String,
    val tracks: List<Track> = emptyList(),
    val createdAt: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("createdAt", createdAt)
        put("tracks", JSONArray().apply { tracks.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(o: JSONObject): Playlist? {
            val id = o.optString("id").ifBlank { return null }
            val arr = o.optJSONArray("tracks")
            val tracks = ArrayList<Track>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { tracks.add(Track.fromJson(it)) }
                }
            }
            return Playlist(
                id = id,
                name = o.optString("name").ifBlank { "未命名歌单" },
                tracks = tracks,
                createdAt = o.optLong("createdAt", 0L)
            )
        }
    }
}
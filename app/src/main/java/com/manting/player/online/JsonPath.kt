package com.manting.player.online

import org.json.JSONArray
import org.json.JSONObject

/**
 * 轻量 JSON 路径解析器，用于声明式在线音源模板的字段映射。
 * 支持：a.b.c、a.b[0].c、a.0.c、$ 根、带连字符/下划线的键，如 results、data.list、artwork.480x480。
 */
object JsonPath {

    fun resolve(root: Any?, path: String): Any? {
        if (root == null) return null
        var p = path.trim()
        if (p.isEmpty() || p == "$" || p == "@") return root
        if (p.startsWith("$.")) p = p.substring(2)
        else if (p.startsWith("$")) p = p.substring(1)
        if (p.isEmpty()) return root

        var current: Any? = root
        for (rawSeg in p.split('.')) {
            if (current == null) return null
            var seg = rawSeg
            // 去掉空段（例如 a..b 或首尾的点）
            if (seg.isEmpty()) continue
            // 处理形如 key[0][1] 的段
            val bracket = seg.indexOf('[')
            val keys: List<String>
            if (bracket >= 0) {
                val head = seg.substring(0, bracket)
                keys = buildList {
                    if (head.isNotEmpty()) add(head)
                    var i = bracket
                    while (i < seg.length) {
                        val close = seg.indexOf(']', i)
                        if (close < 0) break
                        add(seg.substring(i + 1, close))
                        i = close + 1
                        while (i < seg.length && seg[i] != '[') i++
                    }
                }
            } else {
                keys = listOf(seg)
            }
            for (key in keys) {
                current = step(current, key) ?: return null
            }
        }
        return current
    }

    private fun step(node: Any?, key: String): Any? {
        return when (node) {
            is JSONObject -> if (node.has(key)) node.opt(key) else null
            is JSONArray -> {
                val idx = key.toIntOrNull()
                if (idx != null) {
                    val real = if (idx < 0) node.length() + idx else idx
                    if (real in 0 until node.length()) node.opt(real) else null
                } else null
            }
            is Map<*, *> -> if (node.containsKey(key)) node[key] else {
                val idx = key.toIntOrNull()
                if (idx != null && node.containsKey(idx)) node[idx] else null
            }
            is List<*> -> {
                val idx = key.toIntOrNull()
                if (idx != null && idx in node.indices) node[idx] else null
            }
            else -> null
        }
    }

    fun resolveString(root: Any?, path: String): String? {
        if (path.isBlank()) return null
        val v = resolve(root, path) ?: return null
        return when (v) {
            is JSONObject, is JSONArray -> v.toString()
            JSONObject.NULL -> null
            else -> v.toString()
        }
    }

    fun resolveLong(root: Any?, path: String): Long? {
        val v = resolve(root, path) ?: return null
        return when (v) {
            is Number -> v.toLong()
            is String -> v.trim().toDoubleOrNull()?.toLong() ?: v.trim().toLongOrNull()
            else -> null
        }
    }
}
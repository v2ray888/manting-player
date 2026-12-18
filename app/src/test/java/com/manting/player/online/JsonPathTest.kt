package com.manting.player.online

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonPathTest {

    private val root = JSONObject(
        """
        {
          "data": {
            "list": [
              {"id": "a1", "name": "第一首", "artwork": {"480x480": "http://img/1.jpg"}, "duration": 215, "score": 9.5},
              {"id": "a2", "name": "第二首", "artwork": {"480x480": "http://img/2.jpg"}, "duration": "183"}
            ],
            "nested": {"deep": {"value": 42}}
          },
          "results": [{"trackName": "Song"}],
          "flag": true
        }
        """.trimIndent()
    )

    @Test
    fun resolvesNestedObjectsAndArrays() {
        assertEquals("第一首", JsonPath.resolveString(root, "data.list[0].name"))
        assertEquals("第二首", JsonPath.resolveString(root, "data.list[1].name"))
        assertEquals("http://img/2.jpg", JsonPath.resolveString(root, "data.list[1].artwork.480x480"))
        assertEquals("Song", JsonPath.resolveString(root, "results[0].trackName"))
        assertEquals(42L, JsonPath.resolveLong(root, "data.nested.deep.value"))
        assertEquals(215L, JsonPath.resolveLong(root, "data.list[0].duration"))
        assertEquals(183L, JsonPath.resolveLong(root, "data.list[1].duration"))
        assertEquals(9L, JsonPath.resolveLong(root, "data.list[0].score"))
    }

    @Test
    fun supportsDollarPrefixAndBracketChains() {
        assertEquals("第一首", JsonPath.resolveString(root, "$.data.list[0].name"))
        val single = JSONObject("""{"list": [{"name": "唯一"}]}""")
        assertEquals("唯一", JsonPath.resolveString(single, "list[0].name"))
        // 连续方括号
        val arr = JSONObject("""{"m": [[10, 20], [30, 40]]}""")
        assertEquals(40L, JsonPath.resolveLong(arr, "m[1][1]"))
        // 数组用点 + 数字索引
        assertEquals("第二首", JsonPath.resolveString(root, "data.list.1.name"))
    }

    @Test
    fun rootPathsReturnWholeDocument() {
        assertEquals(root, JsonPath.resolve(root, ""))
        assertEquals(root, JsonPath.resolve(root, "$"))
        assertEquals(root, JsonPath.resolve(root, "@"))
    }

    @Test
    fun missingOrInvalidPathsReturnNull() {
        assertNull(JsonPath.resolve(root, "data.missing.field"))
        assertNull(JsonPath.resolveString(root, "data.list[9].name"))
        assertNull(JsonPath.resolveString(root, "data.list[-99].name"))
        assertNull(JsonPath.resolve(root, "data.list[abc]"))
        assertNull(JsonPath.resolve(root, "results[0].notThere"))
        assertNull(JsonPath.resolve(null, "anything"))
        assertNull(JsonPath.resolveString(root, ""))
        assertNull(JsonPath.resolveLong(root, "flag"))
    }

    @Test
    fun negativeIndexCountsFromEnd() {
        assertEquals("第二首", JsonPath.resolveString(root, "data.list[-1].name"))
    }

    @Test
    fun resolveStringSerializesContainers() {
        val list = JsonPath.resolveString(root, "data.list")
        assertTrue(list != null && list.contains("第一首"))
    }

    @Test
    fun worksWithPlainKotlinMapsAndLists() {
        val map = mapOf("a" to mapOf("b" to listOf(mapOf("c" to "ok"))))
        assertEquals("ok", JsonPath.resolveString(map, "a.b[0].c"))
        assertNull(JsonPath.resolveString(map, "a.b[1].c"))
    }
}
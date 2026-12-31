package com.example.myapplication.glb

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class LabelSpec(
    val nodeName: String,
    val text: String,
)

/**
 * Reads extras.prop labels from the JSON chunk at the start of a GLB file.
 * Only the label text comes from extras.prop; the 3D library supplies the node pose.
 */
object GlbLabelParser {
    private const val GLB_MAGIC = 0x46546C67
    private const val JSON_CHUNK = 0x4E4F534A

    fun parse(bytes: ByteArray): List<LabelSpec> {
        if (bytes.size < 20) return emptyList()
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buffer.int != GLB_MAGIC) return emptyList()
        buffer.int // version
        buffer.int // total length
        val chunkLength = buffer.int
        val chunkType = buffer.int
        if (chunkType != JSON_CHUNK || chunkLength <= 0 || 20 + chunkLength > bytes.size) {
            return emptyList()
        }
        val json = String(bytes, 20, chunkLength, Charsets.UTF_8).trim { it <= ' ' || it == '\u0000' }
        return parseNodes(JSONObject(json).optJSONArray("nodes"))
    }

    private fun parseNodes(nodes: JSONArray?): List<LabelSpec> {
        if (nodes == null) return emptyList()
        val labels = ArrayList<LabelSpec>()
        for (i in 0 until nodes.length()) {
            val node = nodes.optJSONObject(i) ?: continue
            val extras = node.optJSONObject("extras") ?: continue
            val text = extras.optString("prop", "").trim()
            if (text.isEmpty()) continue
            val name = node.optString("name", "").ifBlank { "node_$i" }
            labels += LabelSpec(nodeName = name, text = text)
        }
        return labels
    }
}

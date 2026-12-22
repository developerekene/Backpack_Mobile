package com.example.core.offline

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class OfflineArticleItem(
    val id: String,
    val type: String, // "journal" | "course"
    val title: String,
    val subtitle: String,
    val body: String,
    val savedAtMs: Long
)

/**
 * Device-local offline reading cache for Journal articles and Course notes.
 * Completely client-side (SharedPreferences JSON) — zero backend modifications.
 */
object OfflineReadingCache {
    private const val PREFS_NAME = "backpack_offline_reading_v1"
    private const val KEY_ITEMS = "cached_items_json"
    private const val MAX_ITEMS = 40

    fun getAll(context: Context): List<OfflineArticleItem> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isBlank()) continue
                    add(
                        OfflineArticleItem(
                            id = id,
                            type = obj.optString("type", "journal"),
                            title = obj.optString("title"),
                            subtitle = obj.optString("subtitle"),
                            body = obj.optString("body"),
                            savedAtMs = obj.optLong("savedAtMs", 0L)
                        )
                    )
                }
            }.sortedByDescending { it.savedAtMs }
        }.getOrDefault(emptyList())
    }

    fun saveItem(context: Context, item: OfflineArticleItem) {
        val existing = getAll(context).filterNot { it.id == item.id && it.type == item.type }
        val updated = (listOf(item.copy(savedAtMs = System.currentTimeMillis())) + existing).take(MAX_ITEMS)
        persist(context, updated)
    }

    fun removeItem(context: Context, id: String, type: String) {
        val updated = getAll(context).filterNot { it.id == id && it.type == type }
        persist(context, updated)
    }

    fun isSaved(context: Context, id: String, type: String): Boolean {
        return getAll(context).any { it.id == id && it.type == type }
    }

    private fun persist(context: Context, items: List<OfflineArticleItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("type", item.type)
                    put("title", item.title)
                    put("subtitle", item.subtitle)
                    put("body", item.body)
                    put("savedAtMs", item.savedAtMs)
                }
            )
        }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
    }
}

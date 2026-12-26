package com.example.ui.courses

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CourseFaqDraft(
    val id: String = "faq_${UUID.randomUUID().toString().take(8)}",
    val question: String = "",
    val answer: String = ""
)

data class CourseLectureDraft(
    val id: String = "lec_${UUID.randomUUID().toString().take(8)}",
    val title: String = "",
    val type: String = "text", // "text" | "video" | "document" | "link" | "embed"
    val content: String = "",
    val url: String = "",
    val videoUrl: String = "",
    val documentUrl: String = "",
    val embedUrl: String = "",
    val duration: String = ""
)

data class CourseSectionDraft(
    val id: String = "sec_${UUID.randomUUID().toString().take(8)}",
    val title: String = "Section 1",
    val items: List<CourseLectureDraft> = listOf(CourseLectureDraft(title = "Lesson 1"))
)

data class CourseModuleDraft(
    val id: String = "mod_${UUID.randomUUID().toString().take(8)}",
    val title: String = "",
    val description: String = "",
    val sections: List<CourseSectionDraft> = listOf(CourseSectionDraft())
)

data class CourseCreationPayload(
    val targetOrgUid: String,
    val orgId: String,
    val title: String,
    val subtitle: String = "",
    val whyItMatters: String = "",
    val description: String,
    val category: String = "General",
    val coverImageUrl: String = "",
    val fundingModel: String = "direct_tuition", // "direct_tuition" | "donations_sponsorships"
    val price: Double = 0.0,
    val tuitionCostPerStudent: Double = 0.0,
    val currency: String = "NGN",
    val allowPayInFull: Boolean = true,
    val allowInstallments: Boolean = true,
    val installmentInterval: String = "monthly", // "weekly" | "monthly" | "custom"
    val customMilestonesText: String = "",
    val pacing: String = "blended", // "self-paced" | "live-online" | "blended"
    val durationWeeks: String = "8 Weeks",
    val timeCommitment: String = "",
    val totalHours: String = "",
    val language: String = "English",
    val subtitles: List<String> = emptyList(),
    val accessDuration: String = "Lifetime Access",
    val studentRemovalOnGraduation: Boolean = false,
    val qualificationTitle: String = "",
    val qualificationType: String = "certificate",
    val certificationDetails: String = "",
    val refundPolicy: String = "",
    val instructorId: String? = null,
    val instructorName: String = "",
    val instructorTitle: String = "",
    val instructorBio: String = "",
    val learningObjectives: List<String> = emptyList(),
    val prerequisites: List<String> = emptyList(),
    val requiredDocuments: List<String> = emptyList(),
    val faqs: List<CourseFaqDraft> = emptyList(),
    val admissionStatus: String = "open", // "open" | "closed"
    val sessionName: String = "",
    val applicationDeadline: String = "",
    val examAttendanceGateEnabled: Boolean = false,
    val minAttendanceForExamPercent: Int = 75,
    val modules: List<CourseModuleDraft> = emptyList()
)

data class ScopedCourseDraftSummary(
    val draftId: String,
    val title: String,
    val updatedAt: Long,
    val data: JSONObject
)

/**
 * Multi-draft local storage scoped per user and sponsoring organization,
 * matching Web `src/lib/courseDrafts.ts`.
 */
object ScopedCourseDraftStore {
    private const val PREFS_NAME = "bp_course_drafts_v2"

    private fun scopePrefix(userId: String, orgScope: String): String {
        val u = userId.ifBlank { "anon" }
        val o = orgScope.ifBlank { "default" }
        return "draft_${u}_${o}__"
    }

    fun createFreshDraftId(): String =
        "d_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"

    fun listDrafts(context: Context, userId: String, orgScope: String): List<ScopedCourseDraftSummary> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefix = scopePrefix(userId, orgScope)
        return prefs.all.entries.mapNotNull { (key, value) ->
            if (!key.startsWith(prefix)) return@mapNotNull null
            val raw = value as? String ?: return@mapNotNull null
            val draftId = key.removePrefix(prefix)
            runCatching {
                val obj = JSONObject(raw)
                ScopedCourseDraftSummary(
                    draftId = draftId,
                    title = obj.optString("title").trim().ifBlank { "Untitled Course Draft" },
                    updatedAt = obj.optLong("updatedAt", 0L),
                    data = obj
                )
            }.getOrNull()
        }.sortedByDescending { it.updatedAt }
    }

    fun saveDraft(context: Context, userId: String, orgScope: String, draftId: String, payload: JSONObject) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        payload.put("updatedAt", System.currentTimeMillis())
        prefs.edit().putString("${scopePrefix(userId, orgScope)}$draftId", payload.toString()).apply()
    }

    fun deleteDraft(context: Context, userId: String, orgScope: String, draftId: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove("${scopePrefix(userId, orgScope)}$draftId").apply()
    }

    fun modulesToJsonArray(modules: List<CourseModuleDraft>): JSONArray {
        val arr = JSONArray()
        modules.forEach { mod ->
            val sectionsArr = JSONArray()
            mod.sections.forEach { sec ->
                val itemsArr = JSONArray()
                sec.items.forEach { item ->
                    itemsArr.put(JSONObject().apply {
                        put("id", item.id)
                        put("title", item.title)
                        put("type", item.type)
                        put("content", item.content)
                        put("url", item.url)
                        put("videoUrl", item.videoUrl)
                        put("documentUrl", item.documentUrl)
                        put("embedUrl", item.embedUrl)
                        put("duration", item.duration)
                    })
                }
                sectionsArr.put(JSONObject().apply {
                    put("id", sec.id)
                    put("title", sec.title)
                    put("items", itemsArr)
                })
            }
            arr.put(JSONObject().apply {
                put("id", mod.id)
                put("title", mod.title)
                put("description", mod.description)
                put("sections", sectionsArr)
            })
        }
        return arr
    }

    fun parseModules(arr: JSONArray?): List<CourseModuleDraft> {
        if (arr == null) return emptyList()
        val out = mutableListOf<CourseModuleDraft>()
        for (i in 0 until arr.length()) {
            val mObj = arr.optJSONObject(i) ?: continue
            val secArr = mObj.optJSONArray("sections")
            val sections = mutableListOf<CourseSectionDraft>()
            if (secArr != null) {
                for (j in 0 until secArr.length()) {
                    val sObj = secArr.optJSONObject(j) ?: continue
                    val itemsArr = sObj.optJSONArray("items")
                    val items = mutableListOf<CourseLectureDraft>()
                    if (itemsArr != null) {
                        for (k in 0 until itemsArr.length()) {
                            val lObj = itemsArr.optJSONObject(k) ?: continue
                            items.add(
                                CourseLectureDraft(
                                    id = lObj.optString("id").ifBlank { "lec_${UUID.randomUUID().toString().take(8)}" },
                                    title = lObj.optString("title"),
                                    type = lObj.optString("type", "text").ifBlank { "text" },
                                    content = lObj.optString("content"),
                                    url = lObj.optString("url"),
                                    videoUrl = lObj.optString("videoUrl"),
                                    documentUrl = lObj.optString("documentUrl"),
                                    embedUrl = lObj.optString("embedUrl"),
                                    duration = lObj.optString("duration")
                                )
                            )
                        }
                    }
                    sections.add(
                        CourseSectionDraft(
                            id = sObj.optString("id").ifBlank { "sec_${UUID.randomUUID().toString().take(8)}" },
                            title = sObj.optString("title", "Section ${j + 1}"),
                            items = items
                        )
                    )
                }
            }
            out.add(
                CourseModuleDraft(
                    id = mObj.optString("id").ifBlank { "mod_${UUID.randomUUID().toString().take(8)}" },
                    title = mObj.optString("title"),
                    description = mObj.optString("description"),
                    sections = if (sections.isNotEmpty()) sections else listOf(CourseSectionDraft())
                )
            )
        }
        return out
    }

    fun faqsToJsonArray(faqs: List<CourseFaqDraft>): JSONArray {
        val arr = JSONArray()
        faqs.forEach { faq ->
            arr.put(JSONObject().apply {
                put("id", faq.id)
                put("question", faq.question)
                put("answer", faq.answer)
            })
        }
        return arr
    }

    fun parseFaqs(arr: JSONArray?): List<CourseFaqDraft> {
        if (arr == null) return emptyList()
        val out = mutableListOf<CourseFaqDraft>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            out.add(
                CourseFaqDraft(
                    id = obj.optString("id").ifBlank { "faq_${UUID.randomUUID().toString().take(8)}" },
                    question = obj.optString("question"),
                    answer = obj.optString("answer")
                )
            )
        }
        return out
    }

    fun stringListToJsonArray(list: List<String>): JSONArray {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr
    }

    fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i)
            if (s != null) out.add(s)
        }
        return out
    }
}

package com.example.core.deeplink

import android.net.Uri

data class DeepLinkTarget(
    val destination: String,
    val itemId: String? = null
)

/**
 * Parses shared Backpack URLs (App Links: https://backpack-edu.com/... and custom scheme: backpack://...)
 * into native in-app navigation targets. When the mobile app is not installed on a device,
 * the exact same https://backpack-edu.com/... link seamlessly opens on the Backpack Web App.
 */
object DeepLinkParser {

    fun parse(uri: Uri?): DeepLinkTarget? {
        if (uri == null) return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()

        val segments: List<String> = when (scheme) {
            "https", "http" -> {
                if (host != "backpack-edu.com" && host != "www.backpack-edu.com") return null
                uri.pathSegments.orEmpty().map { it.trim() }.filter { it.isNotBlank() }
            }
            "backpack" -> {
                buildList {
                    if (host.isNotBlank()) add(host)
                    addAll(uri.pathSegments.orEmpty().map { it.trim() }.filter { it.isNotBlank() })
                }
            }
            else -> return null
        }

        if (segments.isEmpty()) return DeepLinkTarget(destination = "dashboard")

        val primary = segments[0].lowercase()
        val secondId = segments.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: uri.getQueryParameter("id")?.takeIf { it.isNotBlank() }
            ?: uri.getQueryParameter("pollId")?.takeIf { it.isNotBlank() }
            ?: uri.getQueryParameter("eventId")?.takeIf { it.isNotBlank() }
            ?: uri.getQueryParameter("courseId")?.takeIf { it.isNotBlank() }

        return when (primary) {
            "polls", "poll" -> DeepLinkTarget("polls", secondId)
            "events", "event" -> DeepLinkTarget("events", secondId)
            "blog", "journal", "post", "posts" -> DeepLinkTarget("journal", secondId)
            "course", "courses" -> DeepLinkTarget("courses", secondId)
            "upload-course", "add-course" -> DeepLinkTarget("add_course")
            "lunch", "launch-box", "launchbox" -> DeepLinkTarget("launch_box")
            "attendance" -> DeepLinkTarget("attendance")
            "profile" -> DeepLinkTarget("profile")
            "notifications" -> DeepLinkTarget("notifications")
            "accessibility" -> DeepLinkTarget("accessibility")
            else -> DeepLinkTarget("dashboard")
        }
    }
}

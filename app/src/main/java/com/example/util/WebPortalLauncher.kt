package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/**
 * Opens Backpack Web Portal pages (such as Live Classes, which run on the Web app)
 * directly in an external web browser without looping back into our App Links intent filter.
 */
object WebPortalLauncher {

    private const val WEB_BASE_URL = "https://backpack-edu.com"

    fun buildLiveClassUrl(
        courseId: String,
        scheduleEventId: String? = null,
        callInId: String? = null
    ): String {
        val cleanCourse = courseId.trim()
        if (cleanCourse.isBlank()) return WEB_BASE_URL
        val encodedCourse = Uri.encode(cleanCourse)
        val params = mutableListOf("live=true")
        if (!scheduleEventId.isNullOrBlank()) {
            params.add("eventId=${Uri.encode(scheduleEventId.trim())}")
        }
        if (!callInId.isNullOrBlank()) {
            params.add("callInId=${Uri.encode(callInId.trim())}")
        }
        return "$WEB_BASE_URL/course/$encodedCourse?${params.joinToString("&")}"
    }

    fun openLiveClassInBrowser(
        context: Context,
        courseId: String,
        scheduleEventId: String? = null,
        callInId: String? = null
    ) {
        openUrlInBrowser(context, buildLiveClassUrl(courseId, scheduleEventId, callInId))
    }

    fun openRelativePathInBrowser(context: Context, relativePath: String) {
        val clean = relativePath.trim()
        val fullUrl = when {
            clean.startsWith("https://") || clean.startsWith("http://") -> clean
            clean.startsWith("/") -> "$WEB_BASE_URL$clean"
            clean.isNotBlank() -> "$WEB_BASE_URL/$clean"
            else -> WEB_BASE_URL
        }
        openUrlInBrowser(context, fullUrl)
    }

    fun openUrlInBrowser(context: Context, url: String) {
        val targetUri = Uri.parse(url)

        // 1. Official Android browser-selector intent: resolves web browsers using "https://"
        //    so our verified App Links filter for backpack-edu.com is bypassed cleanly.
        val selectorLaunched = runCatching {
            val browserIntent = Intent(Intent.ACTION_VIEW, targetUri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                selector = Intent(Intent.ACTION_VIEW, Uri.parse("https://"))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
            }
            context.startActivity(browserIntent)
            true
        }.getOrDefault(false)
        if (selectorLaunched) return

        // 2. Fallback: find default browser package explicitly and target it
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val browserPkg = runCatching {
            context.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
        }.getOrNull()?.takeIf { it.isNotBlank() && it != context.packageName && it != "android" }

        val pkgLaunched = if (browserPkg != null) {
            runCatching {
                val explicit = Intent(Intent.ACTION_VIEW, targetUri).apply {
                    setPackage(browserPkg)
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(explicit)
                true
            }.getOrDefault(false)
        } else {
            false
        }
        if (pkgLaunched) return

        // 3. Final fallback: standard chooser / ACTION_VIEW
        runCatching {
            val fallback = Intent(Intent.ACTION_VIEW, targetUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(fallback, "Open in Browser").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }
}

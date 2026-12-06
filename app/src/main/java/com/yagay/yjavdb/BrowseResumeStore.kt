package com.yagay.yjavdb

import android.content.Context
import java.net.URI

/** Restore only verified catalogue pages; retain the exact pagination query. */
internal object BrowseResumePolicy {
    fun route(url: String?): String? {
        if (url == null || DefaultFilter.normalize(url) == null) return null
        return runCatching {
            val uri = URI(url)
            "https://" + uri.rawAuthority + uri.rawPath.orEmpty().ifEmpty { "/" } +
                (uri.rawQuery?.let { "?" + it } ?: "")
        }.getOrNull()
    }
    fun startup(incoming: String?, restored: String?, saved: DefaultFilter?,
        retained: Boolean, resumeEnabled: Boolean, lastRoute: String?): String =
        incoming?.takeIf(::valid) ?: (if (retained) restored?.takeIf(::valid) else null)
            ?: (if (resumeEnabled) route(lastRoute) else null)
            ?: DefaultFilter.startupRoute(null,restored,saved,retained)
}
internal class BrowseResumeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("browse_resume_v1",Context.MODE_PRIVATE)
    fun enabled(): Boolean = prefs.getBoolean("enabled",true)
    fun setEnabled(value: Boolean) {
        prefs.edit().putBoolean("enabled",value).apply()
    }
    fun lastRoute(): String? = BrowseResumePolicy.route(prefs.getString("route",null))
    fun rememberRoute(url: String) {
        if (!enabled()) return
        val route = BrowseResumePolicy.route(url) ?: return
        if (lastRoute() != route) prefs.edit().putString("route",route).apply()
    }
    fun clear() { prefs.edit().remove("route").apply() }
    fun launcherRoute(saved: DefaultFilter?): String? =
        (if (enabled()) lastRoute() else null) ?: saved?.url
}

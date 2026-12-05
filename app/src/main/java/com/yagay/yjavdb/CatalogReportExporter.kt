package com.yagay.yjavdb

import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import org.json.JSONArray

/** The native report stays available even when the WebView cannot be queried. */
internal class CatalogReportExporter(private val activity: ComponentActivity,
    private val model: CatalogPageModel, private val browser: WebView,
    private val diagnostics: CatalogDiagnostics, private val mobile: () -> Boolean,
    private val login: () -> Boolean) {
    private val structureJs = activity.assets.open("diagnose_page_structure.js").bufferedReader().use { it.readText() }
    private var pendingStructureReport: String? = null
    private val saveStructureReport = activity.registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
        ) { destination ->
            val report = pendingStructureReport
            pendingStructureReport = null
            if (destination != null && report != null) {
                activity.lifecycleScope.launch {
                    val success = withContext(Dispatchers.IO) {
                        runCatching {
                            activity.contentResolver.openOutputStream(destination)?.use { stream ->
                                stream.write(report.toByteArray(Charsets.UTF_8))
                            } ?: error("Unable to open destination")
                        }.isSuccess
                    }
                    android.widget.Toast.makeText(activity, if (success) "诊断报告已保存" else "保存失败",
                        android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    private var exporting = false
    fun export() {
            if (exporting || pendingStructureReport != null || activity.isDestroyed || activity.isFinishing) return
            exporting = true
            diagnostics.event("log_export")
            val initial = model.state.value
            fun deliver(structure: org.json.JSONObject?) {
                if (!exporting || activity.isDestroyed || activity.isFinishing) return
                val report = org.json.JSONObject()
                report.put("schema", 3)
                report.put("androidSdk", android.os.Build.VERSION.SDK_INT)
                report.put("branch", BuildConfig.BUILD_BRANCH)
                report.put("loggingEnabled", diagnostics.enabled.value)
                report.put("appVersion", BuildConfig.VERSION_NAME)
                report.put("revision", BuildConfig.BUILD_REVISION)
                report.put("mode", if (mobile()) "mobile" else "desktop")
                report.put("pageKind", SitePolicy.kind(initial.url).name)
                report.put("loading", initial.loading)
                report.put("rendererGone", initial.rendererGone)
                report.put("hasError", initial.error != null)
                report.put("retainedSnapshot", initial.stale)
                report.put("recognizedTabs", initial.snapshot?.home?.tabs?.size ?: 0)
                report.put("recognizedFilters", initial.snapshot?.filters?.groups?.size ?: 0)
                report.put("sessionEvents", diagnostics.export())
                report.put("counts", diagnostics.summary())
                if (structure != null) report.put("structure", structure)
                activity.lifecycleScope.launch {
                    val persisted = withContext(Dispatchers.IO) { diagnostics.persisted() }
                    if (activity.isDestroyed || activity.isFinishing) return@launch
                    report.put("events", persisted)
                    exporting = false
                    pendingStructureReport = report.toString(2)
                    saveStructureReport.launch("YJavDB-log-" + System.currentTimeMillis() + ".json")
                }
            }
            if (initial.rendererGone || initial.loading || login() || initial.error != null ||
                SitePolicy.kind(initial.url) == PageKind.ACCOUNT || browser.url != initial.url) {
                deliver(null)
                return
            }
            activity.lifecycleScope.launch {
                val report = withTimeoutOrNull(2500) {
                    suspendCancellableCoroutine<org.json.JSONObject?> { continuation ->
                        try {
                            browser.evaluateJavascript(structureJs) { value ->
                                if (!continuation.isActive) return@evaluateJavascript
                                val structure = if (browser.url == initial.url && !login() &&
                                    !model.state.value.rendererGone) runCatching {
                                    org.json.JSONObject(JSONArray("[$value]").getString(0))
                                }.getOrNull() else null
                                continuation.resume(structure)
                            }
                        } catch (_: Exception) {
                            if (continuation.isActive) continuation.resume(null)
                        }
                    }
                }
                deliver(report)
            }
        }

}

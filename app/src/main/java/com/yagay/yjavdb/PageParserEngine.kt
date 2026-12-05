package com.yagay.yjavdb

import android.content.Context
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

internal data class PageSnapshot(
    val url: String, val kind: PageKind,
    val listing: MovieListing? = null, val filters: SiteFilters? = null,
    val home: HomeOptions? = null, val pagination: SitePagination? = null,
    val directory: SiteDirectory? = null, val details: MovieDetails? = null,
    val extras: DetailExtras? = null, val navigation: SiteNavigation? = null,
    val magnetRows: List<Magnet>? = null, val magnets: List<Magnet> = emptyList(),
    val status: String = "正在解析网页", val blocked: Boolean = false,
    val failedExtractors: Int = 0, val elapsedMs: Long = 0
) {
    fun usable(): Boolean = !blocked && when (kind) {
        PageKind.DETAIL -> details?.let { it.code.isNotBlank() || it.actors.isNotBlank() ||
            it.studio.isNotBlank() || it.releaseDate.isNotBlank() } == true
        PageKind.HOME, PageKind.LIST, PageKind.DIRECTORY ->
            listing?.cards?.isNotEmpty() == true || directory?.items?.isNotEmpty() == true ||
                filters?.groups?.isNotEmpty() == true
        else -> false
    }
}

/** One JS evaluation per snapshot. Individual extractor errors are isolated. */
internal class PageParserEngine(context: Context, private val diagnostics: CatalogDiagnostics? = null) {
    private val app = context.applicationContext
    private val scriptCache = HashMap<String, String>()
    private fun source(name: String) = scriptCache.getOrPut(name) {
        app.assets.open("$name.js").bufferedReader().use { it.readText() }.trim().removeSuffix(";")
    }
    private fun script(kind: PageKind, force: Boolean): String {
        val names = when (kind) {
            PageKind.HOME -> listOf("status", "navigation", "filters", "home_options", "pagination", "cards", "directory")
            PageKind.DETAIL -> listOf("status", "navigation", "details", "detail_extras", "magnets")
            PageKind.DIRECTORY, PageKind.LIST -> listOf("status", "navigation", "filters", "pagination", "cards", "directory")
            else -> listOf("status", "navigation")
        }
        val body = names.joinToString("\n") { name ->
            "try { const started = performance.now(); result['$name'] = (${source("extract_$name")}); timings['$name'] = Math.round(performance.now() - started); } catch (_) { failures++; timings['$name'] = -1; }"
        }
        val check = if (kind == PageKind.HOME) {
            "const dirty = (${source("observe_home_changes")}); if (!dirty && !$force) return null;"
        } else ""
        return """
            (() => {
              $check
              const result = {};
              const timings = {};
              let failures = 0;
              $body
              result.url = location.href;
              result.failures = failures;
              result.timings = timings;
              return JSON.stringify(result);
            })();
        """.trimIndent()
    }
    suspend fun read(view: WebView, url: String, force: Boolean): PageSnapshot? {
        val kind = SitePolicy.kind(url)
        if (kind == PageKind.OTHER) return null
        if (kind == PageKind.ACCOUNT) return PageSnapshot(url, kind, status = "网站账号页面，请使用官方登录入口")
        val start = android.os.SystemClock.elapsedRealtime()
        val js = script(kind, force)
        val result = suspendCancellableCoroutine<String> { continuation ->
            try {
                view.evaluateJavascript(js) { value -> if (continuation.isActive) continuation.resume(value ?: "null") }
            } catch (e: Exception) {
                if (continuation.isActive) continuation.resume("null")
            }
        }
        if (result == "null") return null
        return withContext(Dispatchers.Default) {
            runCatching {
                val root = JSONObject(JSONArray("[$result]").getString(0))
                if (root.optString("url") != url) { diagnostics?.event("parse_stale"); return@runCatching null }
                val timings = root.optJSONObject("timings")
                listOf("status","navigation","filters","home_options","pagination","cards","directory","details","detail_extras","magnets").forEach { name ->
                    if (timings?.has(name) == true) diagnostics?.event("extract_" + name, "ms" to timings.optInt(name,-1))
                }
                decode(root, url, kind, android.os.SystemClock.elapsedRealtime() - start)
            }.getOrNull()
        }
    }
    private fun decode(root: JSONObject, url: String, kind: PageKind, elapsed: Long): PageSnapshot {
        fun <T> parse(name: String, parser: (String) -> T): T? =
            root.optString(name).takeIf { it.isNotBlank() }?.let { runCatching { parser(it) }.onFailure { diagnostics?.event("decode_" + name + "_error") }.getOrNull() }
        val status = parse("status") { JSONObject(it) }
        val blocked = status?.optBoolean("challenge") == true
        val message = when {
            blocked -> "网站要求验证，请在网页模式完成验证后重试"
            (status?.optInt("movieCards") ?: 0) > 0 -> "列表已加载"
            (status?.optInt("infoFields") ?: 0) > 0 -> "详情已加载"
            (status?.optInt("directory") ?: 0) > 0 -> "目录已加载"
            else -> "网页已加载，正在等待可用内容"
        }
        val failures = root.optInt("failures")
        if (blocked) return PageSnapshot(url, kind, status = message, blocked = true,
            failedExtractors = failures, elapsedMs = elapsed)
        val cardMeta = parse("cards") { JSONObject(it) }
        if (cardMeta != null) diagnostics?.event("list_scope",
            "source" to cardMeta.optInt("listSource"),
            "sections" to cardMeta.optInt("listSections"),
            "selectedSections" to cardMeta.optInt("selectedSections"),
            "recommendation" to cardMeta.optInt("recommendationCards"),
            "hidden" to cardMeta.optInt("hiddenCards"),
            "scanned" to cardMeta.optInt("scanned"),
            "results" to (cardMeta.optJSONArray("items")?.length() ?: 0))
        val listing = parse("cards", MovieListing::parse)?.takeIf { it.url == url }?.let {
            val cards = it.cards.filter { card -> valid(card.url) }
            val keys = cards.map { card -> card.url }.toHashSet()
            val evidence = it.observedResources.filterKeys { key -> key in keys }
            if (evidence.isNotEmpty()) diagnostics?.event("list_resource_evidence",
                "items" to evidence.size,"rows" to evidence.values.sumOf { rows -> rows.size })
            it.copy(cards = cards, observedResources = evidence,
                nextUrl = it.nextUrl.takeIf(::valid).orEmpty())
        }
        val filters = parse("filters", SiteFilters::parse)?.takeIf { it.url == url }?.let {
            it.copy(groups = it.groups.map { group -> group.copy(links = group.links.filter { link -> valid(link.url) }) }
                .filter { group -> group.links.isNotEmpty() })
        }
        val home = parse("home_options", HomeOptions::parse)?.takeIf { it.url == url }?.let {
            it.copy(tabs = it.tabs.filter { item -> valid(item.url) }, filters = it.filters.filter { item -> valid(item.url) },
                sorting = it.sorting.filter { item -> valid(item.url) })
        }
        val pages = parse("pagination", SitePagination::parse)?.takeIf { it.url == url }?.let {
            it.copy(previous = it.previous.takeIf(::valid).orEmpty(), next = it.next.takeIf(::valid).orEmpty(),
                pages = it.pages.filter { item -> valid(item.url) })
        }
        val directory = parse("directory", SiteDirectory::parse)?.takeIf { it.url == url }?.let {
            it.copy(items = it.items.filter { item -> valid(item.url) })
        }
        val details = parse("details", MovieDetails::parse)?.takeIf { sameMoviePage(it.url, url) }
        val extras = parse("detail_extras", DetailExtras::parse)?.takeIf { it.url == url }
        val navigation = parse("navigation", SiteNavigation::parse)?.takeIf { it.url == url }
        val rows = parse("magnets") { raw ->
            val array = JSONArray(raw)
            (0 until minOf(array.length(), 300)).mapNotNull { i ->
                array.optJSONObject(i)?.let { Magnet(it.optString("uri"), it.optString("label"), it.optString("size"), url) }
            }.filter { MagnetTools.hash(it.uri) != null }
        }
        return PageSnapshot(url, kind, listing, filters, home, pages, directory, details, extras,
            navigation, rows, MagnetTools.deduplicate(rows.orEmpty()), message, false, failures, elapsed)
    }
}

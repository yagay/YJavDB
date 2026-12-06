package com.yagay.yjavdb

import android.os.SystemClock
import android.webkit.CookieManager
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import org.jsoup.Jsoup
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Parse only the ordinary detail page. A challenge, redirect or error is
 * never interpreted as an empty successful response. */
internal object ResourceHtmlParser {
    private val challenge = Regex("just a moment|cloudflare|captcha|access denied|安全驗證|安全验证|verify you are human", RegexOption.IGNORE_CASE)
    private val selectors = "[href], [data-magnet], [data-magnet-url], [data-clipboard-text]"
    private val attrs = listOf("href","data-magnet","data-magnet-url","data-clipboard-text")
    private val size = Regex("\\b\\d+(?:\\.\\d+)?\\s*(?:TiB|GiB|MiB|KiB|TB|GB|MB|KB)\\b",RegexOption.IGNORE_CASE)
    fun parse(html: String, url: String): ResourceReadResult {
        if (workKey(url) == null) return ResourceReadResult.Retry
        val doc = Jsoup.parse(html,url)
        if (challenge.containsMatchIn(doc.title()+" "+doc.body().text().take(450)) ||
            doc.selectFirst("#challenge-form, #cf-challenge-running") != null) return ResourceReadResult.Restricted()
        val detail = doc.selectFirst(".movie-panel-info, .video-meta-panel, .video-detail")
        if (detail == null) {
            return if (doc.selectFirst("input[type=password]") != null) ResourceReadResult.Login else ResourceReadResult.Retry
        }
        val rows = linkedSetOf<Magnet>()
        doc.select(selectors).forEach { node ->
            val uri = attrs.asSequence().map { node.attr(it).trim() }
                .firstOrNull { MagnetTools.hash(it) != null } ?: return@forEach
            val row = node.closest("tr, .item, .panel-block, li, article") ?: node.closest(".magnet-name") ?: node.parent() ?: node
            val hash = MagnetTools.hash(uri)
            val mixed = row.select(selectors).any { item -> attrs.any { attr ->
                val raw = item.attr(attr).trim()
                raw.startsWith("ed2k:",true) || MagnetTools.hash(raw)?.let { it != hash } == true
            } }
            val info = row.text().take(300)
            val own = sequenceOf(node.attr("data-filename"),node.attr("data-torrent-name"),node.attr("title"),node.text())
                .firstOrNull { it.isNotBlank() }.orEmpty()
            val label = if (mixed) own else row.selectFirst(".torrent-name,.torrent-title,.magnet-name,.file-name,.filename")?.text()
                ?.takeIf { it.isNotBlank() } ?: own.ifBlank { info }
            val date = if(mixed) "" else row.select("time, .date, .time, .magnet-date, .torrent-date, .upload-date, .created-at, [data-date], [data-upload-date]")
                .asSequence().flatMap { sequenceOf(it.attr("datetime"),it.attr("data-date"),it.attr("data-upload-date"),it.text()) }
                .map(MagnetTools::sourceDate).firstOrNull { it.isNotBlank() }.orEmpty()
            if (rows.size < 300) rows.add(Magnet(uri,label.ifBlank { "磁力链接" }.take(240),size.find(info)?.value.orEmpty(),url,date=date))
        }
        if (rows.isEmpty()) return ResourceReadResult.NeedsRendering
        return ResourceReadResult.Success(rows.toList())
    }
}

/** One pooled client, no redirects, no automatic retries, no credentials in logs.
 * A response requiring verification is returned to the scheduler as a stop. */
internal class ResourceHttpReader(private val diagnostics: CatalogDiagnostics) : ResourceDataSource {
    override suspend fun read(url: String, agent: String): ResourceReadResult {
        if (workKey(url) == null) return ResourceReadResult.Retry
        val request = Request.Builder().url(url).header("User-Agent",agent)
            .header("Accept","text/html,application/xhtml+xml").apply {
                val cookie = CookieManager.getInstance().getCookie(url)
                if (!cookie.isNullOrBlank()) header("Cookie",cookie)
            }.get().build()
        val started = SystemClock.elapsedRealtime()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            fun finish(result: ResourceReadResult, code: Int, bytes: Long = 0) {
                diagnostics.event("preview_transport_http","code" to code,"ms" to (SystemClock.elapsedRealtime()-started),"bytes" to bytes)
                if (continuation.isActive) continuation.resume(result)
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) { finish(ResourceReadResult.Retry,0) }
                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        val code = res.code
                        var bytes = 0L
                        val result = try {
                            when {
                                code == 401 -> ResourceReadResult.Login
                                code in listOf(403,429,451,503) -> ResourceReadResult.Restricted(retryAfter(res.header("Retry-After")))
                                code in 300..399 -> {
                                    val location = res.header("Location")?.let { res.request.url.resolve(it)?.toString() }
                                    if (location != null && SitePolicy.kind(location) == PageKind.ACCOUNT) ResourceReadResult.Login
                                    else ResourceReadResult.Restricted()
                                }
                                !res.isSuccessful -> ResourceReadResult.Retry
                                else -> {
                                    val body = res.body
                                    if (body == null || body.contentLength() > MAX_BYTES ||
                                        body.contentType()?.subtype?.contains("html",true) == false) ResourceReadResult.Retry
                                    else {
                                        val source = body.source()
                                        if (source.request(MAX_BYTES + 1)) ResourceReadResult.Retry
                                        else {
                                            bytes = source.buffer.size
                                            val parseStart = SystemClock.elapsedRealtime()
                                            val result = ResourceHtmlParser.parse(source.readString(body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8),url)
                                            diagnostics.event("preview_html_parse","ms" to (SystemClock.elapsedRealtime()-parseStart))
                                            result
                                        }
                                    }
                                }
                            }
                        } catch (_: Exception) { ResourceReadResult.Retry }
                        finish(result,code,bytes)
                    }
                }
            })
        }
    }
    companion object {
        private const val MAX_BYTES = 2L * 1024 * 1024
        internal fun retryAfter(value: String?, now: Long = System.currentTimeMillis()): Long {
            if (value == null) return 0L
            value.trim().toLongOrNull()?.let { return it.coerceIn(0,Long.MAX_VALUE/1000)*1000 }
            return runCatching { (java.time.ZonedDateTime.parse(value,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant().toEpochMilli()-now).coerceAtLeast(0L) }.getOrDefault(0L)
        }
        private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).connectTimeout(8,TimeUnit.SECONDS)
            .readTimeout(10,TimeUnit.SECONDS).callTimeout(12,TimeUnit.SECONDS).build()
    }
}

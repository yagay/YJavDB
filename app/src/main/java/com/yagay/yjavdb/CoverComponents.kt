package com.yagay.yjavdb

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest

@Composable
internal fun CoverImage(url: String, referrer: String, userAgent: String, title: String,
                       modifier: Modifier = Modifier, onFailure: () -> Unit = {}, workUrl: String? = null, dimVisited: Boolean = false) {
    val context = LocalContext.current
    val diagnostics = LocalCatalogDiagnostics.current
    var failed by remember(url, referrer, userAgent) { mutableStateOf(false) }
    val request = remember(url, referrer, userAgent, context) {
        if (!url.startsWith("https://")) null else ImageRequest.Builder(context)
            .data(url)
            .setHeader("Referer", referrer.takeIf { valid(it) } ?: SITE)
            .setHeader("User-Agent", userAgent)
            .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
            .diskCachePolicy(coil.request.CachePolicy.ENABLED)
            .crossfade(false)
            .build()
    }
    val opacity = if (dimVisited && workUrl != null) LocalVisitedAppearance.current.imageAlpha(workUrl) else 1f
    Box(modifier, contentAlignment = Alignment.Center) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceVariant) {}
        if (request != null) {
            AsyncImage(
                model = request, contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(opacity),
                onError = {
                    if (!failed) { diagnostics?.event("image_failed"); onFailure() }
                    failed = true
                },
                onSuccess = { state -> failed = false; diagnostics?.changed("image_loaded", url, "source" to state.result.dataSource.ordinal) })
        }
        if (request == null || failed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.BrokenImage, contentDescription = "封面暂不可用",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("暂无封面", style = MaterialTheme.typography.labelSmall)
            }
        }
        if (workUrl != null) {
            val flags = LocalResourceState.current.flags(workUrl)
            LaunchedEffect(workUrl, flags) {
                if (flags.ltx || flags.owned) diagnostics?.changed("cover_badge_visible", workUrl,
                    "ltx" to flags.ltx.asLog(), "owned" to flags.owned.asLog())
            }
            ResourceBadges(flags, Modifier.align(Alignment.TopEnd).padding(CatalogStyle.badgeInset),
                locationState = LocalResourceState.current.workLocationState(workUrl))
        }
    }
}

internal fun ownedLocationColor(state: OwnedLocationState): Color = when(state) {
    OwnedLocationState.RECENT -> Color(0xFF287A43)
    OwnedLocationState.HISTORY -> Color(0xFF94620B)
    OwnedLocationState.UNKNOWN -> Color(0xFF626262)
}

@Composable
internal fun ResourceBadges(flags: ResourceFlags, modifier: Modifier = Modifier, onOpenOwned: (() -> Unit)? = null, locationState: OwnedLocationState = OwnedLocationState.UNKNOWN) {
    if (!flags.ltx && !flags.owned) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(CatalogStyle.badgeGap)) {
        if (flags.ltx) Surface(color = Color(0xFF405C95), shape = RoundedCornerShape(CatalogStyle.badgeRadius)) {
            Text("LTX", color = Color.White, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
        }
        if (flags.owned) {
            val shape = RoundedCornerShape(CatalogStyle.badgeRadius)
            val ownedColor = ownedLocationColor(locationState)
            if (onOpenOwned != null) Surface(onClick = onOpenOwned, color = ownedColor, shape = shape) {
                Text("115 ↗", color = Color.White, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            } else Surface(color = ownedColor, shape = shape) {
                Text("115", color = Color.White, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
internal fun PosterCard(movie: MovieCard, userAgent: String, onImageFailure: () -> Unit, largeCover: Boolean = false, onClick: () -> Unit) {
    val visited = LocalVisitedAppearance.current.visited(movie.url)
    val textColor = visitedTextColor(movie.url)
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = if (visited) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant) else CardDefaults.cardColors(),
        shape = RoundedCornerShape(CatalogStyle.cardRadius)) {
        CoverImage(url = movie.cover, referrer = movie.url, userAgent = userAgent,
            title = movie.title, modifier = Modifier.fillMaxWidth().aspectRatio(if (largeCover) 1.45f else 0.70f),
            onFailure = onImageFailure, workUrl = movie.url, dimVisited = true)
        Column(Modifier.padding(CatalogStyle.cardTextPadding)) {
            Text(movie.code.ifBlank { "影片" }, fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelSmall, maxLines = 1, color = if (visited) textColor else Color.Unspecified)
            Text(movie.title, color = if (visited) textColor else Color.Unspecified, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

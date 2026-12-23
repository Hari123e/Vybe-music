package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.data.ExternalMusicResult
import com.example.ui.components.QualityBadge
import com.example.ui.components.SectionHeader
import com.example.ui.theme.VybeCyanHighlight
import com.example.ui.theme.VybeGlassBorder
import com.example.ui.theme.VybeNeonViolet
import com.example.ui.theme.VybeObsidian
import com.example.ui.theme.VybeSurfaceElevated
import com.example.ui.theme.VybeTextPrimary
import com.example.ui.theme.VybeTextSecondary
import com.example.ui.theme.VybeVoidBlack

private val SAFE_YOUTUBE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{6,20}$")

/**
 * Compliant in-app official YouTube IFrame Embed player.
 * Keeps the official YouTube video player visible inside VYBE without scraping,
 * extracting audio streams, hiding video, or bypassing YouTube policies.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppYouTubePlayerScreen(
    current: ExternalMusicResult,
    queue: List<ExternalMusicResult>,
    onSelectVideo: (ExternalMusicResult) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onDismiss)
    val context = LocalContext.current
    val safeVideoId = remember(current.videoId) {
        current.videoId.takeIf { SAFE_YOUTUBE_ID_REGEX.matches(it) }
    }
    val currentIndex = queue.indexOfFirst { it.videoId == current.videoId }
    val hasPrev = currentIndex > 0
    val hasNext = currentIndex >= 0 && currentIndex < queue.lastIndex

    val embedHtml = remember(safeVideoId) {
        if (safeVideoId == null) {
            "<html><body style='background:#05030A;color:#fff;font-family:sans-serif;padding:24px;'>Invalid video ID.</body></html>"
        } else {
            """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
              <style>
                html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000000; overflow: hidden; }
                iframe { width: 100%; height: 100%; border: 0; display: block; }
              </style>
            </head>
            <body>
              <iframe
                src="https://www.youtube.com/embed/$safeVideoId?autoplay=1&playsinline=1&rel=0&modestbranding=1&enablejsapi=1"
                referrerpolicy="strict-origin-when-cross-origin"
                allow="autoplay; encrypted-media; picture-in-picture; fullscreen"
                allowfullscreen>
              </iframe>
            </body>
            </html>
            """.trimIndent()
        }
    }

    val webViewRef = remember { arrayOfNulls<WebView>(1) }
    DisposableEffect(Unit) {
        onDispose {
            webViewRef[0]?.let { wv ->
                wv.stopLoading()
                wv.onPause()
                wv.loadUrl("about:blank")
                wv.destroy()
            }
            webViewRef[0] = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VybeVoidBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("youtube_player_dismiss")
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Close player", tint = VybeTextPrimary)
            }
            QualityBadge(label = "IN-APP YOUTUBE", highlighted = true)
            IconButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(current.officialWatchUrl))
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.testTag("youtube_player_open_external")
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open in YouTube", tint = VybeCyanHighlight)
            }
        }

        // Official Visible 16:9 YouTube IFrame Embed Player
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(VybeObsidian)
        ) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                                val target = url ?: return false
                                return if (target.startsWith("https://www.youtube.com") || target.startsWith("https://m.youtube.com")) {
                                    false
                                } else {
                                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                                    true
                                }
                            }
                        }
                        setBackgroundColor(android.graphics.Color.BLACK)
                        loadDataWithBaseURL(
                            "https://${ctx.packageName}/",
                            embedHtml,
                            "text/html",
                            "UTF-8",
                            null
                        )
                        webViewRef[0] = this
                    }
                },
                update = { wv ->
                    val tagId = wv.tag as? String
                    if (tagId != current.videoId) {
                        wv.tag = current.videoId
                        wv.loadDataWithBaseURL(
                            "https://${context.packageName}/",
                            embedHtml,
                            "text/html",
                            "UTF-8",
                            null
                        )
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Track info & Previous / Next controls
        Surface(
            color = VybeObsidian,
            border = BorderStroke(0.5.dp, VybeGlassBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = current.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = VybeTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${current.channelTitle} · Official YouTube Embed",
                    style = MaterialTheme.typography.bodySmall,
                    color = VybeTextSecondary
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (hasPrev) VybeSurfaceElevated else VybeObsidian,
                        border = BorderStroke(0.75.dp, VybeGlassBorder),
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = hasPrev) {
                                if (hasPrev) onSelectVideo(queue[currentIndex - 1])
                            }
                            .testTag("youtube_player_prev")
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.SkipPrevious, "Previous", tint = if (hasPrev) VybeTextPrimary else VybeTextSecondary.copy(alpha = 0.4f))
                            Spacer(Modifier.width(4.dp))
                            Text("Previous", color = if (hasPrev) VybeTextPrimary else VybeTextSecondary.copy(alpha = 0.4f), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (hasNext) VybeNeonViolet else VybeObsidian,
                        border = BorderStroke(0.75.dp, VybeGlassBorder),
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = hasNext) {
                                if (hasNext) onSelectVideo(queue[currentIndex + 1])
                            }
                            .testTag("youtube_player_next")
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Next", color = if (hasNext) VybeTextPrimary else VybeTextSecondary.copy(alpha = 0.4f), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Rounded.SkipNext, "Next", tint = if (hasNext) VybeTextPrimary else VybeTextSecondary.copy(alpha = 0.4f))
                        }
                    }
                }
            }
        }

        // Up Next queue from YouTube search results
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SectionHeader(
                    title = "Up Next",
                    subtitle = "${queue.size} result(s) · Plays inside VYBE"
                )
            }
            items(queue, key = { it.videoId }) { item ->
                val isCurrent = item.videoId == current.videoId
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isCurrent) VybeNeonViolet.copy(alpha = 0.2f) else VybeSurfaceElevated,
                    border = BorderStroke(0.75.dp, if (isCurrent) VybeCyanHighlight.copy(alpha = 0.6f) else VybeGlassBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectVideo(item) }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = item.thumbnailUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isCurrent) VybeCyanHighlight else VybeTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.channelTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = VybeTextSecondary,
                                maxLines = 1
                            )
                        }
                        if (isCurrent) {
                            Icon(Icons.Rounded.PlayArrow, "Playing", tint = VybeCyanHighlight)
                        }
                    }
                }
            }
        }
    }
}

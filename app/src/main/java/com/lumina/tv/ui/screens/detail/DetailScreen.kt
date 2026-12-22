package com.lumina.tv.ui.screens.detail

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.data.emby.ticksToSeconds
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.components.SpecBadge
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.tvFocusHighlight
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DetailScreen(
    itemId: String,
    session: ServerSession,
    embyApi: EmbyApiClient,
    onPlay: (item: EmbyItem, startSec: Double) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var item by remember { mutableStateOf<EmbyItem?>(null) }
    var seasons by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var selectedSeasonId by remember { mutableStateOf<String?>(null) }
    var episodes by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var isFav by remember { mutableStateOf(false) }

    LaunchedEffect(itemId) {
        runCatching {
            val detail = embyApi.getItemDetail(session, itemId)
            item = detail
            isFav = detail.userData?.isFavorite ?: false
            if (detail.type == "Series") {
                val sList = embyApi.getSeasons(session, detail.id)
                seasons = sList
                val firstSeasonId = sList.firstOrNull()?.id
                selectedSeasonId = firstSeasonId
                episodes = embyApi.getEpisodes(session, detail.id, firstSeasonId)
            } else if (detail.type == "Episode" && !detail.seriesId.isNullOrBlank()) {
                val sList = embyApi.getSeasons(session, detail.seriesId)
                seasons = sList
                selectedSeasonId = detail.seasonId ?: sList.firstOrNull()?.id
                episodes = embyApi.getEpisodes(session, detail.seriesId, selectedSeasonId)
            }
        }
    }

    val current = item
    val bgUrl = remember(current?.id) {
        val pair = current?.primaryBackdropTarget
        if (pair != null) {
            EmbyApiClient.buildImageUrl(session.serverUrl, pair.first, pair.second, "Backdrop", 1280)
        } else null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LuminaColors.Bg)
    ) {
        if (bgUrl != null) {
            AsyncImage(
                model = bgUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xAA0B0E14),
                            0.45f to Color(0xCC0B0E14),
                            1f to Color(0xF50B0E14)
                        )
                    )
            )
        }

        if (current == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("正在加载详情…", color = LuminaColors.TextSecondary)
            }
        } else {
            val primaryPlayTarget = if (current.type == "Series") {
                episodes.firstOrNull { (it.userData?.playbackPositionTicks ?: 0L) > 0L && !(it.userData?.played ?: false) }
                    ?: episodes.firstOrNull { !(it.userData?.played ?: false) }
                    ?: episodes.firstOrNull()
            } else current

            val resumeSec = ticksToSeconds(primaryPlayTarget?.userData?.playbackPositionTicks)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 28.dp, bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 44.dp),
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    val posterTag = current.imageTags["Primary"] ?: current.seriesPrimaryImageTag
                    val posterTargetId = if (current.type == "Episode" && current.imageTags["Primary"] == null) {
                        current.seriesId ?: current.id
                    } else current.id
                    AsyncImage(
                        model = EmbyApiClient.buildImageUrl(session.serverUrl, posterTargetId, posterTag, "Primary", 400),
                        contentDescription = current.displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(176.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(LuminaColors.Surface)
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = current.displayTitle,
                            color = LuminaColors.TextPrimary,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            current.productionYear?.let { SpecBadge(it.toString(), accent = true) }
                            current.communityRating?.takeIf { it > 0 }?.let {
                                SpecBadge("★ %.1f".format(it))
                            }
                            (primaryPlayTarget ?: current).mediaBadges.take(4).forEach { SpecBadge(it) }
                        }
                        if (!current.overview.isNullOrBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = current.overview,
                                color = Color(0xFFCBD5E1),
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            primaryPlayTarget?.let { target ->
                                val label = when {
                                    resumeSec > 10 && target.episodeBadge != null -> "继续播放 ${target.episodeBadge}"
                                    resumeSec > 10 -> "继续播放"
                                    target.episodeBadge != null -> "播放 ${target.episodeBadge}"
                                    else -> "立即播放"
                                }
                                LuminaButton(
                                    text = label,
                                    primary = true,
                                    onClick = { onPlay(target, resumeSec) }
                                )
                                if (resumeSec > 10) {
                                    LuminaButton(
                                        text = "从头播放",
                                        onClick = { onPlay(target, 0.0) }
                                    )
                                }
                            }
                            LuminaButton(
                                text = if (isFav) "已收藏" else "收藏",
                                onClick = {
                                    val next = !isFav
                                    isFav = next
                                    scope.launch {
                                        embyApi.setFavorite(session, current.id, next)
                                    }
                                }
                            )
                            LuminaButton(text = "返回", onClick = onBack)
                        }
                    }
                }

                // Seasons & Episodes
                if (episodes.isNotEmpty()) {
                    Spacer(Modifier.height(22.dp))
                    if (seasons.size > 1) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 44.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(seasons, key = { it.id }) { s ->
                                LuminaButton(
                                    text = s.name.ifBlank { "第 ${s.indexNumber ?: 1} 季" },
                                    primary = s.id == selectedSeasonId,
                                    onClick = {
                                        selectedSeasonId = s.id
                                        val sId = if (current.type == "Series") current.id else current.seriesId
                                        if (sId != null) {
                                            scope.launch {
                                                episodes = embyApi.getEpisodes(session, sId, s.id)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    } else {
                        Text(
                            text = "选集（共 ${episodes.size} 集）",
                            color = LuminaColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 44.dp, vertical = 4.dp)
                        )
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 44.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(episodes, key = { it.id }) { ep ->
                            EpisodeCard(
                                ep = ep,
                                serverUrl = session.serverUrl,
                                onClick = {
                                    onPlay(ep, ticksToSeconds(ep.userData?.playbackPositionTicks))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpisodeCard(
    ep: EmbyItem,
    serverUrl: String,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val imgUrl = remember(ep.id, serverUrl) {
        EmbyApiClient.buildImageUrl(serverUrl, ep.id, ep.imageTags["Primary"], "Primary", 400)
    }
    Column(modifier = Modifier.width(214.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .tvFocusHighlight(focused, RoundedCornerShape(10.dp))
                .background(LuminaColors.Surface)
                .onFocusChanged { focused = it.isFocused }
                .clickable(onClick = onClick)
        ) {
            AsyncImage(
                model = imgUrl,
                contentDescription = ep.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            ep.episodeBadge?.let { badge ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xBB0B0E14))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(badge, color = LuminaColors.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (ep.progressFraction > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x44FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ep.progressFraction)
                            .height(3.dp)
                            .background(LuminaColors.Accent)
                    )
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = ep.name,
            color = if (focused) LuminaColors.TextPrimary else Color(0xFFE2E8F0),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

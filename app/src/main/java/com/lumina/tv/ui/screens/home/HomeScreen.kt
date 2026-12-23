package com.lumina.tv.ui.screens.home

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.lumina.tv.ui.components.ContinueCard
import com.lumina.tv.ui.components.LibraryCard
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.components.PosterCard
import com.lumina.tv.ui.components.SpecBadge
import com.lumina.tv.ui.theme.GlassTone
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.LuminaGlass
import com.lumina.tv.ui.theme.ambientBackdropBlur
import com.lumina.tv.ui.theme.liquidGlass
import com.lumina.tv.ui.theme.luminaAmbientBackdrop
import com.lumina.tv.ui.theme.tvFocusHighlight
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HomeScreen(
    session: ServerSession,
    embyApi: EmbyApiClient,
    onOpenDetail: (EmbyItem) -> Unit,
    onPlayDirect: (EmbyItem) -> Unit,
    onOpenLibrary: (EmbyItem) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val exitConfirmFocus = remember { FocusRequester() }
    var showExitDialog by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var resumeItems by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var libraries by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var latestItems by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var focusedHeroCandidate by remember { mutableStateOf<EmbyItem?>(null) }
    var heroItem by remember { mutableStateOf<EmbyItem?>(null) }
    var clockText by remember { mutableStateOf("") }

    LaunchedEffect(focusedHeroCandidate) {
        val next = focusedHeroCandidate ?: return@LaunchedEffect
        if (heroItem?.id == next.id) return@LaunchedEffect
        delay(150)
        heroItem = next
    }

    BackHandler {
        showExitDialog = !showExitDialog
    }

    LaunchedEffect(showExitDialog) {
        if (showExitDialog) {
            delay(60)
            runCatching { exitConfirmFocus.requestFocus() }
        }
    }

    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            clockText = fmt.format(Date())
            delay(30_000)
        }
    }

    fun loadHome() {
        scope.launch {
            loading = true
            errorMsg = null
            runCatching {
                coroutineScope {
                    val resD = async { embyApi.getResumeItems(session, limit = 14) }
                    val viewsD = async { embyApi.getViews(session) }
                    val latestD = async { embyApi.getLatestItems(session, limit = 18) }
                    Triple(resD.await(), viewsD.await(), latestD.await())
                }
            }.onSuccess { (res, views, latest) ->
                resumeItems = res
                libraries = views
                latestItems = latest
                val initialHero = res.firstOrNull() ?: latest.firstOrNull() ?: heroItem
                heroItem = initialHero
                focusedHeroCandidate = initialHero
                loading = false
            }.onFailure { err ->
                errorMsg = err.message ?: "无法连接到 Emby 服务器"
                loading = false
            }
        }
    }

    LaunchedEffect(session.serverUrl, session.userId) {
        loadHome()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .luminaAmbientBackdrop()
    ) {
        // Wrap content in blur container so modal exit dialog blurs backdrop cleanly on API 31+
        Box(
            modifier = Modifier
                .fillMaxSize()
                .ambientBackdropBlur(enabled = showExitDialog, radius = 16.dp)
        ) {
            // Upper full-bleed Hero Backdrop with smooth cinema scrim (zero blur cost on API 28)
            HomeHeroBackdrop(
                heroItem = heroItem,
                serverUrl = session.serverUrl,
                serverType = session.serverType
            )

            Column(modifier = Modifier.fillMaxSize()) {
                // Minimalist floating Liquid Glass top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 44.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .liquidGlass(shape = RoundedCornerShape(26.dp), tone = GlassTone.PANEL)
                            .padding(start = 18.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                    ) {
                        Text(
                            text = "LUMINA",
                            color = LuminaColors.Accent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        TopNavChip(text = "首页", selected = true, onClick = { loadHome() })
                        TopNavChip(text = "搜索", selected = false, onClick = onOpenSearch)
                        TopNavChip(text = "刷新", selected = false, onClick = { loadHome() })
                        TopNavChip(text = "设置", selected = false, onClick = onOpenSettings)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .liquidGlass(shape = RoundedCornerShape(22.dp), tone = GlassTone.SUBTLE)
                            .padding(horizontal = 16.dp, vertical = 7.dp)
                    ) {
                        Text(text = session.username, color = LuminaColors.TextSecondary, fontSize = 13.sp)
                        Text(
                            text = clockText,
                            color = LuminaColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

            if (errorMsg != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(errorMsg!!, color = LuminaColors.Danger, fontSize = 16.sp)
                        Spacer(Modifier.height(14.dp))
                        LuminaButton("重试连接", primary = true, onClick = { loadHome() })
                    }
                }
            } else if (loading && resumeItems.isEmpty() && latestItems.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("正在加载媒体库…", color = LuminaColors.TextSecondary, fontSize = 16.sp)
                }
            } else {
                // Hero title & summary area
                heroItem?.let { hero -> HomeHeroInfo(hero) }

                // Content rows
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    if (resumeItems.isNotEmpty()) {
                        item {
                            SectionTitle("继续观看")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(resumeItems, key = { "resume_${it.id}" }) { item ->
                                    ContinueCard(
                                        item = item,
                                        serverUrl = session.serverUrl,
                                        serverType = session.serverType,
                                        onFocused = { focusedHeroCandidate = item },
                                        onClick = { onPlayDirect(item) }
                                    )
                                }
                            }
                        }
                    }

                    if (libraries.isNotEmpty()) {
                        item {
                            SectionTitle("媒体库")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(libraries, key = { "lib_${it.id}" }) { lib ->
                                    LibraryCard(
                                        item = lib,
                                        serverUrl = session.serverUrl,
                                        serverType = session.serverType,
                                        onClick = { onOpenLibrary(lib) }
                                    )
                                }
                            }
                        }
                    }

                    if (latestItems.isNotEmpty()) {
                        item {
                            SectionTitle("最近添加")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(latestItems, key = { "latest_${it.id}" }) { item ->
                                    PosterCard(
                                        item = item,
                                        serverUrl = session.serverUrl,
                                        serverType = session.serverType,
                                        onFocused = { focusedHeroCandidate = item },
                                        onClick = { onOpenDetail(item) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        if (showExitDialog) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x8806090F))
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .liquidGlass(shape = RoundedCornerShape(22.dp), tone = GlassTone.MODAL, borderWidth = 1.25.dp)
                        .padding(horizontal = 36.dp, vertical = 30.dp)
                ) {
                    Text(
                        text = "退出 Lumina TV？",
                        color = LuminaColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "按确认退出应用，按返回继续浏览",
                        color = LuminaColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(22.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LuminaButton(
                            text = "确认退出",
                            primary = true,
                            modifier = Modifier.focusRequester(exitConfirmFocus),
                            onClick = { (context as? Activity)?.finish() }
                        )
                        LuminaButton(
                            text = "取消",
                            onClick = { showExitDialog = false }
                        )
                    }
                }
            }
        }
    }
}

private val HeroHorizScrim = Brush.horizontalGradient(
    0f to Color(0xEE0B0E14),
    0.55f to Color(0x990B0E14),
    1f to Color(0x220B0E14)
)
private val HeroVertScrim = Brush.verticalGradient(
    0f to Color(0x660B0E14),
    0.45f to Color.Transparent,
    1f to LuminaColors.Bg
)

@Composable
private fun HomeHeroBackdrop(
    heroItem: EmbyItem?,
    serverUrl: String,
    serverType: String = "emby"
) {
    Crossfade(
        targetState = heroItem,
        animationSpec = tween(360),
        label = "heroBackdrop",
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
    ) { target ->
        val bgUrl = remember(target?.id, serverUrl, serverType) {
            val pair = target?.primaryBackdropTarget
            if (pair != null) {
                EmbyApiClient.buildImageUrl(serverUrl, pair.first, pair.second, "Backdrop", 1280, serverType)
            } else null
        }
        Box(Modifier.fillMaxSize()) {
            if (bgUrl != null) {
                AsyncImage(
                    model = bgUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(Modifier.fillMaxSize().background(HeroHorizScrim))
            Box(Modifier.fillMaxSize().background(HeroVertScrim))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeHeroInfo(hero: EmbyItem) {
    Column(
        modifier = Modifier
            .fillMaxWidth(0.56f)
            .padding(start = 44.dp, top = 8.dp, bottom = 14.dp)
    ) {
        Text(
            text = hero.displayTitle,
            color = LuminaColors.TextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            hero.displaySubtitle?.let { SpecBadge(it, accent = true) }
            hero.communityRating?.takeIf { it > 0 }?.let {
                SpecBadge("★ %.1f".format(it))
            }
            hero.mediaBadges.take(3).forEach { SpecBadge(it) }
        }
        if (!hero.overview.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = hero.overview,
                color = Color(0xFFCBD5E1),
                fontSize = 12.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = LuminaColors.TextPrimary,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 44.dp, vertical = 2.dp)
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopNavChip(text: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val chipShape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .clip(chipShape)
            .background(
                when {
                    focused -> Color(0x36FFFFFF)
                    selected -> Color(0x2E38BDF8)
                    else -> Color.Transparent
                }
            )
            .then(
                when {
                    focused -> Modifier.border(1.5.dp, LuminaGlass.RimFocused, chipShape)
                    selected -> Modifier.border(1.dp, LuminaGlass.RimPrimary, chipShape)
                    else -> Modifier
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            color = if (selected || focused) LuminaColors.TextPrimary else LuminaColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

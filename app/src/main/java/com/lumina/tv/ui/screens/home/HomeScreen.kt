package com.lumina.tv.ui.screens.home

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.ui.components.ContinueCard
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.components.PosterCard
import com.lumina.tv.ui.components.SpecBadge
import com.lumina.tv.ui.icons.LuminaIcons
import com.lumina.tv.ui.theme.GlassTone
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.LuminaGlass
import com.lumina.tv.ui.theme.ambientBackdropBlur
import com.lumina.tv.ui.theme.liquidGlass
import com.lumina.tv.ui.theme.luminaAmbientBackdrop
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
    onOpenLibraries: () -> Unit,
    onOpenLibrary: (EmbyItem) -> Unit,
    onOpenDiscover: () -> Unit = {},
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val exitConfirmFocus = remember { FocusRequester() }
    var showExitDialog by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var resumeItems by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var recommendedItems by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var randomItems by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var favoriteItems by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var latestItems by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var libraryShelves by remember { mutableStateOf<List<Pair<EmbyItem, List<EmbyItem>>>>(emptyList()) }

    var focusedHeroCandidate by remember { mutableStateOf<EmbyItem?>(null) }
    var heroItem by remember { mutableStateOf<EmbyItem?>(null) }
    var clockText by remember { mutableStateOf("") }

    val isScrolledDown by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120
        }
    }
    val scrollDimAlpha by animateFloatAsState(
        targetValue = if (isScrolledDown) 0.62f else 0f,
        animationSpec = tween(260),
        label = "heroScrollDim"
    )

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
                    val recD = async { runCatching { embyApi.getRecommendedItems(session, limit = 18) }.getOrDefault(emptyList()) }
                    val viewsD = async { runCatching { embyApi.getViews(session) }.getOrDefault(emptyList()) }
                    val latestD = async { embyApi.getLatestItems(session, limit = 24) }
                    listOf(resD.await(), recD.await(), viewsD.await(), latestD.await())
                }
            }.onSuccess { result ->
                @Suppress("UNCHECKED_CAST")
                val res = result[0] as List<EmbyItem>
                @Suppress("UNCHECKED_CAST")
                val rec = result[1] as List<EmbyItem>
                @Suppress("UNCHECKED_CAST")
                val views = result[2] as List<EmbyItem>
                @Suppress("UNCHECKED_CAST")
                val latest = result[3] as List<EmbyItem>

                resumeItems = res
                recommendedItems = rec
                latestItems = latest
                val initialHero = res.firstOrNull() ?: rec.firstOrNull() ?: latest.firstOrNull() ?: heroItem
                heroItem = initialHero
                focusedHeroCandidate = initialHero
                loading = false

                // Phase 2: fill lower poster shelves asynchronously so cold launch stays instant
                launch {
                    val (rand, fav, shelves) = coroutineScope {
                        val randD = async {
                            runCatching { embyApi.getRandomDiscoverItems(session, limit = 18) }.getOrDefault(emptyList())
                        }
                        val favD = async {
                            runCatching { embyApi.getFavoriteItems(session, limit = 18) }.getOrDefault(emptyList())
                        }
                        val shelfDefs = views.take(4).map { lib ->
                            async {
                                val items = runCatching {
                                    embyApi.getLibraryItems(
                                        session = session,
                                        parentId = lib.id,
                                        startIndex = 0,
                                        limit = 16,
                                        sortBy = "DateCreated,SortName",
                                        sortOrder = "Descending"
                                    ).items
                                }.getOrDefault(emptyList())
                                lib to items
                            }
                        }
                        Triple(
                            randD.await(),
                            favD.await(),
                            shelfDefs.map { it.await() }.filter { it.second.isNotEmpty() }
                        )
                    }
                    randomItems = rand
                    favoriteItems = fav
                    libraryShelves = shelves
                }
            }.onFailure { err ->
                errorMsg = err.message ?: "无法连接到媒体服务器"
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
        // Blur wrapper so Exit modal cleanly blurs the full-bleed backdrop on Android 12+
        Box(
            modifier = Modifier
                .fillMaxSize()
                .ambientBackdropBlur(enabled = showExitDialog, radius = 16.dp)
        ) {
            // Full-bleed Hero Backdrop spanning the entire TV screen
            HomeHeroBackdrop(
                heroItem = heroItem,
                serverUrl = session.serverUrl,
                serverType = session.serverType,
                scrollDimAlpha = scrollDimAlpha
            )

            if (errorMsg != null) {
                Column(Modifier.fillMaxSize()) {
                    HomeTopBar(
                        username = session.username,
                        clockText = clockText,
                        onRefresh = { loadHome() },
                        onOpenLibraries = onOpenLibraries,
                        onOpenDiscover = onOpenDiscover,
                        onOpenSearch = onOpenSearch,
                        onOpenSettings = onOpenSettings
                    )
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(errorMsg!!, color = LuminaColors.Danger, fontSize = 16.sp)
                            Spacer(Modifier.height(14.dp))
                            LuminaButton("重试连接", primary = true, onClick = { loadHome() })
                        }
                    }
                }
            } else if (loading && resumeItems.isEmpty() && recommendedItems.isEmpty() && latestItems.isEmpty()) {
                Column(Modifier.fillMaxSize()) {
                    HomeTopBar(
                        username = session.username,
                        clockText = clockText,
                        onRefresh = { loadHome() },
                        onOpenLibraries = onOpenLibraries,
                        onOpenDiscover = onOpenDiscover,
                        onOpenSearch = onOpenSearch,
                        onOpenSettings = onOpenSettings
                    )
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("正在加载媒体库…", color = LuminaColors.TextSecondary, fontSize = 16.sp)
                    }
                }
            } else {
                val usingRecAsPrimaryShelf = resumeItems.isEmpty() && recommendedItems.isNotEmpty()
                val usingLatestAsPrimaryShelf = resumeItems.isEmpty() && recommendedItems.isEmpty() && latestItems.isNotEmpty()

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val screenHeight = maxHeight

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 42.dp)
                    ) {
                        // First full-screen viewport: floating top nav, spacious hero backdrop, bottom-pinned shelf
                        item(key = "hero_viewport") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(screenHeight),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                HomeTopBar(
                                    username = session.username,
                                    clockText = clockText,
                                    onRefresh = { loadHome() },
                                    onOpenLibraries = onOpenLibraries,
                                    onOpenDiscover = onOpenDiscover,
                                    onOpenSearch = onOpenSearch,
                                    onOpenSettings = onOpenSettings
                                )

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 18.dp)
                                ) {
                                    heroItem?.let { hero -> HomeHeroInfo(hero) }
                                    Spacer(Modifier.height(10.dp))

                                    when {
                                        resumeItems.isNotEmpty() -> {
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
                                        usingRecAsPrimaryShelf -> {
                                            SectionTitle("为你推荐")
                                            LazyRow(
                                                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                                            ) {
                                                items(recommendedItems, key = { "hero_rec_${it.id}" }) { item ->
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
                                        usingLatestAsPrimaryShelf -> {
                                            SectionTitle("最近添加")
                                            LazyRow(
                                                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                                            ) {
                                                items(latestItems, key = { "hero_latest_${it.id}" }) { item ->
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

                        // Lower poster shelves: recommendations, random discovery, favorites, latest, per-library posters
                        if (!usingRecAsPrimaryShelf && recommendedItems.isNotEmpty()) {
                            item(key = "shelf_recommended") {
                                PosterShelf(
                                    title = "为你推荐 · 高分口碑",
                                    items = recommendedItems,
                                    keyPrefix = "rec",
                                    serverUrl = session.serverUrl,
                                    serverType = session.serverType,
                                    onFocused = { focusedHeroCandidate = it },
                                    onOpenDetail = onOpenDetail
                                )
                            }
                        }

                        if (randomItems.isNotEmpty()) {
                            item(key = "shelf_random") {
                                PosterShelf(
                                    title = "猜你想看 · 随机发现",
                                    items = randomItems,
                                    keyPrefix = "rand",
                                    serverUrl = session.serverUrl,
                                    serverType = session.serverType,
                                    onFocused = { focusedHeroCandidate = it },
                                    onOpenDetail = onOpenDetail
                                )
                            }
                        }

                        if (favoriteItems.isNotEmpty()) {
                            item(key = "shelf_favorites") {
                                PosterShelf(
                                    title = "我的收藏",
                                    items = favoriteItems,
                                    keyPrefix = "fav",
                                    serverUrl = session.serverUrl,
                                    serverType = session.serverType,
                                    onFocused = { focusedHeroCandidate = it },
                                    onOpenDetail = onOpenDetail
                                )
                            }
                        }

                        if (!usingLatestAsPrimaryShelf && latestItems.isNotEmpty()) {
                            item(key = "shelf_latest") {
                                PosterShelf(
                                    title = "最近添加",
                                    items = latestItems,
                                    keyPrefix = "latest",
                                    serverUrl = session.serverUrl,
                                    serverType = session.serverType,
                                    onFocused = { focusedHeroCandidate = it },
                                    onOpenDetail = onOpenDetail
                                )
                            }
                        }

                        libraryShelves.forEach { (lib, items) ->
                            item(key = "shelf_lib_${lib.id}") {
                                PosterShelf(
                                    title = lib.name,
                                    items = items,
                                    keyPrefix = "lib_${lib.id}",
                                    serverUrl = session.serverUrl,
                                    serverType = session.serverType,
                                    onFocused = { focusedHeroCandidate = it },
                                    onOpenDetail = onOpenDetail,
                                    onSeeAll = { onOpenLibrary(lib) }
                                )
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeTopBar(
    username: String,
    clockText: String,
    onRefresh: () -> Unit,
    onOpenLibraries: () -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 44.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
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
            TopNavChip(text = "首页", selected = true, onClick = onRefresh)
            TopNavChip(text = "媒体库", selected = false, onClick = onOpenLibraries)
            TopNavChip(text = "分类", selected = false, onClick = onOpenDiscover)
            TopNavChip(text = "搜索", selected = false, onClick = onOpenSearch)
            TopNavChip(text = "刷新", selected = false, onClick = onRefresh)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .height(38.dp)
                    .liquidGlass(shape = RoundedCornerShape(22.dp), tone = GlassTone.SUBTLE)
                    .padding(horizontal = 16.dp)
            ) {
                Text(text = username, color = LuminaColors.TextSecondary, fontSize = 13.sp)
                Text(
                    text = clockText,
                    color = LuminaColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            SettingsGearButton(onClick = onOpenSettings)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsGearButton(onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.10f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "gearScale"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .liquidGlass(
                shape = CircleShape,
                tone = GlassTone.SUBTLE,
                focused = focused,
                borderWidth = if (focused) 2.dp else 1.dp
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = LuminaIcons.Settings,
            contentDescription = "设置",
            tint = if (focused) LuminaColors.Accent else LuminaColors.TextPrimary,
            modifier = Modifier.size(19.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PosterShelf(
    title: String,
    items: List<EmbyItem>,
    keyPrefix: String,
    serverUrl: String,
    serverType: String,
    onFocused: (EmbyItem) -> Unit,
    onOpenDetail: (EmbyItem) -> Unit,
    onSeeAll: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 22.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 44.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = LuminaColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (onSeeAll != null) {
                LuminaButton(
                    text = "查看全部 →",
                    compact = true,
                    onClick = onSeeAll
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 44.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(items, key = { "${keyPrefix}_${it.id}" }) { item ->
                PosterCard(
                    item = item,
                    serverUrl = serverUrl,
                    serverType = serverType,
                    onFocused = { onFocused(item) },
                    onClick = { onOpenDetail(item) }
                )
            }
        }
    }
}

private val HeroHorizScrim = Brush.horizontalGradient(
    0f to Color(0xDC080B12),
    0.42f to Color(0x78080B12),
    0.72f to Color(0x24080B12),
    1f to Color(0x12080B12)
)
private val HeroVertScrim = Brush.verticalGradient(
    0f to Color(0x52080B12),
    0.28f to Color.Transparent,
    0.58f to Color(0x4A080B12),
    0.82f to Color(0xBA080B12),
    1f to Color(0xF0080B12)
)

@Composable
private fun HomeHeroBackdrop(
    heroItem: EmbyItem?,
    serverUrl: String,
    serverType: String = "emby",
    scrollDimAlpha: Float = 0f
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Crossfade(
            targetState = heroItem,
            animationSpec = tween(360),
            label = "heroBackdrop",
            modifier = Modifier.fillMaxSize()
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
        if (scrollDimAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF080B12).copy(alpha = scrollDimAlpha))
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeHeroInfo(hero: EmbyItem) {
    Column(
        modifier = Modifier
            .fillMaxWidth(0.58f)
            .padding(start = 44.dp)
    ) {
        Text(
            text = hero.displayTitle,
            color = LuminaColors.TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(7.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            hero.displaySubtitle?.let { SpecBadge(it, accent = true, onVideo = true) }
            hero.communityRating?.takeIf { it > 0 }?.let {
                SpecBadge("★ %.1f".format(it), onVideo = true)
            }
            hero.genres.take(2).forEach { SpecBadge(it, onVideo = true) }
            hero.mediaBadges.take(2).forEach { SpecBadge(it, onVideo = true) }
        }
        if (!hero.overview.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = hero.overview,
                color = Color(0xFFDCE4F0),
                fontSize = 13.sp,
                lineHeight = 19.sp,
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
        fontSize = 16.sp,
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
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            color = if (selected || focused) LuminaColors.TextPrimary else LuminaColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

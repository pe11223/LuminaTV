package com.lumina.tv.ui.screens.discover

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.components.PosterCard
import com.lumina.tv.ui.theme.GlassTone
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.LuminaGlass
import com.lumina.tv.ui.theme.liquidGlass
import com.lumina.tv.ui.theme.luminaAmbientBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DiscoverViewModel : ViewModel() {
    var libraries by mutableStateOf<List<EmbyItem>>(emptyList())
    var selectedLibraryId by mutableStateOf<String?>(null)
    var genres by mutableStateOf<List<String>>(emptyList())
    var tags by mutableStateOf<List<String>>(emptyList())
    var selectedGenre by mutableStateOf<String?>(null)
    var selectedTag by mutableStateOf<String?>(null)
    var sortMode by mutableStateOf("DateCreated") // DateCreated, CommunityRating, ProductionYear, Random
    var items by mutableStateOf<List<EmbyItem>>(emptyList())
    var total by mutableIntStateOf(0)
    var loading by mutableStateOf(true)
    var filtersLoadedKey: String? = null
    var loadedKey: String? = null
    var lastClickedItemId by mutableStateOf<String?>(null)
    var pendingFocusRestore by mutableStateOf(false)
    var savedScrollIndex by mutableIntStateOf(0)
    var savedScrollOffset by mutableIntStateOf(0)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DiscoverScreen(
    session: ServerSession,
    embyApi: EmbyApiClient,
    onOpenDetail: (EmbyItem) -> Unit,
    onBack: () -> Unit,
    vm: DiscoverViewModel = viewModel()
) {
    val scope = rememberCoroutineScope()
    val restoreFocus = remember { FocusRequester() }
    var restoredFocused by remember(vm.lastClickedItemId, vm.pendingFocusRestore) { mutableStateOf(false) }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = vm.savedScrollIndex,
        initialFirstVisibleItemScrollOffset = vm.savedScrollOffset
    )

    fun loadItems(reset: Boolean = true, forceRandom: Boolean = false) {
        val targetKey = "${session.sessionKey}|${vm.selectedLibraryId}|${vm.selectedGenre}|${vm.selectedTag}|${vm.sortMode}"
        scope.launch {
            vm.loading = true
            val start = if (reset) 0 else vm.items.size
            val sortBy = when (vm.sortMode) {
                "CommunityRating" -> "CommunityRating,DateCreated"
                "ProductionYear" -> "ProductionYear,SortName"
                "Random" -> "Random"
                else -> "DateCreated,SortName"
            }
            val sortOrder = "Descending"
            runCatching {
                embyApi.getFilteredItems(
                    session = session,
                    parentId = vm.selectedLibraryId,
                    genre = vm.selectedGenre,
                    tag = vm.selectedTag,
                    startIndex = start,
                    limit = 50,
                    sortBy = sortBy,
                    sortOrder = sortOrder
                )
            }.onSuccess { resp ->
                vm.total = resp.totalRecordCount
                vm.items = if (reset) resp.items else vm.items + resp.items
                vm.loadedKey = targetKey
            }
            vm.loading = false
            if (forceRandom && reset) {
                gridState.scrollToItem(0)
            }
        }
    }

    fun resetScrollAndSelection() {
        vm.lastClickedItemId = null
        vm.pendingFocusRestore = false
        vm.savedScrollIndex = 0
        vm.savedScrollOffset = 0
        scope.launch { gridState.scrollToItem(0) }
    }

    // Load libraries once per session
    LaunchedEffect(session.sessionKey) {
        if (vm.libraries.isEmpty()) {
            runCatching { embyApi.getViews(session) }
                .onSuccess { vm.libraries = it }
        }
    }

    // Load genres & tags for the selected library scope (null = all libraries)
    LaunchedEffect(session.sessionKey, vm.selectedLibraryId) {
        val fKey = "${session.sessionKey}|${vm.selectedLibraryId}"
        if (vm.filtersLoadedKey != fKey) {
            val filters = runCatching {
                embyApi.getMediaFilters(session, parentId = vm.selectedLibraryId)
            }.getOrNull()
            if (filters != null) {
                vm.genres = filters.genres
                vm.tags = filters.tags
                if (vm.selectedGenre != null && !filters.genres.contains(vm.selectedGenre)) {
                    vm.selectedGenre = null
                }
                if (vm.selectedTag != null && !filters.tags.contains(vm.selectedTag)) {
                    vm.selectedTag = null
                }
                vm.filtersLoadedKey = fKey
            }
        }
    }

    // Load filtered poster grid whenever scope, genre, tag, or sort changes
    LaunchedEffect(session.sessionKey, vm.selectedLibraryId, vm.selectedGenre, vm.selectedTag, vm.sortMode) {
        val targetKey = "${session.sessionKey}|${vm.selectedLibraryId}|${vm.selectedGenre}|${vm.selectedTag}|${vm.sortMode}"
        if (vm.loadedKey != targetKey) {
            loadItems(reset = true)
        }
    }

    // Restore focus & scroll position after returning from DetailScreen
    LaunchedEffect(vm.pendingFocusRestore, vm.items.size) {
        if (!vm.pendingFocusRestore) return@LaunchedEffect
        val targetId = vm.lastClickedItemId ?: run {
            vm.pendingFocusRestore = false
            return@LaunchedEffect
        }
        val idx = vm.items.indexOfFirst { it.id == targetId }
        if (idx < 0) return@LaunchedEffect

        delay(50)
        if (gridState.layoutInfo.visibleItemsInfo.none { it.key == targetId }) {
            gridState.scrollToItem(idx)
            delay(40)
        }
        repeat(12) {
            if (restoredFocused) {
                vm.pendingFocusRestore = false
                return@LaunchedEffect
            }
            runCatching { restoreFocus.requestFocus() }
            delay(40)
        }
        vm.pendingFocusRestore = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .luminaAmbientBackdrop()
            .padding(horizontal = 44.dp, vertical = 20.dp)
    ) {
        // Header + Sort controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                LuminaButton("返回", onClick = onBack)
                Column {
                    Text(
                        text = "分类发现",
                        color = LuminaColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "共 ${vm.total} 项",
                        color = LuminaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "DateCreated" to "最近添加",
                    "CommunityRating" to "高分口碑",
                    "ProductionYear" to "年份",
                    "Random" to "随机"
                ).forEach { (mode, label) ->
                    LuminaButton(
                        text = label,
                        primary = vm.sortMode == mode,
                        compact = true,
                        onClick = {
                            if (vm.sortMode != mode || mode == "Random") {
                                vm.sortMode = mode
                                resetScrollAndSelection()
                                if (mode == "Random") {
                                    vm.loadedKey = null
                                    loadItems(reset = true, forceRandom = true)
                                }
                            }
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Library scope chips
        if (vm.libraries.size > 1) {
            FilterStripRow(label = "范围") {
                item(key = "lib_all") {
                    DiscoverFilterChip(
                        text = "全部",
                        selected = vm.selectedLibraryId == null,
                        onClick = {
                            if (vm.selectedLibraryId != null) {
                                vm.selectedLibraryId = null
                                resetScrollAndSelection()
                            }
                        }
                    )
                }
                items(vm.libraries, key = { "lib_${it.id}" }) { lib ->
                    DiscoverFilterChip(
                        text = lib.name,
                        selected = vm.selectedLibraryId == lib.id,
                        onClick = {
                            if (vm.selectedLibraryId != lib.id) {
                                vm.selectedLibraryId = lib.id
                                resetScrollAndSelection()
                            }
                        }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Genre filter chips
        if (vm.genres.isNotEmpty()) {
            FilterStripRow(label = "类型") {
                item(key = "genre_all") {
                    DiscoverFilterChip(
                        text = "全部类型",
                        selected = vm.selectedGenre == null,
                        onClick = {
                            if (vm.selectedGenre != null) {
                                vm.selectedGenre = null
                                resetScrollAndSelection()
                            }
                        }
                    )
                }
                items(vm.genres, key = { "genre_$it" }) { genre ->
                    DiscoverFilterChip(
                        text = genre,
                        selected = vm.selectedGenre == genre,
                        onClick = {
                            vm.selectedGenre = if (vm.selectedGenre == genre) null else genre
                            resetScrollAndSelection()
                        }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Tag filter chips (auto-hidden when the server has no Tags configured)
        if (vm.tags.isNotEmpty()) {
            FilterStripRow(label = "标签") {
                item(key = "tag_all") {
                    DiscoverFilterChip(
                        text = "全部标签",
                        selected = vm.selectedTag == null,
                        onClick = {
                            if (vm.selectedTag != null) {
                                vm.selectedTag = null
                                resetScrollAndSelection()
                            }
                        }
                    )
                }
                items(vm.tags, key = { "tag_$it" }) { tag ->
                    DiscoverFilterChip(
                        text = tag,
                        selected = vm.selectedTag == tag,
                        onClick = {
                            vm.selectedTag = if (vm.selectedTag == tag) null else tag
                            resetScrollAndSelection()
                        }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(6.dp))

        when {
            vm.loading && vm.items.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("正在筛选片单…", color = LuminaColors.TextSecondary, fontSize = 15.sp)
                }
            }
            vm.items.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("当前筛选条件下暂无内容", color = LuminaColors.TextMuted, fontSize = 15.sp)
                }
            }
            else -> {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(5),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(bottom = 32.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(vm.items, key = { it.id }) { item ->
                        PosterCard(
                            item = item,
                            serverUrl = session.serverUrl,
                            serverType = session.serverType,
                            focusRequester = if (item.id == vm.lastClickedItemId) restoreFocus else null,
                            onFocused = {
                                if (item.id == vm.lastClickedItemId) restoredFocused = true
                            },
                            onClick = {
                                vm.lastClickedItemId = item.id
                                vm.pendingFocusRestore = true
                                vm.savedScrollIndex = gridState.firstVisibleItemIndex
                                vm.savedScrollOffset = gridState.firstVisibleItemScrollOffset
                                onOpenDetail(item)
                            }
                        )
                    }
                    if (vm.items.size < vm.total) {
                        item {
                            LuminaButton(
                                text = if (vm.loading) "加载中…" else "加载更多",
                                onClick = { if (!vm.loading) loadItems(reset = false) }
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
private fun FilterStripRow(
    label: String,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            color = LuminaColors.TextMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
            content = content
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DiscoverFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .liquidGlass(
                shape = shape,
                tone = if (selected) GlassTone.PRIMARY else GlassTone.SUBTLE,
                focused = focused,
                borderWidth = if (focused) 2.dp else 1.dp
            )
            .then(
                if (!focused && selected) Modifier.border(1.dp, LuminaGlass.RimPrimary, shape) else Modifier
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            color = if (selected) LuminaColors.AccentOn else LuminaColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

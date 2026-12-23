package com.lumina.tv.ui.screens.search

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.data.emby.IndexedMediaItem
import com.lumina.tv.data.emby.SearchMatcher
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.data.store.ServerStore
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.components.PosterCard
import com.lumina.tv.ui.components.TvKeyboardMode
import com.lumina.tv.ui.components.TvOnScreenKeyboard
import com.lumina.tv.ui.theme.GlassTone
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.liquidGlass
import com.lumina.tv.ui.theme.luminaAmbientBackdrop
import com.lumina.tv.ui.theme.tvFocusHighlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SearchFilter(val label: String, val includeTypes: String, val catalogTypes: Set<String>?) {
    ALL("全部", "Movie,Series,Episode", setOf("Movie", "Series")),
    SERIES("剧集", "Series", setOf("Series")),
    MOVIE("电影", "Movie", setOf("Movie")),
    EPISODE("单集", "Episode", null)
}

class SearchViewModel : ViewModel() {
    var query by mutableStateOf("")
    var filter by mutableStateOf(SearchFilter.ALL)
    var results by mutableStateOf<List<EmbyItem>>(emptyList())
    var latestItems by mutableStateOf<List<EmbyItem>>(emptyList())
    var indexedCatalog by mutableStateOf<List<IndexedMediaItem>>(emptyList())
    var catalogSessionKey: String? = null
    var lastSearchKey: String? = null
    var searching by mutableStateOf(false)
    var searchError by mutableStateOf<String?>(null)
    var lastClickedItemId by mutableStateOf<String?>(null)
    var pendingFocusRestore by mutableStateOf(false)
    var savedScrollIndex by mutableIntStateOf(0)
    var savedScrollOffset by mutableIntStateOf(0)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SearchScreen(
    session: ServerSession,
    embyApi: EmbyApiClient,
    store: ServerStore,
    onOpenDetail: (EmbyItem) -> Unit,
    onPlayEpisode: (EmbyItem) -> Unit,
    onBack: () -> Unit,
    localCatalogSearchEnabled: Boolean = true,
    vm: SearchViewModel = viewModel()
) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val inputFocus = remember { FocusRequester() }
    val kbFocus = remember { FocusRequester() }
    val restoreFocus = remember { FocusRequester() }
    var showSoftKeyboard by remember { mutableStateOf(false) }
    var restoredFocused by remember(vm.lastClickedItemId, vm.pendingFocusRestore) { mutableStateOf(false) }
    val recentSearches by store.recentSearchesFlow.collectAsState(initial = emptyList())
    var inputFocused by remember { mutableStateOf(false) }

    BackHandler(enabled = showSoftKeyboard) {
        showSoftKeyboard = false
    }

    LaunchedEffect(showSoftKeyboard) {
        if (showSoftKeyboard) {
            keyboard?.hide()
            delay(50)
            runCatching { kbFocus.requestFocus() }
        }
    }

    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = vm.savedScrollIndex,
        initialFirstVisibleItemScrollOffset = vm.savedScrollOffset
    )

    LaunchedEffect(session.serverUrl, session.userId, localCatalogSearchEnabled) {
        val key = "${session.serverUrl}|${session.userId}|$localCatalogSearchEnabled"
        if (vm.catalogSessionKey != key) {
            coroutineScope {
                val latestDef = async {
                    runCatching { embyApi.getLatestItems(session, limit = 15) }.getOrDefault(emptyList())
                }
                val catalogDef: kotlinx.coroutines.Deferred<List<EmbyItem>>? = if (localCatalogSearchEnabled) {
                    async<List<EmbyItem>> {
                        runCatching { embyApi.getSearchCatalog(session) }.getOrDefault(emptyList())
                    }
                } else null
                val latest = latestDef.await()
                val rawCatalog = catalogDef?.await().orEmpty()
                if (latest.isNotEmpty()) vm.latestItems = latest
                vm.indexedCatalog = if (localCatalogSearchEnabled && rawCatalog.isNotEmpty()) {
                    withContext(Dispatchers.Default) {
                        SearchMatcher.indexCatalog(rawCatalog)
                    }
                } else {
                    emptyList()
                }
                vm.catalogSessionKey = key
                vm.lastSearchKey = null
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!vm.pendingFocusRestore && vm.query.isBlank()) {
            delay(80)
            runCatching { inputFocus.requestFocus() }
        }
    }

    suspend fun runHybridSearch(trimmed: String, activeFilter: SearchFilter, saveHistory: Boolean) {
        val searchKey = "$trimmed|${activeFilter.name}|${vm.indexedCatalog.size}"
        vm.searching = true
        vm.searchError = null

        val localHits = if (localCatalogSearchEnabled && activeFilter.catalogTypes != null && vm.indexedCatalog.isNotEmpty()) {
            withContext(Dispatchers.Default) {
                SearchMatcher.search(
                    catalog = vm.indexedCatalog,
                    rawQuery = trimmed,
                    allowedTypes = activeFilter.catalogTypes,
                    limit = 36
                )
            }
        } else {
            emptyList()
        }

        // Show local fuzzy/Pinyin hits immediately without waiting on network
        if (localHits.isNotEmpty()) {
            vm.results = localHits
        }

        val shouldQueryServer = activeFilter == SearchFilter.EPISODE ||
            activeFilter == SearchFilter.ALL ||
            localHits.isEmpty()

        if (shouldQueryServer) {
            val remoteResult = runCatching {
                embyApi.searchItems(
                    session = session,
                    query = trimmed,
                    includeTypes = activeFilter.includeTypes,
                    limit = 36
                )
            }
            remoteResult.onSuccess { remoteHits ->
                val merged = LinkedHashMap<String, EmbyItem>(localHits.size + remoteHits.size)
                for (item in localHits) merged[item.id] = item
                for (item in remoteHits) merged.putIfAbsent(item.id, item)
                vm.results = merged.values.take(48)
                vm.lastSearchKey = searchKey
                if (saveHistory) store.addRecentSearch(trimmed)
            }.onFailure { err ->
                if (localHits.isEmpty()) {
                    vm.searchError = err.message ?: "搜索失败"
                } else {
                    vm.lastSearchKey = searchKey
                    if (saveHistory) store.addRecentSearch(trimmed)
                }
            }
        } else {
            vm.results = localHits
            vm.lastSearchKey = searchKey
            if (saveHistory) store.addRecentSearch(trimmed)
        }
        vm.searching = false
    }

    fun executeSearchNow(term: String, saveHistory: Boolean) {
        val trimmed = term.trim()
        if (trimmed.isEmpty()) {
            vm.results = emptyList()
            vm.searchError = null
            vm.searching = false
            vm.lastSearchKey = null
            return
        }
        scope.launch {
            runHybridSearch(trimmed, vm.filter, saveHistory)
        }
    }

    // 150ms debounced instant search (local fuzzy/Pinyin runs in <5ms)
    LaunchedEffect(vm.query, vm.filter, vm.indexedCatalog.size) {
        val trimmed = vm.query.trim()
        if (trimmed.isEmpty()) {
            vm.results = emptyList()
            vm.searchError = null
            vm.searching = false
            vm.lastSearchKey = null
            return@LaunchedEffect
        }
        val key = "$trimmed|${vm.filter.name}|${vm.indexedCatalog.size}"
        if (vm.lastSearchKey == key && vm.results.isNotEmpty()) {
            return@LaunchedEffect
        }
        delay(150)
        runHybridSearch(trimmed, vm.filter, saveHistory = false)
    }

    val activeItems = if (vm.query.isBlank()) vm.latestItems else vm.results
    LaunchedEffect(vm.pendingFocusRestore, activeItems.size, vm.query) {
        if (!vm.pendingFocusRestore) return@LaunchedEffect
        val targetId = vm.lastClickedItemId ?: run {
            vm.pendingFocusRestore = false
            return@LaunchedEffect
        }
        val idx = activeItems.indexOfFirst { it.id == targetId }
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

    fun onItemClicked(item: EmbyItem) {
        vm.lastClickedItemId = item.id
        vm.pendingFocusRestore = true
        vm.savedScrollIndex = gridState.firstVisibleItemIndex
        vm.savedScrollOffset = gridState.firstVisibleItemScrollOffset
        if (vm.query.isNotBlank()) {
            scope.launch { store.addRecentSearch(vm.query.trim()) }
        }
        if (item.type == "Episode") {
            onPlayEpisode(item)
        } else {
            onOpenDetail(item)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .luminaAmbientBackdrop()
            .padding(horizontal = 44.dp, vertical = 22.dp)
    ) {
        // Header row: Back + Title + Filter chips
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
                Text(
                    text = "搜索媒体库",
                    color = LuminaColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchFilter.entries.forEach { f ->
                    LuminaButton(
                        text = f.label,
                        primary = f == vm.filter,
                        onClick = {
                            if (vm.filter != f) {
                                vm.filter = f
                                vm.lastSearchKey = null
                            }
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Search input row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = vm.query,
                onValueChange = { vm.query = it },
                singleLine = true,
                textStyle = TextStyle(color = LuminaColors.TextPrimary, fontSize = 16.sp),
                placeholder = {
                    Text(
                        text = if (localCatalogSearchEnabled) {
                            "输入片名、模糊词或拼音首字母…"
                        } else {
                            "输入片名或关键词（服务端搜索）…"
                        },
                        color = LuminaColors.TextMuted,
                        fontSize = 15.sp
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboard?.hide()
                        executeSearchNow(vm.query, saveHistory = true)
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = LuminaColors.Surface,
                    unfocusedContainerColor = LuminaColors.Surface,
                    focusedBorderColor = LuminaColors.Accent,
                    unfocusedBorderColor = LuminaColors.SurfaceBorder,
                    cursorColor = LuminaColors.Accent,
                    focusedTextColor = LuminaColors.TextPrimary,
                    unfocusedTextColor = LuminaColors.TextPrimary
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(inputFocus)
                    .onFocusChanged { inputFocused = it.isFocused }
                    .then(
                        if (inputFocused) {
                            Modifier.border(1.5.dp, LuminaColors.Accent, RoundedCornerShape(10.dp))
                        } else {
                            Modifier
                        }
                    )
            )
            LuminaButton(
                text = if (showSoftKeyboard) "收起键盘" else "小键盘",
                primary = showSoftKeyboard,
                onClick = { showSoftKeyboard = !showSoftKeyboard }
            )
            LuminaButton(
                text = "搜索",
                primary = !showSoftKeyboard,
                onClick = {
                    keyboard?.hide()
                    showSoftKeyboard = false
                    executeSearchNow(vm.query, saveHistory = true)
                }
            )
            if (vm.query.isNotEmpty()) {
                LuminaButton(
                    text = "清空",
                    onClick = {
                        vm.query = ""
                        vm.results = emptyList()
                        vm.searchError = null
                        vm.lastSearchKey = null
                        vm.lastClickedItemId = null
                        vm.pendingFocusRestore = false
                        runCatching { inputFocus.requestFocus() }
                    }
                )
            }
        }

        if (showSoftKeyboard) {
            Spacer(Modifier.height(10.dp))
            TvOnScreenKeyboard(
                mode = TvKeyboardMode.SEARCH,
                actionLabel = "搜索",
                firstKeyFocus = kbFocus,
                onInsert = { text -> vm.query += text },
                onBackspace = { if (vm.query.isNotEmpty()) vm.query = vm.query.dropLast(1) },
                onClear = {
                    vm.query = ""
                    vm.results = emptyList()
                    vm.searchError = null
                    vm.lastSearchKey = null
                },
                onAction = {
                    showSoftKeyboard = false
                    executeSearchNow(vm.query, saveHistory = true)
                },
                onDismiss = { showSoftKeyboard = false }
            )
            Spacer(Modifier.height(10.dp))
        } else {
            Spacer(Modifier.height(14.dp))
        }

        if (vm.query.isBlank()) {
            if (recentSearches.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "最近搜索",
                        color = LuminaColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    HistoryChip(
                        text = "清空历史",
                        muted = true,
                        onClick = { scope.launch { store.clearRecentSearches() } }
                    )
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(recentSearches, key = { it }) { term ->
                        HistoryChip(
                            text = term,
                            onClick = {
                                vm.query = term
                                executeSearchNow(term, saveHistory = true)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
            }

            Text(
                text = "推荐与最近更新",
                color = LuminaColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(5),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(vm.latestItems, key = { it.id }) { item ->
                    PosterCard(
                        item = item,
                        serverUrl = session.serverUrl,
                        serverType = session.serverType,
                        focusRequester = if (item.id == vm.lastClickedItemId) restoreFocus else null,
                        onFocused = {
                            if (item.id == vm.lastClickedItemId) restoredFocused = true
                        },
                        onClick = { onItemClicked(item) }
                    )
                }
            }
        } else {
            val statusText = when {
                vm.searching && vm.results.isEmpty() -> "正在搜索…"
                vm.searchError != null -> "搜索出错：${vm.searchError}"
                vm.results.isEmpty() -> "未找到匹配内容"
                else -> "找到 ${vm.results.size} 条结果"
            }
            Text(
                text = statusText,
                color = if (vm.searchError != null) LuminaColors.Danger else LuminaColors.TextSecondary,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(10.dp))

            if (vm.results.isEmpty() && !vm.searching) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (vm.searchError != null) vm.searchError.orEmpty() else "试试模糊关键词或拼音首字母吧",
                        color = LuminaColors.TextMuted,
                        fontSize = 15.sp
                    )
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(5),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(vm.results, key = { it.id }) { item ->
                        PosterCard(
                            item = item,
                            serverUrl = session.serverUrl,
                            serverType = session.serverType,
                            focusRequester = if (item.id == vm.lastClickedItemId) restoreFocus else null,
                            onFocused = {
                                if (item.id == vm.lastClickedItemId) restoredFocused = true
                            },
                            onClick = { onItemClicked(item) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HistoryChip(
    text: String,
    muted: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .liquidGlass(
                shape = RoundedCornerShape(18.dp),
                tone = GlassTone.SUBTLE,
                focused = focused,
                borderWidth = if (focused) 2.dp else 1.dp
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = text,
            color = when {
                focused -> LuminaColors.Accent
                muted -> LuminaColors.TextMuted
                else -> LuminaColors.TextPrimary
            },
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

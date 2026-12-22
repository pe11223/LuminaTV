package com.lumina.tv.ui.screens.search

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
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.data.store.ServerStore
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.components.PosterCard
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.tvFocusHighlight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SearchFilter(val label: String, val includeTypes: String) {
    ALL("全部", "Movie,Series,Episode"),
    SERIES("剧集", "Series"),
    MOVIE("电影", "Movie"),
    EPISODE("单集", "Episode")
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SearchScreen(
    session: ServerSession,
    embyApi: EmbyApiClient,
    store: ServerStore,
    onOpenDetail: (EmbyItem) -> Unit,
    onPlayEpisode: (EmbyItem) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val inputFocus = remember { FocusRequester() }
    val recentSearches by store.recentSearchesFlow.collectAsState(initial = emptyList())

    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SearchFilter.ALL) }
    var results by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var latestItems by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var inputFocused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching {
            embyApi.getLatestItems(session, limit = 15)
        }.onSuccess { latestItems = it }
        delay(80)
        runCatching { inputFocus.requestFocus() }
    }

    fun executeSearchNow(term: String, saveHistory: Boolean) {
        val trimmed = term.trim()
        if (trimmed.isEmpty()) {
            results = emptyList()
            searchError = null
            searching = false
            return
        }
        scope.launch {
            searching = true
            searchError = null
            runCatching {
                embyApi.searchItems(
                    session = session,
                    query = trimmed,
                    includeTypes = filter.includeTypes,
                    limit = 36
                )
            }.onSuccess { list ->
                results = list
                if (saveHistory) {
                    store.addRecentSearch(trimmed)
                }
            }.onFailure { err ->
                searchError = err.message ?: "搜索失败"
            }
            searching = false
        }
    }

    // 350ms debounced instant search
    LaunchedEffect(query, filter) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            results = emptyList()
            searchError = null
            searching = false
            return@LaunchedEffect
        }
        delay(350)
        searching = true
        searchError = null
        runCatching {
            embyApi.searchItems(
                session = session,
                query = trimmed,
                includeTypes = filter.includeTypes,
                limit = 36
            )
        }.onSuccess { list ->
            results = list
        }.onFailure { err ->
            searchError = err.message ?: "搜索失败"
        }
        searching = false
    }

    fun onItemClicked(item: EmbyItem) {
        if (query.isNotBlank()) {
            scope.launch { store.addRecentSearch(query.trim()) }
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
            .background(LuminaColors.Bg)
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
                        primary = f == filter,
                        onClick = { filter = f }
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
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = LuminaColors.TextPrimary, fontSize = 16.sp),
                placeholder = {
                    Text(
                        text = "输入片名、番剧名或关键词…",
                        color = LuminaColors.TextMuted,
                        fontSize = 15.sp
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboard?.hide()
                        executeSearchNow(query, saveHistory = true)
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
                text = "搜索",
                primary = true,
                onClick = {
                    keyboard?.hide()
                    executeSearchNow(query, saveHistory = true)
                }
            )
            if (query.isNotEmpty()) {
                LuminaButton(
                    text = "清空",
                    onClick = {
                        query = ""
                        results = emptyList()
                        searchError = null
                        runCatching { inputFocus.requestFocus() }
                    }
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        if (query.isBlank()) {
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
                                query = term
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
                columns = GridCells.Fixed(5),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(latestItems, key = { it.id }) { item ->
                    PosterCard(
                        item = item,
                        serverUrl = session.serverUrl,
                        onClick = { onItemClicked(item) }
                    )
                }
            }
        } else {
            val statusText = when {
                searching -> "正在搜索…"
                searchError != null -> "搜索出错：$searchError"
                results.isEmpty() -> "未找到匹配内容"
                else -> "找到 ${results.size} 条结果"
            }
            Text(
                text = statusText,
                color = if (searchError != null) LuminaColors.Danger else LuminaColors.TextSecondary,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(10.dp))

            if (results.isEmpty() && !searching) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (searchError != null) searchError.orEmpty() else "换个关键词试试吧",
                        color = LuminaColors.TextMuted,
                        fontSize = 15.sp
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(results, key = { it.id }) { item ->
                        PosterCard(
                            item = item,
                            serverUrl = session.serverUrl,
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
            .tvFocusHighlight(focused, RoundedCornerShape(16.dp), scale = 1.05f, borderWidth = 2.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) Color(0xFF263552) else LuminaColors.Surface)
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

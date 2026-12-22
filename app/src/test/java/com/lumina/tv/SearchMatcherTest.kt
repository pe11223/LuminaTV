package com.lumina.tv

import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.data.emby.SearchMatcher
import com.lumina.tv.ui.screens.settings.formatStorageBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchMatcherTest {
    private val sampleItems = listOf(
        EmbyItem(id = "1", name = "冰剑的魔术师将要统一世界", type = "Series"),
        EmbyItem(id = "2", name = "花织同学转生后还是想干架", type = "Series"),
        EmbyItem(id = "3", name = "Re：从零开始的异世界生活", type = "Series", originalTitle = "Re:ZERO"),
        EmbyItem(id = "4", name = "葬送的芙莉莲", type = "Series"),
        EmbyItem(id = "5", name = "重庆森林", type = "Movie", originalTitle = "Chungking Express")
    )

    private val indexed = SearchMatcher.indexCatalog(sampleItems)

    @Test
    fun matchesPinyinInitialsIncludingPolyphonesAndRareHanzi() {
        assertEquals("1", SearchMatcher.search(indexed, "bj").firstOrNull()?.id)
        assertEquals("1", SearchMatcher.search(indexed, "bjdms").firstOrNull()?.id)
        assertEquals("1", SearchMatcher.search(indexed, "bjty").firstOrNull()?.id)
        assertEquals("2", SearchMatcher.search(indexed, "hz").firstOrNull()?.id)
        assertEquals("3", SearchMatcher.search(indexed, "clks").firstOrNull()?.id)
        assertEquals("3", SearchMatcher.search(indexed, "rcz").firstOrNull()?.id)
        assertEquals("4", SearchMatcher.search(indexed, "fll").firstOrNull()?.id)
        // Polyphone 重: chong / zhong
        assertEquals("5", SearchMatcher.search(indexed, "cq").firstOrNull()?.id)
        assertEquals("5", SearchMatcher.search(indexed, "zq").firstOrNull()?.id)
    }

    @Test
    fun matchesFullPinyinAndOriginalTitle() {
        assertEquals("1", SearchMatcher.search(indexed, "bingjian").firstOrNull()?.id)
        assertEquals("3", SearchMatcher.search(indexed, "congling").firstOrNull()?.id)
        assertEquals("3", SearchMatcher.search(indexed, "rezero").firstOrNull()?.id)
        assertEquals("5", SearchMatcher.search(indexed, "chungking").firstOrNull()?.id)
    }

    @Test
    fun matchesFuzzySubsequenceAndTypoTolerance() {
        assertEquals("1", SearchMatcher.search(indexed, "冰剑统一").firstOrNull()?.id)
        assertEquals("3", SearchMatcher.search(indexed, "从零生活").firstOrNull()?.id)
        // Typo: 建 instead of 剑 (edit distance 1)
        assertEquals("1", SearchMatcher.search(indexed, "冰建").firstOrNull()?.id)
    }

    @Test
    fun respectsAllowedTypeFilters() {
        val seriesOnly = SearchMatcher.search(indexed, "cq", allowedTypes = setOf("Series"))
        assertTrue(seriesOnly.isEmpty())
        val moviesOnly = SearchMatcher.search(indexed, "cq", allowedTypes = setOf("Movie"))
        assertEquals(listOf("5"), moviesOnly.map { it.id })
    }

    @Test
    fun formatsStorageBytesProperly() {
        assertEquals("0 KB", formatStorageBytes(0L))
        assertEquals("500 KB", formatStorageBytes(512_000L))
        assertEquals("12.0 MB", formatStorageBytes(12_582_912L))
        assertEquals("1.50 GB", formatStorageBytes(1_610_612_736L))
    }
}

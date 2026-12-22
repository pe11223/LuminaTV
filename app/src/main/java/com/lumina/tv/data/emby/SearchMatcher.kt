package com.lumina.tv.data.emby

import net.sourceforge.pinyin4j.PinyinHelper
import java.util.Locale

data class IndexedTitle(
    val normalized: String,
    val initialSets: List<Set<Char>>,
    val primaryInitials: String,
    val fullPinyin: String
)

data class IndexedMediaItem(
    val item: EmbyItem,
    val titles: List<IndexedTitle>
)

object SearchMatcher {
    private val PUNCT_OR_SPACE_REGEX = Regex("[\\s\\p{Punct}：:·・—–－_！？。，、；（）()【】\\[\\]《》〈〉「」『』“”‘’]+")
    private val SPLIT_TOKENS_REGEX = Regex("\\s+")
    private val TONE_DIGITS_REGEX = Regex("[1-5]")

    fun indexCatalog(items: List<EmbyItem>): List<IndexedMediaItem> =
        items.map { indexItem(it) }

    fun indexItem(item: EmbyItem): IndexedMediaItem {
        val rawTitles = buildList {
            if (item.name.isNotBlank()) add(item.name)
            if (!item.originalTitle.isNullOrBlank() && item.originalTitle != item.name) {
                add(item.originalTitle)
            }
            if (item.type == "Episode" && !item.seriesName.isNullOrBlank() && item.seriesName != item.name) {
                add(item.seriesName)
            }
        }
        return IndexedMediaItem(
            item = item,
            titles = rawTitles.mapNotNull { buildIndexedTitle(it) }
        )
    }

    fun normalizeQuery(raw: String): String =
        raw.lowercase(Locale.ROOT).replace(PUNCT_OR_SPACE_REGEX, "")

    private fun buildIndexedTitle(raw: String): IndexedTitle? {
        val normalized = normalizeQuery(raw)
        if (normalized.isEmpty()) return null

        val initialSets = ArrayList<Set<Char>>(normalized.length)
        val primaryInitials = StringBuilder(normalized.length)
        val fullPinyin = StringBuilder(normalized.length * 3)

        for (ch in normalized) {
            val isHanzi = ch in '\u4e00'..'\u9fff' || ch in '\u3400'..'\u4dbf'
            if (isHanzi) {
                val rawReadings = runCatching { PinyinHelper.toHanyuPinyinStringArray(ch) }.getOrNull()
                val cleaned = rawReadings
                    ?.map { r -> r.lowercase(Locale.ROOT).replace(TONE_DIGITS_REGEX, "").replace("u:", "v") }
                    ?.filter { it.isNotEmpty() }
                    ?.distinct()
                    .orEmpty()
                if (cleaned.isNotEmpty()) {
                    val initials = LinkedHashSet<Char>(cleaned.size)
                    for (r in cleaned) initials.add(r[0])
                    initialSets.add(initials)
                    primaryInitials.append(cleaned[0][0])
                    fullPinyin.append(cleaned[0])
                } else {
                    initialSets.add(setOf(ch))
                    primaryInitials.append(ch)
                    fullPinyin.append(ch)
                }
            } else {
                initialSets.add(setOf(ch))
                primaryInitials.append(ch)
                fullPinyin.append(ch)
            }
        }

        return IndexedTitle(
            normalized = normalized,
            initialSets = initialSets,
            primaryInitials = primaryInitials.toString(),
            fullPinyin = fullPinyin.toString()
        )
    }

    fun search(
        catalog: List<IndexedMediaItem>,
        rawQuery: String,
        allowedTypes: Set<String>? = null,
        limit: Int = 36
    ): List<EmbyItem> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return emptyList()

        val normQuery = normalizeQuery(trimmed)
        if (normQuery.isEmpty()) return emptyList()

        val tokens = trimmed.lowercase(Locale.ROOT)
            .split(SPLIT_TOKENS_REGEX)
            .map { normalizeQuery(it) }
            .filter { it.isNotEmpty() }

        val queryIsAscii = normQuery.all { it in 'a'..'z' || it in '0'..'9' }

        data class Scored(val item: EmbyItem, val score: Int, val minLen: Int, val order: Int)
        val hits = ArrayList<Scored>()

        catalog.forEachIndexed { idx, entry ->
            if (allowedTypes != null && entry.item.type !in allowedTypes) return@forEachIndexed
            var bestScore = 0
            var minLen = Int.MAX_VALUE

            for (t in entry.titles) {
                if (t.normalized.length < minLen) minLen = t.normalized.length
                val score = scoreTitle(t, normQuery, tokens, queryIsAscii)
                if (score > bestScore) bestScore = score
            }

            if (bestScore > 0) {
                hits.add(Scored(entry.item, bestScore, minLen, idx))
            }
        }

        hits.sortWith(
            compareByDescending<Scored> { it.score }
                .thenBy { it.minLen }
                .thenBy { it.order }
        )
        return hits.take(limit).map { it.item }
    }

    private fun scoreTitle(
        t: IndexedTitle,
        normQuery: String,
        tokens: List<String>,
        queryIsAscii: Boolean
    ): Int {
        // Exact / prefix / substring on normalized title
        if (t.normalized == normQuery) return 1000
        if (t.normalized.startsWith(normQuery)) return 900
        if (t.normalized.contains(normQuery)) return 800

        // Multi-token match (space-separated keywords against title or initials)
        if (tokens.size > 1 && tokens.all { tok ->
                t.normalized.contains(tok) ||
                    (tok.all { it in 'a'..'z' || it in '0'..'9' } &&
                        (matchInitialSubstring(t.initialSets, tok) || t.fullPinyin.contains(tok)))
            }
        ) {
            return 760
        }

        if (queryIsAscii) {
            if (t.primaryInitials.startsWith(normQuery)) return 750
            if (matchInitialPrefix(t.initialSets, normQuery)) return 710
            if (t.primaryInitials.contains(normQuery)) return 690
            if (matchInitialSubstring(t.initialSets, normQuery)) return 660
            if (t.fullPinyin.startsWith(normQuery) || t.fullPinyin.contains(normQuery)) return 640
            if (matchInitialSubsequence(t.initialSets, normQuery)) return 560
        } else {
            if (isSubsequence(t.normalized, normQuery)) return 520
        }

        // Typo-tolerant edit distance 1 (length >= 2 for CJK, length >= 3 for ASCII initials to avoid noise)
        if (!queryIsAscii && normQuery.length >= 2) {
            if (hasEditDistanceAtMost1Window(t.normalized, normQuery)) return 420
        } else if (queryIsAscii && normQuery.length >= 3) {
            if (hasEditDistanceAtMost1Window(t.normalized, normQuery)) return 420
            if (hasEditDistanceAtMost1Window(t.primaryInitials, normQuery)) return 420
        }

        return 0
    }

    private fun matchInitialPrefix(sets: List<Set<Char>>, q: String): Boolean {
        if (q.length > sets.size) return false
        for (i in q.indices) {
            if (q[i] !in sets[i]) return false
        }
        return true
    }

    private fun matchInitialSubstring(sets: List<Set<Char>>, q: String): Boolean {
        if (q.length > sets.size) return false
        val maxStart = sets.size - q.length
        for (start in 0..maxStart) {
            var ok = true
            for (i in q.indices) {
                if (q[i] !in sets[start + i]) {
                    ok = false
                    break
                }
            }
            if (ok) return true
        }
        return false
    }

    private fun matchInitialSubsequence(sets: List<Set<Char>>, q: String): Boolean {
        var qi = 0
        for (set in sets) {
            if (q[qi] in set) {
                qi++
                if (qi == q.length) return true
            }
        }
        return false
    }

    private fun isSubsequence(haystack: String, needle: String): Boolean {
        var ni = 0
        for (ch in haystack) {
            if (ch == needle[ni]) {
                ni++
                if (ni == needle.length) return true
            }
        }
        return false
    }

    private fun hasEditDistanceAtMost1Window(haystack: String, needle: String): Boolean {
        val n = needle.length
        if (haystack.isEmpty()) return false
        if (haystack.length <= n + 1) {
            return isEditDistanceAtMost1(haystack, needle)
        }
        val minWin = (n - 1).coerceAtLeast(1)
        val maxWin = n + 1
        for (winLen in minWin..maxWin) {
            if (winLen > haystack.length) continue
            for (start in 0..(haystack.length - winLen)) {
                if (isEditDistanceAtMost1Slice(haystack, start, winLen, needle)) {
                    return true
                }
            }
        }
        return false
    }

    private fun isEditDistanceAtMost1(a: String, b: String): Boolean =
        isEditDistanceAtMost1Slice(a, 0, a.length, b)

    private fun isEditDistanceAtMost1Slice(
        a: String,
        aStart: Int,
        aLen: Int,
        b: String
    ): Boolean {
        val bLen = b.length
        if (kotlin.math.abs(aLen - bLen) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < aLen && j < bLen) {
            if (a[aStart + i] == b[j]) {
                i++
                j++
            } else {
                edits++
                if (edits > 1) return false
                when {
                    aLen > bLen -> i++
                    bLen > aLen -> j++
                    else -> {
                        i++
                        j++
                    }
                }
            }
        }
        if (i < aLen || j < bLen) edits++
        return edits <= 1
    }
}

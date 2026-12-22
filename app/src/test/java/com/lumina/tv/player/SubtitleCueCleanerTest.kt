package com.lumina.tv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleCueCleanerTest {
    @Test
    fun deduplicatesTripleStackedBilingualAssLayers() {
        val raw = listOf(
            "静かに人が暮らしてんのに\n明明只想安静地生活",
            "静かに人が暮らしてんのに\n明明只想安静地生活",
            "静かに人が暮らしてんのに\n明明只想安静地生活"
        )
        assertEquals(
            listOf("静かに人が暮らしてんのに", "明明只想安静地生活"),
            cleanAndDeduplicateSubtitleLines(raw)
        )
    }

    @Test
    fun deduplicatesWhitespaceAndZeroWidthSpaceVariants() {
        val raw = listOf(
            "你 好 \u200B世界\r\n",
            "  你  好 世界  "
        )
        assertEquals(
            listOf("你 好 世界"),
            cleanAndDeduplicateSubtitleLines(raw)
        )
    }

    @Test
    fun filtersAssVectorDrawingCommandsWhileKeepingDialogue() {
        val raw = listOf(
            "m 0 0 l 1920 0 1920 100 0 100",
            "第3集"
        )
        assertEquals(
            listOf("第3集"),
            cleanAndDeduplicateSubtitleLines(raw)
        )
    }
}

package io.github.bexonpak.regions.helper

import org.junit.Assert.*
import org.junit.Test

class FavoriteToggleTest {
    @Test fun repeatedTapAlternatesFromCurrentState() {
        var current = emptySet<String>()
        repeat(8) { i ->
            val result = toggleFavoriteCode(current, "ja_JP")
            assertEquals(i % 2 == 0, result.added)
            assertEquals(if (i % 2 == 0) setOf("ja_JP") else emptySet<String>(), result.codes)
            current = result.codes
        }
    }

    @Test fun interleavedLanguageTogglesPreserveOtherFavorites() {
        var current = setOf("en_US")
        for (code in listOf("fr_FR", "ja_JP", "fr_FR", "de_DE", "ja_JP")) {
            current = toggleFavoriteCode(current, code).codes
        }
        assertEquals(setOf("en_US", "de_DE"), current)
    }

    @Test fun removalAndReAdditionDoNotMutatePreviousSnapshot() {
        val previous = setOf("en_US", "ja_JP")
        val removed = toggleFavoriteCode(previous, "ja_JP")
        assertFalse(removed.added)
        assertEquals(setOf("en_US"), removed.codes)
        assertEquals(setOf("en_US", "ja_JP"), previous)
        assertEquals(previous, toggleFavoriteCode(removed.codes, "ja_JP").codes)
    }
}

package io.github.bexonpak.regions.feature.regions

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RegionsViewStateTest {
    private val available = arrayOf(Locale.US, Locale.JAPAN, Locale.FRANCE)
    private val initial = RegionsViewState().withLocaleLists(available, emptySet())

    @Test
    fun clearingSearchThenAddingFavoriteKeepsFullLocaleList() {
        val searched = initial.withLocaleLists(available, emptySet(), "ja_JP")
        assertArrayEquals(arrayOf(Locale.JAPAN), searched.locales)

        val cleared = searched.withLocaleLists(available, emptySet(), "")
        assertEquals("", cleared.searchText)
        assertArrayEquals(available, cleared.locales)

        val favorited = cleared.withLocaleLists(available, setOf("fr_FR"))
        assertEquals("", favorited.searchText)
        assertArrayEquals(available, favorited.locales)
        assertArrayEquals(arrayOf(Locale.FRANCE), favorited.favorites)
    }

    @Test
    fun clearingSearchThenRemovingFavoriteKeepsFullLocaleList() {
        val searched = initial.withLocaleLists(available, setOf("ja_JP"), "fr_FR")
        val cleared = searched.withLocaleLists(available, setOf("ja_JP"), "")
        val removed = cleared.withLocaleLists(available, emptySet())

        assertEquals("", removed.searchText)
        assertArrayEquals(available, removed.locales)
        assertArrayEquals(emptyArray<Locale>(), removed.favorites)
    }

    @Test
    fun favoriteRefreshDuringActiveSearchKeepsFilterAndAllFavorites() {
        val searched = initial.withLocaleLists(available, setOf("en_US"), "ja_JP")
        val added = searched.withLocaleLists(available, setOf("en_US", "ja_JP"))

        assertEquals("ja_JP", added.searchText)
        assertArrayEquals(arrayOf(Locale.JAPAN), added.locales)
        assertArrayEquals(arrayOf(Locale.US, Locale.JAPAN), added.favorites)

        val removed = added.withLocaleLists(available, setOf("en_US"))
        assertEquals("ja_JP", removed.searchText)
        assertArrayEquals(arrayOf(Locale.JAPAN), removed.locales)
        assertArrayEquals(arrayOf(Locale.US), removed.favorites)
    }

    @Test
    fun refreshRetainsOtherStateAndUsesLatestSearch() {
        val permitted = initial.copy(permissionGranted = true)
        val searched = permitted.withLocaleLists(available, emptySet(), "fr_FR")
        val refreshed = searched.withLocaleLists(available, setOf("ja_JP"))

        assertTrue(refreshed.permissionGranted)
        assertEquals(permitted.default, refreshed.default)
        assertEquals("fr_FR", refreshed.searchText)
        assertArrayEquals(arrayOf(Locale.FRANCE), refreshed.locales)
        assertArrayEquals(arrayOf(Locale.JAPAN), refreshed.favorites)
    }
}

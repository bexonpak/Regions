package io.github.bexonpak.regions.feature.regions

import java.util.Locale

data class RegionsViewState(
    val default: Locale = Locale.getDefault(),
    val locales: Array<Locale> = emptyArray(),
    val favorites: Array<Locale> = emptyArray(),
    val permissionGranted: Boolean = false,
    val searchText: String = ""
)

/**
 * Derive both lists and the current search from one snapshot. An empty query
 * explicitly clears the previous search; a refresh keeps the latest query.
 */
internal fun RegionsViewState.withLocaleLists(
    availableLocales: Array<Locale>,
    favoriteCodes: Set<String>,
    query: String = searchText
): RegionsViewState = copy(
    locales = if (query.isEmpty()) {
        availableLocales
    } else {
        availableLocales.filter {
            it.displayName.contains(query) || it.toString().contains(query)
        }.toTypedArray()
    },
    favorites = availableLocales.filter { it.toString() in favoriteCodes }.toTypedArray(),
    searchText = query
)

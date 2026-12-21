package pt.radiodopai

import android.content.SharedPreferences

internal const val FAVORITE_PATHS = "favoritePaths"
internal const val FAVORITE_ORDER = "favoriteOrder"

internal fun SharedPreferences.favoritePaths(): List<String> {
    val values = all
    val paths = (values[FAVORITE_PATHS] as? Set<*>) ?: defaultFavoritePaths.toSet()
    val order = (values[FAVORITE_ORDER] as? String).orEmpty().split(',')
    val catalogOrder = stations.filter { it.path in paths }.map { it.path }
    return favoriteEntries(order.filter { it in paths } + catalogOrder).map { stations[it].path }
}

internal fun SharedPreferences.saveFavoritePaths(paths: List<String>) {
    edit().putStringSet(FAVORITE_PATHS, paths.toSet()).putString(FAVORITE_ORDER, paths.joinToString(",")).apply()
}

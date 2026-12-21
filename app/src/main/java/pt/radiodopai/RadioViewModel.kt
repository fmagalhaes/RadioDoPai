package pt.radiodopai

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

internal const val PHONE = "phone"

data class RadioUiState(
    val selected: Int,
    val stream: Station,
    val sharing: SharingState,
    val phoneStatus: String,
    val phonePlayback: PlaybackInfo? = null,
    val favorites: List<String> = defaultFavoritePaths
)

class RadioViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences(PREFS, 0)
    private val selection = MutableStateFlow(restoreSelection())
    private val favorites = MutableStateFlow(prefs.favoritePaths())
    private val phone = PhonePlaybackController(application, viewModelScope)

    val uiState = combine(selection, RadioSharing.state, phone.status, phone.playback, favorites) { (selected, stream), sharing, phoneStatus, phonePlayback, saved ->
        RadioUiState(selected, stream, sharing, phoneStatus, phonePlayback, saved)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        RadioUiState(selection.value.first, selection.value.second, RadioSharing.state.value, phone.status.value, favorites = favorites.value)
    )

    private fun restoreSelection(): Pair<Int, Station> {
        val path = savedStateHandle.get<String>("selectedPath")
            ?: prefs.getString("lastPath", null)
            ?: previousStation(prefs.getInt("station", 0))
        val selected = stations.indexOfFirst { it.path == path }.coerceAtLeast(0)
        val station = stations[selected]
        val formatPath = savedStateHandle.get<String>("selectedFormatPath")
        val stream = stationFormats(station).find { it.path == formatPath } ?: station
        return selected to stream
    }

    fun chooseStation(index: Int) {
        val station = stations[index]
        val changed = selection.value.second != station
        selection.value = index to station
        savedStateHandle["selectedPath"] = station.path
        savedStateHandle["selectedFormatPath"] = station.path
        if (!station.isLocal) prefs.edit().putString("lastPath", station.path).apply()
        if (changed) updatePlayback()
    }

    fun chooseFormat(stream: Station) {
        val index = selection.value.first
        if (stream == selection.value.second || stream !in stationFormats(stations[index])) return
        selection.value = index to stream
        savedStateHandle["selectedFormatPath"] = stream.path
        updatePlayback()
    }

    fun setFavorite(index: Int, favorite: Boolean) {
        val station = stations.getOrNull(index)?.takeUnless { it.isLocal } ?: return
        val current = prefs.favoritePaths()
        val next = if (favorite) (current + station.path).distinct() else current - station.path
        prefs.saveFavoritePaths(next)
        favorites.value = next
    }

    fun moveFavorite(fromIndex: Int, toIndex: Int) {
        val current = prefs.favoritePaths()
        val from = current.indexOf(stations.getOrNull(fromIndex)?.path)
        val to = current.indexOf(stations.getOrNull(toIndex)?.path)
        if (from < 0 || to < 0 || from == to) return
        val reordered = current.toMutableList()
        reordered.add(to, reordered.removeAt(from))
        prefs.saveFavoritePaths(reordered)
        favorites.value = reordered
    }

    private fun updatePlayback() {
        phone.switchIfPlaying(selection.value.second)
        if (RadioSharing.state.value.directPlayback) execute(SWITCH)
    }

    fun requestNotificationPermission(mode: String): Boolean {
        if (prefs.getBoolean("asked", false)) return false
        prefs.edit().putBoolean("asked", true).apply()
        savedStateHandle["pending"] = mode
        return true
    }

    fun executePendingAction() {
        savedStateHandle.remove<String>("pending")?.let(::execute)
    }

    fun execute(mode: String) {
        val (selected, stream) = selection.value
        if (mode == PHONE) {
            phone.play(stream)
            return
        }
        val context = getApplication<Application>()
        val command = Intent(context, RadioService::class.java).setAction(mode)
            .putExtra("index", selected)
            .putExtra("formatPath", stream.path)
        try {
            if (mode == END || mode == SWITCH) context.startService(command) else context.startForegroundService(command)
            if (mode != SWITCH && mode != INTERNET_RADIO) RadioSharing.update { it.copy(directPlayback = mode == PLAY) }
        } catch (_: Exception) {
            RadioSharing.update { it.copy(status = "Abre a aplicação e volta a tentar.") }
        }
    }

    fun stopPhone() = phone.stop()

    override fun onCleared() {
        phone.close()
        super.onCleared()
    }
}

package pt.radiodopai

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private val browser = MutableStateFlow(BrowserUiState())
    internal val browserState = browser.asStateFlow()
    private var browserJob: Job? = null

    internal fun openBrowser() {
        browser.value = browser.value.copy(added = false)
        if (!browser.value.searched) searchBrowser(browser.value.query)
    }

    internal fun searchBrowser(query: BrowserQuery, more: Boolean = false) {
        val current = browser.value
        if (current.importing != null) return
        val offset = if (more) current.nextOffset ?: return else 0
        browserJob?.cancel()
        browser.value =
            current.copy(query = query, radios = if (more) current.radios else emptyList(), nextOffset = if (more) current.nextOffset else null, loading = true, error = "", searched = true)
        browserJob = viewModelScope.launch {
            try {
                val page = RadioBrowser.find(query, offset)
                val radios = if (more) browserRadios(current.radios.flatMap { it.streams } + page.radios.flatMap { it.streams }) else page.radios
                browser.value = browser.value.copy(radios = radios, nextOffset = page.nextOffset, loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                browser.value = browser.value.copy(loading = false, nextOffset = if (more) offset else null, error = "Não foi possível consultar o Radio Browser. Volta a tentar.")
            }
        }
    }

    internal fun addBrowserRadio(radio: BrowserRadio) {
        if (browser.value.loading || browser.value.importing != null) return
        browser.value = browser.value.copy(importing = radio.key, error = "", added = false)
        browserJob = viewModelScope.launch {
            try {
                val existing = existingBrowserRadio(radio)
                val station = if (existing != null) {
                    existing
                } else {
                    val prepared = RadioBrowser.prepare(radio)
                    withContext(Dispatchers.IO) { saveImportedRadio(prefs, prepared) }
                }
                // A match with a saved station can keep its existing format; never
                // switch to a lossy saved source in response to a FLAC discovery.
                if (radio.preferred.format == "FLAC" && station.format != "FLAC") throw PreferredFormatUnavailable(station)
                val index = stations.indexOfFirst { it.path == station.path }
                check(index >= 0)
                setFavorite(index, true)
                chooseStation(index)
                browser.value = browser.value.copy(importing = null, added = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PreferredFormatUnavailable) {
                browser.value = browser.value.copy(importing = null, error = "Esta rádio já está guardada em ${e.saved.format}. A fonte FLAC não foi adicionada.")
            } catch (_: Exception) {
                browser.value = browser.value.copy(importing = null, error = "Não foi possível confirmar ou guardar esta emissão. Escolhe outra rádio ou volta a tentar.")
            }
        }
    }

    internal fun closeBrowser() {
        browserJob?.cancel()
        browser.value = browser.value.copy(loading = false, importing = null, added = false, searched = !browser.value.loading && browser.value.searched)
    }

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

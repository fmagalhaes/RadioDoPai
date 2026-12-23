package pt.radiodopai

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.net.HttpURLConnection
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val PHONE = "phone"

data class RadioUiState(
    val selected: Int,
    val stream: Station,
    val sharing: SharingState,
    val phoneStatus: String,
    val phonePlayback: PlaybackInfo? = null,
    val favorites: List<String> = defaultFavoritePaths,
    val catalog: List<Station> = stations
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
    private val manual = MutableStateFlow<ManualRadioDraft?>(null)
    internal val manualState = manual.asStateFlow()
    private var manualJob: Job? = null

    internal fun openManualRadio(station: Station? = null) {
        if (station != null && !station.isManual) return
        manual.value = ManualRadioDraft(
            original = station,
            favorite = station == null || station.path in prefs.favoritePaths(),
            probe = station?.let { StreamProbe(it.format, it.name) }
        )
    }

    internal fun changeManualRadio(draft: ManualRadioDraft) {
        if (manual.value?.testing == false) manual.value = draft
    }

    internal fun closeManualRadio() {
        manualJob?.cancel()
        manual.value = null
    }

    internal fun testManualRadio() {
        val draft = manual.value ?: return
        if (draft.testing) return
        val source = webAddress(draft.url)
        if (source == null || java.net.URI(source).path.endsWith(".m3u8", true)) {
            manual.value = draft.copy(error = "Introduz um URL HTTP ou HTTPS de uma emissão direta.", probe = null)
            return
        }
        manual.value = draft.copy(url = source, testing = true, probe = null, error = "")
        manualJob = viewModelScope.launch {
            try {
                val probe = withContext(Dispatchers.IO) {
                    val context = currentCoroutineContext()
                    Feed(ConcurrentHashMap.newKeySet<HttpURLConnection>()) { context.isActive }.probe(source)
                }
                val original = draft.original
                if (original != null && original.format != probe.format) {
                    manual.value = draft.copy(testing = false, probe = null, error = "A rádio está guardada em ${original.format}. Escolhe uma emissão no mesmo formato.")
                } else {
                    manual.value = draft.copy(url = source, name = draft.name.ifBlank { probe.name }, probe = probe, testing = false, error = "")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                manual.value = draft.copy(testing = false, probe = null, error = "Não foi possível confirmar uma emissão pública FLAC, AAC ou MP3. Verifica o endereço e volta a tentar.")
            }
        }
    }

    internal fun saveManualRadio() {
        val draft = manual.value ?: return
        val probe = draft.probe ?: return
        val country = countryCode(draft.country)
        if (country == null) {
            manual.value = draft.copy(error = "Introduz o nome ou o código de um país, por exemplo Portugal ou PT.")
            return
        }
        val name = draft.name.filterNot { it.isISOControl() }.trim().take(200)
        if (name.isBlank()) return
        val path = draft.original?.path ?: "manual-${UUID.randomUUID()}.${probe.format.lowercase(Locale.ROOT)}"
        val station = Station(
            name,
            path,
            draft.url,
            if (country == "PT") PT else ALL,
            listOf(MANUAL_DESCRIPTION, countryName(country)).filter { it.isNotBlank() }.joinToString(" · ")
        )
        try {
            saveManualRadio(prefs, station, draft.original != null)
            val index = stations.indexOf(station)
            setFavorite(index, draft.favorite)
            if (selection.value.second.path == path) chooseStation(index)
            RadioSharing.update { it.copy(catalogSize = stations.size, catalogRevision = importedCatalogue.updateId) }
            closeManualRadio()
        } catch (e: Exception) {
            manual.value = draft.copy(error = e.message ?: "Não foi possível guardar a rádio.")
        }
    }

    internal fun deleteManualRadio() {
        val draft = manual.value ?: return
        val station = draft.original ?: return
        val selected = selection.value.second
        try {
            deleteManualRadio(prefs, station.path)
            phone.stopIfStation(station.path)
            if (RadioSharing.state.value.playback?.streamPath == station.path ||
                (selected.path == station.path && RadioSharing.state.value.directPlayback)
            ) {
                execute(END)
            }
            if (selected.path == station.path) {
                selection.value = 0 to stations.first()
                savedStateHandle["selectedPath"] = stations.first().path
                savedStateHandle["selectedFormatPath"] = stations.first().path
                prefs.edit().putString("lastPath", stations.first().path).apply()
            } else {
                val index = stations.indexOfFirst { it.path == selected.canonicalPath() }
                selection.value = index.coerceAtLeast(0) to selected
            }
            if (prefs.getString("lastPath", null) == station.path) prefs.edit().remove("lastPath").apply()
            favorites.value = prefs.favoritePaths()
            RadioSharing.update { it.copy(catalogSize = stations.size, catalogRevision = importedCatalogue.updateId) }
            closeManualRadio()
        } catch (_: Exception) {
            manual.value = draft.copy(error = "Não foi possível eliminar a rádio.")
        }
    }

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

    val uiState = combine(selection, RadioSharing.state, phone.status, phone.playback, favorites) { (_, stream), sharing, phoneStatus, phonePlayback, saved ->
        val catalog = stations
        val index = catalog.indexOfFirst { it.path == stream.canonicalPath() }
        RadioUiState(index.coerceAtLeast(0), if (index >= 0) stream else catalog.first(), sharing, phoneStatus, phonePlayback, saved, catalog)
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
            if (mode == END || mode == SWITCH || mode == SPOTIFY_STOP) context.startService(command) else context.startForegroundService(command)
            if (mode != SWITCH && mode != INTERNET_RADIO) RadioSharing.update { it.copy(directPlayback = mode == PLAY) }
        } catch (_: Exception) {
            RadioSharing.update { it.copy(status = "Abre a aplicação e volta a tentar.") }
        }
    }

    fun startSpotify(key: String, allowLossy: Boolean) {
        val context = getApplication<Application>()
        val runtime = SpotifyRuntime(context)
        try {
            context.startForegroundService(
                Intent(context, RadioService::class.java).setAction(SPOTIFY_START)
                    .putExtra("spotifyKey", key.trim()).putExtra("spotifyAllowLossy", allowLossy)
            )
        } catch (_: Exception) {
            RadioSharing.update { it.copy(spotify = SpotifyUiState(supported = runtime.supported, configured = runtime.configured, status = "Abre a aplicação e volta a tentar.")) }
        }
    }

    fun stopSpotify() {
        execute(SPOTIFY_STOP)
    }

    fun stopPhone() = phone.stop()

    override fun onCleared() {
        phone.close()
        super.onCleared()
    }
}

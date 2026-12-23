package pt.radiodopai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SharingState(
    val status: String = "Liga o N-30 e usa a rede Wi-Fi de casa.",
    val detail: String = "",
    val active: Boolean = false,
    val directPlayback: Boolean = false,
    val playback: PlaybackInfo? = null,
    val internetRadioAddress: String = "",
    val internetRadioStatus: String = "",
    val spotify: SpotifyUiState = SpotifyUiState(),
    val catalogSize: Int = stations.size,
    val catalogRevision: Int = importedCatalogue.updateId
)

internal object RadioSharing {
    private val mutableState = MutableStateFlow(SharingState())
    val state = mutableState.asStateFlow()

    fun update(transform: (SharingState) -> SharingState) = mutableState.update(transform)
}

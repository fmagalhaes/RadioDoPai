package pt.radiodopai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal enum class PioneerPage(val title: String) {
    OVERVIEW("Pioneer N-30"),
    MUSIC_SERVER("Music Server"),
    INTERNET_RADIO("Internet Radio"),
    DIAGNOSTIC("Diagnóstico")
}

@Composable
internal fun PioneerScreen(
    page: PioneerPage,
    onPage: (PioneerPage) -> Unit,
    status: String,
    detail: String,
    sharing: Boolean,
    directPlayback: Boolean,
    internetAddress: String,
    internetStatus: String,
    onManual: () -> Unit,
    onInternetRadio: () -> Unit,
    onStopSharing: () -> Unit,
    onDiagnostic: () -> Unit,
    onConfigure: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp && page == PioneerPage.OVERVIEW
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            key(page) {
                Column(
                    Modifier.widthIn(max = if (wide) 1000.dp else 640.dp).fillMaxSize()
                        .verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (page) {
                        PioneerPage.OVERVIEW -> {
                            if (detail.isNotEmpty()) Text(detail, style = typography.bodyMedium, color = colors.onSurfaceVariant)
                            val musicServer: @Composable (Modifier) -> Unit = { modifier ->
                                PioneerOption("Music Server", "Ouvir as rádios com o comando original.", modifier) { onPage(PioneerPage.MUSIC_SERVER) }
                            }
                            val internetRadio: @Composable (Modifier) -> Unit = { modifier ->
                                PioneerOption("Internet Radio", "Menu original de rádio · experimental", modifier) { onPage(PioneerPage.INTERNET_RADIO) }
                            }
                            if (wide) {
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    musicServer(Modifier.weight(1f))
                                    internetRadio(Modifier.weight(1f))
                                }
                            } else {
                                musicServer(Modifier.fillMaxWidth())
                                internetRadio(Modifier.fillMaxWidth())
                            }
                            PioneerOption("Diagnóstico", "Verificar a reprodução e a ligação.", Modifier.fillMaxWidth()) { onPage(PioneerPage.DIAGNOSTIC) }
                        }
                        PioneerPage.MUSIC_SERVER -> {
                            Text("Usa o comando do N-30 para escolher MUSIC SERVER › Radio do Pai Android. A lista inclui as rádios guardadas no formato preferido.", style = typography.bodyLarge)
                            if (sharing && detail.isNotEmpty()) {
                                Text("Lista disponível no Music Server", style = typography.titleMedium, color = colors.primary)
                                if (directPlayback) {
                                    Button(onClick = onManual, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                                        Text("Usar o comando")
                                    }
                                }
                            } else {
                                Button(onClick = onManual, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = !sharing) {
                                    Text("Ativar lista no Music Server")
                                }
                            }
                            Text("Podes bloquear o ecrã do telemóvel durante a partilha. Esta termina após 15 minutos sem utilização.", style = typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        PioneerPage.INTERNET_RADIO -> {
                            Text("Experimental", style = typography.labelLarge, color = colors.tertiary)
                            Text("Acede às rádios guardadas e explora o Radio Browser pelo menu INTERNET RADIO do Pioneer. O Music Server também fica disponível.", style = typography.bodyLarge)
                            if (internetStatus.isNotEmpty()) {
                                Text(internetStatus, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            }
                            if (internetAddress.isNotEmpty()) {
                                Text("Proxy: $internetAddress", style = typography.titleMedium)
                                Button(onClick = onConfigure, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                                    Text("Como configurar o Pioneer")
                                }
                            } else {
                                Button(onClick = onInternetRadio, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = internetStatus != "A iniciar Internet Radio…") {
                                    Text("Ativar Internet Radio")
                                }
                            }
                            Text(
                                "Para FLAC de maior resolução, usa Music Server. O modo Internet Radio transmite FLAC compatível em LPCM de 16 bits.",
                                style = typography.bodyMedium,
                                color = colors.onSurfaceVariant
                            )
                        }
                        PioneerPage.DIAGNOSTIC -> {
                            Text("Liga o Pioneer e o telemóvel à mesma rede Wi-Fi de casa. Usa o teste local para confirmar a reprodução.", style = typography.bodyLarge)
                            Button(onClick = onDiagnostic, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                                Text("Teste local de 9 segundos")
                            }
                            Text("Depois, toca em Ouvir no Pioneer ou Ouvir no telemóvel. Também podes escolher a faixa 30 no Music Server.", style = typography.bodyMedium)
                        }
                    }
                    Text("Estado da partilha", style = typography.titleMedium)
                    Text(status, style = typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    if (sharing) {
                        OutlinedButton(onClick = onStopSharing, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("Parar e desligar a partilha")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PioneerOption(title: String, description: String, modifier: Modifier, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

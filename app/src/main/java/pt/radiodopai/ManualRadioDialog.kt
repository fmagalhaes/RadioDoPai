package pt.radiodopai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

internal const val MANUAL_DESCRIPTION = "Adicionada manualmente"

internal data class ManualRadioDraft(
    val original: Station? = null,
    val url: String = original?.source.orEmpty(),
    val name: String = original?.name.orEmpty(),
    val country: String = original?.description?.substringAfter(" · ", "").orEmpty(),
    val favorite: Boolean = true,
    val probe: StreamProbe? = null,
    val testing: Boolean = false,
    val error: String = ""
)

@Composable
internal fun ManualRadioDialog(
    draft: ManualRadioDraft,
    onChange: (ManualRadioDraft) -> Unit,
    onTest: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.original == null) "Adicionar rádio" else "Editar rádio") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = draft.url,
                    onValueChange = { onChange(draft.copy(url = it, probe = null, error = "")) },
                    label = { Text("URL da emissão") },
                    placeholder = { Text("https://…") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    enabled = !draft.testing,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { onChange(draft.copy(name = it, error = "")) },
                    label = { Text("Nome da rádio") },
                    enabled = !draft.testing,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.country,
                    onValueChange = { onChange(draft.copy(country = it, error = "")) },
                    label = { Text("País (opcional)") },
                    enabled = !draft.testing,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    Modifier.fillMaxWidth().toggleable(draft.favorite, enabled = !draft.testing, role = Role.Checkbox) {
                        onChange(draft.copy(favorite = it))
                    },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(draft.favorite, onCheckedChange = null, enabled = !draft.testing)
                    Text("Adicionar às favoritas")
                }
                TextButton(onClick = {
                    focus.clearFocus()
                    onTest()
                }, enabled = draft.url.isNotBlank() && !draft.testing) { Text("Testar emissão") }
                if (draft.testing) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("A confirmar o formato da emissão…")
                }
                draft.probe?.let { Text("Emissão confirmada · ${it.format}", color = MaterialTheme.colorScheme.primary) }
                if (draft.error.isNotBlank()) Text(draft.error, color = MaterialTheme.colorScheme.error)
                if (draft.original != null) {
                    TextButton(onClick = { confirmDelete = true }, enabled = !draft.testing) {
                        Text("Eliminar rádio", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !draft.testing && draft.probe != null && draft.name.isNotBlank()) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eliminar ${draft.original?.name}?") },
            text = { Text("A rádio será retirada do catálogo e das favoritas. Se estiver a tocar, a reprodução será parada.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } }
        )
    }
}

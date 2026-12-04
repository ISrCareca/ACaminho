package pt.kaminho.app.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

data class PendingAction(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val onConfirm: () -> Unit
)

@Composable
fun ConfirmDialog(
    action: PendingAction,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(action.title) },
        text = { Text(action.message) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    action.onConfirm()
                },
                modifier = Modifier.testTag("confirm_dialog_confirm")
            ) { Text(action.confirmLabel) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("confirm_dialog_dismiss")
            ) { Text("Voltar") }
        }
    )
}

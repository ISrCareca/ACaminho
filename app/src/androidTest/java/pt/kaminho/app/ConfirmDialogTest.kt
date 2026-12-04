package pt.kaminho.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pt.kaminho.app.ui.components.ConfirmDialog
import pt.kaminho.app.ui.components.PendingAction

@RunWith(AndroidJUnit4::class)
class ConfirmDialogTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun US04_acao_critica_so_acontece_depois_de_confirmar() {
        var confirmed = 0
        var dismissed = 0
        val action = PendingAction("Iniciar viagem?", "Confirma que o passageiro ja esta no carro.", "Iniciar") {
            confirmed++
        }

        compose.setContent { ConfirmDialog(action = action, onDismiss = { dismissed++ }) }
        compose.onNodeWithText("Iniciar viagem?").assertExists()

        compose.onNodeWithTag("confirm_dialog_dismiss").performClick()
        assertEquals(0, confirmed)
        assertEquals(1, dismissed)

        compose.onNodeWithTag("confirm_dialog_confirm").performClick()
        assertEquals(1, confirmed)
    }
}

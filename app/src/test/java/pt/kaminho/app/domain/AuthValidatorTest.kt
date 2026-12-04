package pt.kaminho.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pt.kaminho.app.data.model.UserRole

class AuthValidatorTest {

    @Test
    fun US01_login_requires_email_and_password() {
        assertEquals("Preenche o email e a palavra-passe.", AuthValidator.validateLogin("", "123456"))
        assertEquals("Preenche o email e a palavra-passe.", AuthValidator.validateLogin("a@b.pt", ""))
    }

    @Test
    fun US01_login_rejects_malformed_email() {
        assertEquals("Indica um email válido.", AuthValidator.validateLogin("joao.gmail.com", "123456"))
    }

    @Test
    fun US01_valid_registration_passes() {
        assertNull(AuthValidator.validateRegister("Ana", "ana@isla.pt", "segredo1", UserRole.PASSENGER))
        assertNull(AuthValidator.validateRegister("Rui", "rui@isla.pt", "segredo1", UserRole.DRIVER))
    }

    @Test
    fun US01_short_password_is_rejected() {
        assertEquals(
            "A palavra-passe precisa de pelo menos 6 caracteres.",
            AuthValidator.validateRegister("Ana", "ana@isla.pt", "12345", UserRole.PASSENGER)
        )
    }

    @Test
    fun US01_admin_accounts_cannot_be_self_registered() {
        assertEquals(
            "Não é possível criar contas de administrador.",
            AuthValidator.validateRegister("Eve", "eve@isla.pt", "segredo1", UserRole.ADMIN)
        )
    }
}

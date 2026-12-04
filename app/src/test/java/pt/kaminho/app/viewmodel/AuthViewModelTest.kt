package pt.kaminho.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import pt.kaminho.app.data.model.User
import pt.kaminho.app.data.model.UserRole
import pt.kaminho.app.fakes.FakeAuthRepository
import pt.kaminho.app.fakes.MainDispatcherRule

class AuthViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val auth = FakeAuthRepository().apply {
        addAccount("rui@isla.pt", "segredo1", User(id = "drv-1", name = "Rui", role = UserRole.DRIVER))
    }

    @Test
    fun US01_valid_credentials_start_a_session_with_the_user_role() {
        val viewModel = AuthViewModel(auth)

        viewModel.login("rui@isla.pt", "segredo1")

        val state = viewModel.state.value
        assertEquals(UserRole.DRIVER, state.user?.role)
        assertNull(state.error)
        assertFalse(state.loading)
    }

    @Test
    fun US01_invalid_credentials_show_error_and_create_no_session() {
        val viewModel = AuthViewModel(auth)

        viewModel.login("rui@isla.pt", "errada")

        val state = viewModel.state.value
        assertNull(state.user)
        assertEquals("Email ou palavra-passe incorretos.", state.error)
    }

    @Test
    fun US01_invalid_form_is_rejected_before_contacting_the_server() {
        val viewModel = AuthViewModel(auth)

        viewModel.login("rui-sem-arroba", "segredo1")

        assertEquals("Indica um email válido.", viewModel.state.value.error)
        assertEquals(0, auth.loginCalls)
    }

    @Test
    fun US01_new_passenger_registers_and_is_signed_in_as_passenger() {
        val viewModel = AuthViewModel(auth)

        viewModel.register("Ana", "ana@isla.pt", "912345678", "segredo1", UserRole.PASSENGER)

        assertEquals(UserRole.PASSENGER, viewModel.state.value.user?.role)
    }

    @Test
    fun US01_existing_session_is_restored_on_startup_and_logout_clears_it() {
        auth.signedIn = User(id = "pax-1", name = "Ana", role = UserRole.PASSENGER)

        val viewModel = AuthViewModel(auth)
        assertFalse(viewModel.state.value.initializing)
        assertEquals("pax-1", viewModel.state.value.user?.id)

        viewModel.logout()
        assertNull(viewModel.state.value.user)
    }
}

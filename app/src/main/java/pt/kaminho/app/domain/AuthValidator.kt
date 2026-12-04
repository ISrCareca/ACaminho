package pt.kaminho.app.domain

import pt.kaminho.app.data.model.UserRole

object AuthValidator {

    const val MIN_PASSWORD_LENGTH = 6

    private val emailRegex = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    fun validateLogin(email: String, password: String): String? = when {
        email.isBlank() || password.isBlank() -> "Preenche o email e a palavra-passe."
        !isValidEmail(email) -> "Indica um email válido."
        else -> null
    }

    fun validateRegister(
        name: String,
        email: String,
        password: String,
        role: UserRole
    ): String? = when {
        name.isBlank() -> "Indica o teu nome."
        email.isBlank() -> "Indica o teu email."
        !isValidEmail(email) -> "Indica um email válido."
        password.length < MIN_PASSWORD_LENGTH ->
            "A palavra-passe precisa de pelo menos $MIN_PASSWORD_LENGTH caracteres."
        role == UserRole.ADMIN -> "Não é possível criar contas de administrador."
        else -> null
    }

    fun isValidEmail(email: String): Boolean = emailRegex.matches(email.trim())
}

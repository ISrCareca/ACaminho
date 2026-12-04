package pt.kaminho.app.domain

import java.net.URI
import java.time.Year

data class VehicleInput(
    val brand: String,
    val model: String,
    val year: Int,
    val plate: String,
    val photoUrl: String
)

sealed interface VehicleValidation {
    data class Valid(val vehicle: VehicleInput) : VehicleValidation
    data class Invalid(val message: String) : VehicleValidation
}

object VehicleValidator {

    const val MIN_YEAR = 1900

    fun validate(
        driverId: String,
        brand: String,
        model: String,
        year: String,
        plate: String,
        photoUrl: String,
        currentYear: Int = Year.now().value
    ): VehicleValidation {
        val cleanBrand = brand.trim()
        val cleanModel = model.trim()
        val cleanPlate = plate.trim().uppercase()
        val cleanPhotoUrl = photoUrl.trim()
        val parsedYear = year.trim().toIntOrNull()
        val maxYear = currentYear + 1

        val error = when {
            driverId.isBlank() -> "Não foi possível identificar o motorista."
            cleanBrand.isEmpty() -> "Indica a marca do veículo."
            cleanModel.isEmpty() -> "Indica o modelo do veículo."
            parsedYear == null -> "Indica um ano válido para o veículo."
            parsedYear !in MIN_YEAR..maxYear -> "O ano deve estar entre $MIN_YEAR e $maxYear."
            cleanPlate.isEmpty() -> "Indica a matrícula do veículo."
            cleanPhotoUrl.isNotEmpty() && !isHttpUrl(cleanPhotoUrl) ->
                "A fotografia deve ter um URL válido iniciado por https:// ou http://."
            else -> null
        }

        return if (error != null) {
            VehicleValidation.Invalid(error)
        } else {
            VehicleValidation.Valid(
                VehicleInput(cleanBrand, cleanModel, parsedYear!!, cleanPlate, cleanPhotoUrl)
            )
        }
    }

    fun isHttpUrl(value: String): Boolean = try {
        val uri = URI(value)
        (uri.scheme == "https" || uri.scheme == "http") && !uri.host.isNullOrBlank()
    } catch (_: Exception) {
        false
    }
}

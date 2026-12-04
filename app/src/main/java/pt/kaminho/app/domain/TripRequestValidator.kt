package pt.kaminho.app.domain

data class TripRequestValidation(
    val pickupError: String? = null,
    val destinationError: String? = null
) {
    val isValid: Boolean
        get() = pickupError == null && destinationError == null
}

object TripRequestValidator {

    const val MIN_LENGTH = 3

    fun validate(pickup: String, destination: String): TripRequestValidation {
        val cleanPickup = pickup.trim()
        val cleanDestination = destination.trim()

        val pickupError = when {
            cleanPickup.isEmpty() -> "Indica o local de recolha."
            cleanPickup.length < MIN_LENGTH -> "O local de recolha é demasiado curto."
            else -> null
        }

        val destinationError = when {
            cleanDestination.isEmpty() -> "Indica o destino."
            cleanDestination.length < MIN_LENGTH -> "O destino é demasiado curto."
            cleanDestination.equals(cleanPickup, ignoreCase = true) ->
                "O destino tem de ser diferente do local de recolha."
            else -> null
        }

        return TripRequestValidation(pickupError, destinationError)
    }
}

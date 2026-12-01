package pt.kaminho.app.data.pricing

import pt.kaminho.app.data.model.Place
import pt.kaminho.app.data.model.Trip
import java.util.Locale
import kotlin.math.roundToInt

/** Tarifas do mockup: base 4,20 € + 0,60 €/km + 0,20 €/min. */
object TripPricing {
    const val BASE_FARE = 4.20
    const val PER_KM = 0.60
    const val PER_MIN = 0.20
    const val DRIVER_SHARE = 0.80
    const val FUEL_PER_KM = 0.80 / 5.2
    const val WEAR_PER_KM = 0.50 / 5.2

    fun quote(origin: Place, destination: Place, distanceKm: Double, durationMin: Int, routePoints: List<Place>): TripQuote {
        require(distanceKm > 0.0 && durationMin > 0) { "O percurso calculado não é válido." }
        val distanceFare = roundMoney(distanceKm * PER_KM)
        val timeFare = roundMoney(durationMin * PER_MIN)
        val passengerPrice = roundMoney(BASE_FARE + distanceFare + timeFare)
        val revenue = roundMoney(passengerPrice * DRIVER_SHARE)
        val fuel = roundMoney(distanceKm * FUEL_PER_KM)
        val wear = roundMoney(distanceKm * WEAR_PER_KM)
        val margin = roundMoney(revenue - fuel - wear)
        return TripQuote(
            origin = origin,
            destination = destination,
            distanceKm = roundMoney(distanceKm),
            durationMin = durationMin,
            baseFare = BASE_FARE,
            distanceFare = distanceFare,
            timeFare = timeFare,
            passengerPrice = passengerPrice,
            driverRevenue = revenue,
            fuelCost = fuel,
            wearCost = wear,
            estimatedMargin = margin,
            routePoints = routePoints,
        )
    }

    fun applyTo(trip: Trip, quote: TripQuote): Trip = trip.copy(
        origin = quote.origin,
        destination = quote.destination,
        estimatedPrice = quote.passengerPrice,
        finalPrice = quote.passengerPrice,
        distanceKm = quote.distanceKm,
        durationMin = quote.durationMin,
    )
}

data class TripQuote(
    val origin: Place,
    val destination: Place,
    val distanceKm: Double,
    val durationMin: Int,
    val routePoints: List<Place>,
    val baseFare: Double,
    val distanceFare: Double,
    val timeFare: Double,
    val passengerPrice: Double,
    val driverRevenue: Double,
    val fuelCost: Double,
    val wearCost: Double,
    val estimatedMargin: Double,
)

fun Double.euro(): String =
    "€ " + String.format(Locale("pt", "PT"), "%.2f", this)

fun Double.kmLabel(): String =
    String.format(Locale("pt", "PT"), "%.1f km", this)

fun Int.minLabel(): String = "$this min"

private fun roundMoney(value: Double): Double =
    (value * 100.0).roundToInt() / 100.0

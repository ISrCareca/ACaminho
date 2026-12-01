package pt.kaminho.app.domain

import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import pt.kaminho.app.data.model.Place

/** Distância e duração estimadas entre dois locais. */
data class RouteEstimate(
    val distanceKm: Double,
    val durationMin: Int,
)

/** Estimativa completa apresentada ao passageiro antes de pedir a viagem. */
data class FareEstimate(
    val route: RouteEstimate,
    val price: Double,
)

/**
 * Cálculo da estimativa de preço (Fase 2).
 *
 * A distância é a distância em linha reta (Haversine) multiplicada por um fator
 * de desvio que aproxima a distância por estrada. É uma ESTIMATIVA: quando houver
 * uma API de rotas (Fases seguintes), basta substituir [estimateRoute].
 *
 * Os valores da tarifa são provisórios e estão concentrados aqui para serem
 * fáceis de ajustar.
 */
object FareCalculator {

    /** Valor fixo cobrado no início de qualquer viagem (€). */
    const val BASE_FARE = 1.50

    /** Preço por quilómetro (€). */
    const val PRICE_PER_KM = 0.70

    /** Preço por minuto (€). */
    const val PRICE_PER_MIN = 0.15

    /** Tarifa mínima de uma viagem (€). */
    const val MIN_FARE = 3.50

    /** Converte distância em linha reta em distância aproximada por estrada. */
    const val DETOUR_FACTOR = 1.3

    /** Velocidade média assumida em contexto urbano (km/h). */
    const val AVERAGE_SPEED_KMH = 30.0

    /** Abaixo desta distância em linha reta consideramos recolha e destino iguais. */
    const val MIN_TRIP_STRAIGHT_KM = 0.1

    private const val EARTH_RADIUS_KM = 6371.0088

    /** Distância em linha reta entre dois pontos (fórmula de Haversine), em km. */
    fun haversineKm(a: Place, b: Place): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = lat2 - lat1
        val dLng = Math.toRadians(b.lng - a.lng)

        val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLng / 2).pow(2)
        return 2 * EARTH_RADIUS_KM * atan2(sqrt(h), sqrt(1 - h))
    }

    fun estimateRoute(origin: Place, destination: Place): RouteEstimate {
        val roadKm = haversineKm(origin, destination) * DETOUR_FACTOR
        val minutes = max(1.0, ceil(roadKm / AVERAGE_SPEED_KMH * 60.0)).toInt()
        return RouteEstimate(distanceKm = roadKm, durationMin = minutes)
    }

    fun estimatePrice(route: RouteEstimate): Double {
        val raw = BASE_FARE +
            route.distanceKm * PRICE_PER_KM +
            route.durationMin * PRICE_PER_MIN
        return roundToCents(max(MIN_FARE, raw))
    }

    fun estimate(origin: Place, destination: Place): FareEstimate {
        val route = estimateRoute(origin, destination)
        return FareEstimate(route = route, price = estimatePrice(route))
    }

    private fun roundToCents(value: Double): Double =
        (value * 100).roundToLong() / 100.0
}

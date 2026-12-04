package pt.kaminho.app.domain

import pt.kaminho.app.data.model.Place
import pt.kaminho.app.data.model.Trip
import pt.kaminho.app.data.model.hasCoordinates

data class NearbyRequest(
    val trip: Trip,
    val distanceKm: Double?
)

// US03: distância do motorista até à recolha de cada pedido.
object NearbyRequests {

    val MAX_DISTANCE_OPTIONS = listOf(2.0, 5.0, 10.0)

    fun build(
        trips: List<Trip>,
        driverPosition: Place?,
        maxDistanceKm: Double?
    ): List<NearbyRequest> {
        val position = driverPosition?.takeIf { it.hasCoordinates }
            ?: return trips.map { NearbyRequest(it, null) }

        val withDistance = trips.map { trip ->
            val km = if (trip.origin.hasCoordinates) FareCalculator.haversineKm(position, trip.origin) else null
            NearbyRequest(trip, km)
        }

        // Pedidos antigos sem coordenadas não podem ser filtrados, ficam no fim da lista.
        return withDistance
            .filter { maxDistanceKm == null || it.distanceKm == null || it.distanceKm <= maxDistanceKm }
            .sortedWith(compareBy(nullsLast()) { it.distanceKm })
    }
}

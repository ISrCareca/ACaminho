package pt.kaminho.app.data.repository

import kotlinx.coroutines.CancellationException
import pt.kaminho.app.data.geo.DrivingRoute
import pt.kaminho.app.data.geo.RoutingService
import pt.kaminho.app.data.model.Place

interface RouteRepository {
    /** Percurso por estrada, ou null se o serviço não responder. */
    suspend fun route(origin: Place, destination: Place): DrivingRoute?
}

/**
 * Rotas do OSRM (servidor público de demonstração, sem garantias de serviço).
 * Se falhar, quem chama usa a estimativa em linha reta do FareCalculator.
 */
class OsrmRouteRepository(
    private val service: RoutingService = RoutingService(connectTimeoutMs = 5_000, readTimeoutMs = 8_000)
) : RouteRepository {

    override suspend fun route(origin: Place, destination: Place): DrivingRoute? =
        try {
            service.route(origin, destination).takeIf { it.distanceKm > 0.0 && it.geometry.size >= 2 }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
}

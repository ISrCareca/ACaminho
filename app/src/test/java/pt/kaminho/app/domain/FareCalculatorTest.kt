package pt.kaminho.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pt.kaminho.app.data.model.Place

class FareCalculatorTest {

    private val aliados = Place(name = "Aliados, Porto", lat = 41.1496, lng = -8.6109)
    private val boavista = Place(name = "Casa da Música, Porto", lat = 41.1588, lng = -8.6300)
    private val lisboa = Place(name = "Marquês de Pombal, Lisboa", lat = 38.7253, lng = -9.1500)

    @Test
    fun haversine_samePoint_isZero() {
        assertEquals(0.0, FareCalculator.haversineKm(aliados, aliados), 1e-9)
    }

    @Test
    fun haversine_isSymmetric() {
        val ab = FareCalculator.haversineKm(aliados, lisboa)
        val ba = FareCalculator.haversineKm(lisboa, aliados)
        assertEquals(ab, ba, 1e-9)
    }

    @Test
    fun haversine_portoToLisboa_isAboutThreeHundredKm() {
        val km = FareCalculator.haversineKm(aliados, lisboa)
        // Linha reta Porto–Lisboa ronda os 270 km.
        assertTrue("distância fora do esperado: $km", km in 260.0..285.0)
    }

    @Test
    fun price_neverBelowMinimumFare() {
        val tiny = RouteEstimate(distanceKm = 0.2, durationMin = 1)
        assertEquals(FareCalculator.MIN_FARE, FareCalculator.estimatePrice(tiny), 1e-9)
    }

    @Test
    fun price_matchesFormulaAndRoundsToCents() {
        val route = RouteEstimate(distanceKm = 6.5, durationMin = 13)
        // 1.50 + 6.5 * 0.70 + 13 * 0.15 = 8.00
        assertEquals(8.00, FareCalculator.estimatePrice(route), 1e-9)

        val odd = RouteEstimate(distanceKm = 3.333, durationMin = 7)
        val price = FareCalculator.estimatePrice(odd)
        assertEquals(price, Math.round(price * 100) / 100.0, 1e-9)
    }

    @Test
    fun price_growsWithDistance() {
        val short = FareCalculator.estimate(aliados, boavista).price
        val long = FareCalculator.estimate(aliados, lisboa).price
        assertTrue(long > short)
    }

    @Test
    fun route_durationIsAtLeastOneMinute() {
        val route = FareCalculator.estimateRoute(aliados, aliados)
        assertEquals(0.0, route.distanceKm, 1e-9)
        assertEquals(1, route.durationMin)
    }

    @Test
    fun roadEstimate_usesTheRouteValuesAndKeepsThePath() {
        val path = listOf(aliados, boavista)
        val estimate = FareCalculator.estimateForRoad(distanceKm = 6.5, durationMin = 13, path = path)

        assertEquals(8.00, estimate.price, 1e-9)
        assertEquals(path, estimate.path)
        assertTrue(estimate.byRoad)
        assertFalse(FareCalculator.estimate(aliados, boavista).byRoad)
    }

    @Test
    fun roadEstimate_durationIsAtLeastOneMinute() {
        val estimate = FareCalculator.estimateForRoad(distanceKm = 0.3, durationMin = 0, path = emptyList())
        assertEquals(1, estimate.route.durationMin)
    }

    @Test
    fun route_appliesDetourFactor() {
        val straight = FareCalculator.haversineKm(aliados, boavista)
        val route = FareCalculator.estimateRoute(aliados, boavista)
        assertEquals(straight * FareCalculator.DETOUR_FACTOR, route.distanceKm, 1e-9)
    }
}

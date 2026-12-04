package pt.kaminho.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pt.kaminho.app.data.model.Place
import pt.kaminho.app.data.model.Trip

class NearbyRequestsTest {

    private val aliados = Place("Aliados", 41.1496, -8.6110)
    private val trindade = Trip(id = "perto", origin = Place("Trindade", 41.1525, -8.6094))
    private val boavista = Trip(id = "medio", origin = Place("Boavista", 41.1580, -8.6290))
    private val matosinhos = Trip(id = "longe", origin = Place("Matosinhos", 41.1844, -8.6963))
    private val semCoordenadas = Trip(id = "antigo", origin = Place("Rua X"))

    @Test
    fun US03_without_driver_location_keeps_order_and_has_no_distance() {
        val result = NearbyRequests.build(listOf(matosinhos, trindade), null, null)

        assertEquals(listOf("longe", "perto"), result.map { it.trip.id })
        assertTrue(result.all { it.distanceKm == null })
    }

    @Test
    fun US03_requests_are_sorted_by_distance_to_pickup() {
        val result = NearbyRequests.build(listOf(matosinhos, boavista, trindade), aliados, null)

        assertEquals(listOf("perto", "medio", "longe"), result.map { it.trip.id })
        assertEquals(0.35, result.first().distanceKm!!, 0.1)
    }

    @Test
    fun US03_max_distance_filter_hides_far_requests() {
        val result = NearbyRequests.build(listOf(matosinhos, boavista, trindade), aliados, 2.0)

        assertEquals(listOf("perto", "medio"), result.map { it.trip.id })
    }

    @Test
    fun US03_requests_without_coordinates_stay_visible_at_the_end() {
        val result = NearbyRequests.build(listOf(semCoordenadas, matosinhos, trindade), aliados, 2.0)

        assertEquals(listOf("perto", "antigo"), result.map { it.trip.id })
        assertNull(result.last().distanceKm)
    }
}

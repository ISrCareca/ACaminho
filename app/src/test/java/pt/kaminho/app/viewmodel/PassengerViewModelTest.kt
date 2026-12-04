package pt.kaminho.app.viewmodel

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pt.kaminho.app.data.geo.DrivingRoute
import pt.kaminho.app.data.model.Place
import pt.kaminho.app.data.model.Trip
import pt.kaminho.app.data.model.TripStatus
import pt.kaminho.app.data.model.User
import pt.kaminho.app.data.model.UserRole
import pt.kaminho.app.data.model.Vehicle
import pt.kaminho.app.domain.FareCalculator
import pt.kaminho.app.domain.TripActor
import pt.kaminho.app.fakes.FakeGeocodingRepository
import pt.kaminho.app.fakes.FakeLocationRepository
import pt.kaminho.app.fakes.FakeRouteRepository
import pt.kaminho.app.fakes.FakeTripRatingRepository
import pt.kaminho.app.fakes.FakeTripRepository
import pt.kaminho.app.fakes.MainDispatcherRule

class PassengerViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val trindade = Place("Trindade, Porto", 41.1525, -8.6094)
    private val boavista = Place("Boavista, Porto", 41.1580, -8.6290)

    private val geocoding = FakeGeocodingRepository().apply {
        places["Trindade"] = trindade
        places["Boavista"] = boavista
    }
    private val location = FakeLocationRepository()
    private val trips = FakeTripRepository()
    private val ratings = FakeTripRatingRepository()
    private val viewModel = PassengerViewModel(geocoding, location, trips, ratings)

    private fun trip(status: TripStatus, driverId: String = "") = Trip(
        id = "trip-1",
        passengerId = "pax-1",
        driverId = driverId,
        origin = trindade,
        destination = boavista,
        status = status
    )

    private fun fillAndEstimate(pickup: String = "Trindade", destination: String = "Boavista") {
        viewModel.onPickupTextChange(pickup)
        viewModel.onDestinationTextChange(destination)
        viewModel.calculateEstimate()
    }

    @Test
    fun US02_missing_fields_show_errors_and_nothing_is_searched() {
        fillAndEstimate(pickup = "", destination = " ")

        val state = viewModel.state.value
        assertEquals("Indica o local de recolha.", state.pickupError)
        assertEquals("Indica o destino.", state.destinationError)
        assertTrue(geocoding.searches.isEmpty())
        assertNull(state.estimate)
    }

    @Test
    fun US02_estimate_is_calculated_from_the_geocoded_places() {
        fillAndEstimate()

        val state = viewModel.state.value
        assertEquals(trindade, state.pickup)
        assertEquals(boavista, state.destination)
        assertNotNull(state.estimate)
        assertTrue(state.estimate!!.price >= 3.5)
        assertFalse(state.calculating)
    }

    @Test
    fun US09_estimate_uses_the_road_route_when_the_service_answers() {
        val path = listOf(trindade, Place("Ponto 2", 41.155, -8.62), boavista)
        val routes = FakeRouteRepository(DrivingRoute(distanceKm = 2.8, durationMin = 7, geometry = path))
        val withRoutes = PassengerViewModel(geocoding, location, trips, ratings, routes)

        withRoutes.onPickupTextChange("Trindade")
        withRoutes.onDestinationTextChange("Boavista")
        withRoutes.calculateEstimate()

        val estimate = withRoutes.state.value.estimate!!
        assertEquals(2.8, estimate.route.distanceKm, 0.001)
        assertEquals(7, estimate.route.durationMin)
        assertEquals(path, estimate.path)
        assertEquals(listOf(trindade to boavista), routes.calls)

        withRoutes.requestTrip("pax-1")
        assertEquals(2.8, trips.createdTrips.single().distanceKm, 0.001)
        assertEquals(path, withRoutes.state.value.tripPath)
    }

    @Test
    fun US09_without_route_service_the_straight_line_estimate_is_used() {
        val withRoutes = PassengerViewModel(geocoding, location, trips, ratings, FakeRouteRepository(null))

        withRoutes.onPickupTextChange("Trindade")
        withRoutes.onDestinationTextChange("Boavista")
        withRoutes.calculateEstimate()

        val estimate = withRoutes.state.value.estimate!!
        assertFalse(estimate.byRoad)
        assertEquals(FareCalculator.estimate(trindade, boavista), estimate)
        assertNull(withRoutes.state.value.error)
    }

    @Test
    fun US09_reopening_the_app_loads_the_route_of_the_active_trip() {
        val path = listOf(trindade, boavista)
        val routes = FakeRouteRepository(DrivingRoute(distanceKm = 2.8, durationMin = 7, geometry = path))
        val withRoutes = PassengerViewModel(geocoding, location, trips, ratings, routes)
        trips.activePassengerTrip = trip(TripStatus.ACCEPTED, driverId = "drv-1")

        withRoutes.load("pax-1")

        assertEquals(path, withRoutes.state.value.tripPath)
    }

    @Test
    fun US02_unknown_address_shows_error_and_no_estimate() {
        fillAndEstimate(destination = "Rua que não existe")

        val state = viewModel.state.value
        assertNull(state.estimate)
        assertEquals("Não encontrámos o destino. Experimenta acrescentar a localidade.", state.error)
    }

    @Test
    fun US02_geocoding_without_network_shows_a_clear_message() {
        geocoding.searchError = IOException("timeout")

        fillAndEstimate()

        assertEquals(
            "Não foi possível procurar moradas. Verifica a ligação à internet.",
            viewModel.state.value.error
        )
    }

    @Test
    fun US02_editing_a_field_discards_the_previous_estimate() {
        fillAndEstimate()
        viewModel.onDestinationTextChange("Campanhã")

        val state = viewModel.state.value
        assertNull(state.estimate)
        assertNull(state.destination)
    }

    @Test
    fun US02_valid_request_is_persisted_with_coordinates_and_price() {
        fillAndEstimate()
        val estimate = viewModel.state.value.estimate!!

        viewModel.requestTrip("pax-1")

        val created = trips.createdTrips.single()
        assertEquals("pax-1", created.passengerId)
        assertEquals("", created.driverId)
        assertEquals(TripStatus.REQUESTED, created.status)
        assertEquals(trindade, created.origin)
        assertEquals(estimate.price, created.estimatedPrice, 0.001)
        assertEquals(estimate.route.distanceKm, created.distanceKm, 0.001)
        assertTrue(viewModel.state.value.requestSent)
    }

    @Test
    fun US02_request_without_estimate_is_ignored() {
        viewModel.onPickupTextChange("Trindade")
        viewModel.onDestinationTextChange("Boavista")

        viewModel.requestTrip("pax-1")

        assertTrue(trips.createdTrips.isEmpty())
    }

    @Test
    fun US02_network_failure_never_reports_the_trip_as_created() {
        trips.createError = RuntimeException("Sem ligação à internet.")
        fillAndEstimate()

        viewModel.requestTrip("pax-1")

        val state = viewModel.state.value
        assertFalse(state.requestSent)
        assertNull(state.currentTrip)
        assertEquals("Sem ligação à internet.", state.error)
    }

    @Test
    fun US09_current_location_fills_the_pickup_with_the_resolved_address() {
        location.place = Place(lat = 41.1496, lng = -8.6110)
        geocoding.reverseName = "Praça da Liberdade, Porto"

        viewModel.useCurrentLocation()

        val state = viewModel.state.value
        assertEquals("Praça da Liberdade, Porto", state.pickupText)
        assertEquals(41.1496, state.pickup!!.lat, 0.0001)
        assertFalse(state.locating)
    }

    @Test
    fun US09_without_location_the_passenger_can_still_type_the_address() {
        location.place = null

        viewModel.useCurrentLocation()

        val state = viewModel.state.value
        assertNull(state.pickup)
        assertEquals(
            "Não foi possível obter a tua localização. Escreve a morada de recolha.",
            state.error
        )
    }

    @Test
    fun US04_passenger_sees_status_changes_and_driver_details_in_real_time() {
        trips.users["drv-1"] = User(id = "drv-1", name = "Rui Motorista", role = UserRole.DRIVER)
        trips.vehicles["drv-1"] = Vehicle(brand = "Toyota", model = "Corolla", plate = "AA-11-BB")
        ratings.scoresByTarget["drv-1"] = mutableListOf(5, 4)

        fillAndEstimate()
        viewModel.requestTrip("pax-1")
        trips.emitTrip(trip(TripStatus.ACCEPTED, driverId = "drv-1"))

        val state = viewModel.state.value
        assertEquals(TripStatus.ACCEPTED, state.currentTrip?.status)
        assertEquals("Rui Motorista", state.driverName)
        assertEquals("Toyota Corolla", state.vehicleName)
        assertEquals("AA-11-BB", state.vehiclePlate)
        assertEquals(4.5, state.driverRating!!, 0.0001)

        trips.emitTrip(trip(TripStatus.IN_PROGRESS, driverId = "drv-1"))
        assertEquals(TripStatus.IN_PROGRESS, viewModel.state.value.currentTrip?.status)
    }

    @Test
    fun US04_reopening_the_app_restores_the_active_trip() {
        trips.activePassengerTrip = trip(TripStatus.DRIVER_ARRIVED, driverId = "drv-1")

        viewModel.load("pax-1")

        val state = viewModel.state.value
        assertEquals(TripStatus.DRIVER_ARRIVED, state.currentTrip?.status)
        assertTrue(state.hasActiveTrip)
        assertEquals(1, trips.activeSubscriptions)
    }

    @Test
    fun US04_passenger_cancels_only_while_waiting_for_a_driver() {
        trips.activePassengerTrip = trip(TripStatus.REQUESTED)
        viewModel.load("pax-1")
        assertTrue(viewModel.state.value.canCancel)

        viewModel.cancelCurrentTrip("pax-1")
        assertEquals(listOf("trip-1" to TripActor.PASSENGER), trips.cancelCalls)

        trips.emitTrip(trip(TripStatus.ACCEPTED, driverId = "drv-1"))
        assertFalse(viewModel.state.value.canCancel)
    }

    @Test
    fun US04_cannot_request_a_second_trip_while_one_is_active() {
        trips.activePassengerTrip = trip(TripStatus.REQUESTED)
        viewModel.load("pax-1")
        fillAndEstimate()

        viewModel.requestTrip("pax-1")

        assertTrue(trips.createdTrips.isEmpty())
    }
}

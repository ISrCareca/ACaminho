package pt.kaminho.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import pt.kaminho.app.data.geo.DrivingRoute
import pt.kaminho.app.data.model.DriverStatus
import pt.kaminho.app.data.model.Place
import pt.kaminho.app.data.model.Trip
import pt.kaminho.app.data.model.TripStatus
import pt.kaminho.app.domain.TripActor
import pt.kaminho.app.fakes.FakeDriverRepository
import pt.kaminho.app.fakes.FakeLocationRepository
import pt.kaminho.app.fakes.FakeRouteRepository
import pt.kaminho.app.fakes.FakeTripRepository
import pt.kaminho.app.fakes.MainDispatcherRule

class DriverViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val drivers = FakeDriverRepository()
    private val trips = FakeTripRepository()
    private val viewModel = DriverViewModel(drivers, trips)

    private val request = Trip(
        id = "trip-1",
        passengerId = "pax-1",
        origin = Place("Trindade"),
        destination = Place("Boavista"),
        status = TripStatus.REQUESTED
    )

    private fun goOnlineWithRequest() {
        viewModel.load("drv-1")
        viewModel.setOnline(true)
        trips.emitRequested(listOf(request))
    }

    @Test
    fun US03_online_driver_receives_available_requests() {
        goOnlineWithRequest()

        assertEquals(DriverStatus.ONLINE, drivers.status)
        assertEquals(listOf(request), viewModel.state.value.trips)
    }

    @Test
    fun US03_offline_driver_stops_receiving_requests() {
        goOnlineWithRequest()
        viewModel.setOnline(false)

        assertEquals(emptyList<Trip>(), viewModel.state.value.trips)
        assertEquals(0, trips.activeSubscriptions)
    }

    @Test
    fun US03_accepting_a_request_assigns_the_trip_and_blocks_new_requests() {
        goOnlineWithRequest()

        viewModel.acceptTrip(request)

        val state = viewModel.state.value
        assertEquals(DriverStatus.ON_TRIP, state.status)
        assertEquals(TripStatus.ACCEPTED, state.acceptedTrip?.status)
        assertEquals("drv-1", state.acceptedTrip?.driverId)
        assertEquals(0, trips.activeSubscriptions)
    }

    @Test
    fun US03_request_taken_by_another_driver_shows_error_and_keeps_driver_online() {
        goOnlineWithRequest()
        trips.acceptResult = false

        viewModel.acceptTrip(request)

        val state = viewModel.state.value
        assertEquals("Este pedido já não está disponível.", state.error)
        assertEquals(DriverStatus.ONLINE, state.status)
        assertNull(state.acceptedTrip)
    }

    @Test
    fun US04_driver_completes_the_full_trip_flow_and_returns_online() {
        goOnlineWithRequest()
        viewModel.acceptTrip(request)

        viewModel.driverArrived()
        assertEquals(TripStatus.DRIVER_ARRIVED, viewModel.state.value.acceptedTrip?.status)
        viewModel.startTrip()
        assertEquals(TripStatus.IN_PROGRESS, viewModel.state.value.acceptedTrip?.status)
        viewModel.completeTrip()

        val state = viewModel.state.value
        assertEquals(listOf("arrived", "start", "complete"), trips.advanceCalls)
        assertNull(state.acceptedTrip)
        assertEquals(DriverStatus.ONLINE, state.status)
    }

    @Test
    fun US04_out_of_order_actions_are_ignored() {
        goOnlineWithRequest()
        viewModel.acceptTrip(request)

        viewModel.completeTrip()
        viewModel.startTrip()

        assertEquals(emptyList<String>(), trips.advanceCalls)
        assertEquals(TripStatus.ACCEPTED, viewModel.state.value.acceptedTrip?.status)
    }

    @Test
    fun US04_driver_cannot_go_offline_during_a_trip() {
        goOnlineWithRequest()
        viewModel.acceptTrip(request)

        viewModel.setOnline(false)

        assertEquals(DriverStatus.ON_TRIP, viewModel.state.value.status)
    }

    @Test
    fun US04_driver_cancels_before_start_and_becomes_available_again() {
        goOnlineWithRequest()
        viewModel.acceptTrip(request)

        viewModel.cancelAcceptedTrip()

        assertEquals(listOf("trip-1" to TripActor.DRIVER), trips.cancelCalls)
        assertEquals(DriverStatus.ONLINE, viewModel.state.value.status)
        assertEquals(1, trips.activeSubscriptions)
    }

    @Test
    fun US03_online_driver_sees_distance_to_pickup_and_can_filter() {
        val located = DriverViewModel(drivers, trips, FakeLocationRepository(Place("Aliados", 41.1496, -8.6110)))
        val near = request.copy(id = "perto", origin = Place("Trindade", 41.1525, -8.6094))
        val far = request.copy(id = "longe", origin = Place("Matosinhos", 41.1844, -8.6963))

        located.load("drv-1")
        located.setOnline(true)
        trips.emitRequested(listOf(far, near))

        assertEquals(listOf("perto", "longe"), located.state.value.nearbyRequests.map { it.trip.id })
        located.setMaxDistance(2.0)
        assertEquals(listOf("perto"), located.state.value.nearbyRequests.map { it.trip.id })
    }

    @Test
    fun US03_location_failure_keeps_the_request_list() {
        val failing = FakeLocationRepository().apply { error = SecurityException("sem permissão") }
        val located = DriverViewModel(drivers, trips, failing)

        located.load("drv-1")
        located.setOnline(true)
        trips.emitRequested(listOf(request))

        val state = located.state.value
        assertNull(state.driverPosition)
        assertNull(state.error)
        assertEquals(listOf(request), state.nearbyRequests.map { it.trip })
    }

    @Test
    fun US09_accepted_trip_shows_the_road_route_on_the_driver_map() {
        val pickup = Place("Trindade", 41.1525, -8.6094)
        val destination = Place("Boavista", 41.1580, -8.6290)
        val path = listOf(pickup, destination)
        val routes = FakeRouteRepository(DrivingRoute(distanceKm = 2.8, durationMin = 7, geometry = path))
        val withRoutes = DriverViewModel(drivers, trips, routes = routes)
        val located = request.copy(origin = pickup, destination = destination)

        withRoutes.load("drv-1")
        withRoutes.setOnline(true)
        withRoutes.acceptTrip(located)
        assertEquals(path, withRoutes.state.value.tripPath)

        withRoutes.cancelAcceptedTrip()
        assertEquals(emptyList<Place>(), withRoutes.state.value.tripPath)
    }

    @Test
    fun US04_driver_on_trip_recovers_the_trip_after_reopening_the_app() {
        drivers.status = DriverStatus.ON_TRIP
        trips.activeDriverTrip = request.copy(driverId = "drv-1", status = TripStatus.IN_PROGRESS)

        viewModel.load("drv-1")

        assertEquals(TripStatus.IN_PROGRESS, viewModel.state.value.acceptedTrip?.status)
    }

    @Test
    fun US09_driver_on_trip_gets_the_position_back_after_reopening_the_app() {
        drivers.status = DriverStatus.ON_TRIP
        trips.activeDriverTrip = request.copy(driverId = "drv-1", status = TripStatus.ACCEPTED)
        val here = Place("Aliados", 41.1496, -8.6110)
        val located = DriverViewModel(drivers, trips, FakeLocationRepository(here))

        located.load("drv-1")

        assertEquals(here, located.state.value.driverPosition)
    }
}

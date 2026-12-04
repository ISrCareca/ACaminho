package pt.kaminho.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pt.kaminho.app.data.model.UserRole
import pt.kaminho.app.fakes.FakeTripRatingRepository
import pt.kaminho.app.fakes.FakeVehicleRepository
import pt.kaminho.app.fakes.MainDispatcherRule

class VehicleAndRatingViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun US05_invalid_vehicle_is_not_saved() {
        val repository = FakeVehicleRepository()
        val viewModel = VehicleViewModel(repository)

        viewModel.saveVehicle("drv-1", brand = "", model = "Corolla", year = "2020", plate = "AA-11-BB", photoUrl = "")

        assertEquals("Indica a marca do veículo.", viewModel.state.value.error)
        assertTrue(repository.saved.isEmpty())
    }

    @Test
    fun US05_valid_vehicle_is_saved_and_reloaded() {
        val repository = FakeVehicleRepository()
        val viewModel = VehicleViewModel(repository)

        viewModel.saveVehicle("drv-1", "Toyota", "Corolla", "2020", "aa-11-bb", "https://img.pt/c.jpg")

        assertEquals("Dados do veículo guardados.", viewModel.state.value.message)
        assertEquals("AA-11-BB", repository.saved["drv-1"]?.plate)

        val reopened = VehicleViewModel(repository)
        reopened.load("drv-1")
        assertEquals("Toyota", reopened.state.value.vehicle?.brand)
    }

    @Test
    fun US06_passenger_rates_driver_once_and_average_is_updated() {
        val repository = FakeTripRatingRepository().apply { targetId = "drv-1" }
        val viewModel = TripRatingViewModel(repository)

        viewModel.loadTripRating("trip-1", "pax-1", UserRole.PASSENGER)
        viewModel.selectScore(4)
        viewModel.submitSelectedRating()

        val state = viewModel.state.value
        assertEquals(4, state.existingScore)
        assertEquals("Avaliação guardada.", state.message)
        assertEquals(4.0, state.summary.average!!, 0.0001)

        // Depois de enviada, a avaliação não pode ser alterada nem repetida.
        viewModel.selectScore(1)
        viewModel.submitSelectedRating()
        assertEquals(4, viewModel.state.value.existingScore)
        assertEquals(1, repository.ratings.size)
    }

    @Test
    fun US06_score_outside_1_to_5_is_ignored() {
        val viewModel = TripRatingViewModel(FakeTripRatingRepository())
        viewModel.loadTripRating("trip-1", "pax-1", UserRole.PASSENGER)

        viewModel.selectScore(7)
        viewModel.submitSelectedRating()

        assertEquals(0, viewModel.state.value.selectedScore)
        assertNull(viewModel.state.value.existingScore)
    }
}

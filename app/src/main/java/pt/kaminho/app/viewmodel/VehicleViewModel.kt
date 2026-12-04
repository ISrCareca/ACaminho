package pt.kaminho.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pt.kaminho.app.data.firebase.toUserMessage
import pt.kaminho.app.data.model.Vehicle
import pt.kaminho.app.data.repository.FirestoreVehicleRepository
import pt.kaminho.app.data.repository.VehicleRepository
import pt.kaminho.app.domain.VehicleValidation
import pt.kaminho.app.domain.VehicleValidator

data class VehicleProfileUiState(
    val loading: Boolean = false,
    val saving: Boolean = false,
    val vehicle: Vehicle? = null,
    val message: String? = null,
    val error: String? = null
)

class VehicleViewModel(
    private val repository: VehicleRepository = FirestoreVehicleRepository()
) : ViewModel() {

    private val _state = MutableStateFlow(VehicleProfileUiState())
    val state: StateFlow<VehicleProfileUiState> = _state.asStateFlow()

    private var loadedDriverId: String? = null

    fun load(driverId: String) {
        if (driverId.isBlank()) {
            _state.update { it.copy(loading = false, error = "Não foi possível identificar o motorista.") }
            return
        }
        if (loadedDriverId == driverId && !_state.value.loading) return

        loadedDriverId = driverId
        _state.value = VehicleProfileUiState(loading = true)

        viewModelScope.launch {
            _state.value = try {
                VehicleProfileUiState(vehicle = repository.getVehicleForDriver(driverId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                VehicleProfileUiState(error = e.toUserMessage())
            }
        }
    }

    fun saveVehicle(
        driverId: String,
        brand: String,
        model: String,
        year: String,
        plate: String,
        photoUrl: String
    ) {
        val validation = VehicleValidator.validate(driverId, brand, model, year, plate, photoUrl)
        if (validation is VehicleValidation.Invalid) {
            _state.update { it.copy(saving = false, message = null, error = validation.message) }
            return
        }
        val input = (validation as VehicleValidation.Valid).vehicle

        _state.update { it.copy(saving = true, message = null, error = null) }

        viewModelScope.launch {
            try {
                val savedVehicle = repository.saveVehicle(driverId, input)
                _state.value = VehicleProfileUiState(
                    vehicle = savedVehicle,
                    message = "Dados do veículo guardados."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, message = null, error = e.toUserMessage()) }
            }
        }
    }
}

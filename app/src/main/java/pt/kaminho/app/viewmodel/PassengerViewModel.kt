package pt.kaminho.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.firebase.firestore.ListenerRegistration
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pt.kaminho.app.data.firebase.toUserMessage
import pt.kaminho.app.data.model.Place
import pt.kaminho.app.data.model.Trip
import pt.kaminho.app.data.repository.GeocodingException
import pt.kaminho.app.data.repository.GeocodingRepository
import pt.kaminho.app.data.repository.LocationRepository
import pt.kaminho.app.data.repository.TripRepository
import pt.kaminho.app.data.repository.TripRatingRepository
import pt.kaminho.app.domain.FareCalculator
import pt.kaminho.app.domain.FareEstimate

data class PassengerUiState(
    val busy: Boolean = false,
    val requestSent: Boolean = false,
    val error: String? = null,
    val currentTrip: Trip? = null,
    val driverName: String? = null,
    val driverRating: Double? = null,
    val vehicleName: String? = null,
    val vehiclePlate: String? = null,
    val vehiclePhotoUrl: String? = null,

    // Fase 2: definição da viagem e estimativa de preço.
    val pickupText: String = "",
    val destinationText: String = "",
    val pickup: Place? = null,
    val destination: Place? = null,
    val estimate: FareEstimate? = null,
    val calculating: Boolean = false,
    val locating: Boolean = false
)

class PassengerViewModel(
    private val geocoding: GeocodingRepository,
    private val location: LocationRepository,
    private val repo: TripRepository = TripRepository(),
    private val ratingRepository: TripRatingRepository = TripRatingRepository()
) : ViewModel() {

    private val _state = MutableStateFlow(PassengerUiState())
    val state: StateFlow<PassengerUiState> = _state.asStateFlow()

    private var tripListener: ListenerRegistration? = null
    private var loadedDriverId: String? = null
    private var loadedPassengerId: String? = null


    fun load(passengerId: String) {
        if (loadedPassengerId == passengerId) return
        loadedPassengerId = passengerId
        viewModelScope.launch {
            try {
                val activeTrip = repo.getActiveTripForPassenger(passengerId)
                if (activeTrip != null) {
                    _state.update {
                        it.copy(
                            requestSent = true,
                            currentTrip = activeTrip,
                            error = null
                        )
                    }
                    if (activeTrip.id.isNotBlank()) observeTrip(activeTrip.id)
                    if (activeTrip.driverId.isNotBlank()) {
                        loadedDriverId = activeTrip.driverId
                        loadDriver(activeTrip.driverId)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = e.toUserMessage()) }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Fase 2: origem, destino e estimativa
    // ---------------------------------------------------------------------

    fun onPickupTextChange(text: String) {
        // Alterar o texto invalida o local e a estimativa já calculados.
        _state.update {
            it.copy(pickupText = text, pickup = null, estimate = null, error = null)
        }
    }

    fun onDestinationTextChange(text: String) {
        _state.update {
            it.copy(destinationText = text, destination = null, estimate = null, error = null)
        }
    }

    /** Procura os dois locais (se ainda não estiverem resolvidos) e calcula a estimativa. */
    fun calculateEstimate() {
        val start = _state.value
        if (start.calculating || start.busy) return
        if (start.pickupText.isBlank() || start.destinationText.isBlank()) {
            _state.update { it.copy(error = "Indica o local de recolha e o destino.") }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(calculating = true, error = null, estimate = null) }
            try {
                val pickup = start.pickup ?: geocoding.search(start.pickupText)
                    ?: return@launch failCalculation(
                        "Não encontrámos o local de recolha. Experimenta acrescentar a localidade."
                    )
                val destination = start.destination ?: geocoding.search(start.destinationText)
                    ?: return@launch failCalculation(
                        "Não encontrámos o destino. Experimenta acrescentar a localidade."
                    )

                // Se o utilizador mexeu nos campos durante a pesquisa, descarta o resultado.
                val now = _state.value
                if (now.pickupText != start.pickupText ||
                    now.destinationText != start.destinationText
                ) {
                    _state.update { it.copy(calculating = false) }
                    return@launch
                }

                if (FareCalculator.haversineKm(pickup, destination) < FareCalculator.MIN_TRIP_STRAIGHT_KM) {
                    return@launch failCalculation(
                        "A recolha e o destino são demasiado próximos."
                    )
                }

                _state.update {
                    it.copy(
                        calculating = false,
                        pickup = pickup,
                        destination = destination,
                        estimate = FareCalculator.estimate(pickup, destination)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeocodingException) {
                failCalculation(e.message ?: GEOCODING_ERROR)
            } catch (e: IOException) {
                failCalculation(GEOCODING_ERROR)
            } catch (e: Exception) {
                failCalculation(e.toUserMessage())
            }
        }
    }

    private fun failCalculation(message: String) {
        _state.update { it.copy(calculating = false, error = message) }
    }

    /** Usa a localização atual como local de recolha (a permissão já foi concedida). */
    fun useCurrentLocation() {
        val start = _state.value
        if (start.locating || start.busy) return

        viewModelScope.launch {
            _state.update { it.copy(locating = true, error = null) }
            try {
                val here = location.currentPlace()
                if (here == null) {
                    _state.update {
                        it.copy(
                            locating = false,
                            error = "Não foi possível obter a tua localização. Escreve a morada de recolha."
                        )
                    }
                    return@launch
                }

                val resolvedName = try {
                    geocoding.reverse(here.lat, here.lng)
                } catch (e: IOException) {
                    null
                }
                val name = resolvedName ?: "A minha localização"

                _state.update {
                    it.copy(
                        locating = false,
                        pickupText = name,
                        pickup = here.copy(name = name),
                        estimate = null
                    )
                }

                if (_state.value.destinationText.isNotBlank()) calculateEstimate()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(locating = false, error = e.toUserMessage()) }
            }
        }
    }

    fun onLocationPermissionDenied() {
        _state.update {
            it.copy(error = "Sem permissão de localização. Escreve a morada de recolha.")
        }
    }

    // ---------------------------------------------------------------------
    // Pedido e cancelamento
    // ---------------------------------------------------------------------

    fun cancelCurrentTrip(passengerId: String) {
        val trip = _state.value.currentTrip ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val cancelled = repo.cancelTrip(
                    tripId = trip.id,
                    actorId = passengerId,
                    actorIsDriver = false
                )
                _state.update {
                    it.copy(
                        busy = false,
                        error = if (cancelled) null else "Esta viagem já não pode ser cancelada."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = e.toUserMessage()) }
            }
        }
    }

    /** Cria o pedido com os locais e a estimativa já calculados. */
    fun requestTrip(passengerId: String) {
        val start = _state.value
        val pickup = start.pickup
        val destination = start.destination
        val estimate = start.estimate
        if (pickup == null || destination == null || estimate == null || start.busy) return

        viewModelScope.launch {
            loadedDriverId = null
            _state.update {
                it.copy(
                    busy = true,
                    error = null,
                    requestSent = false,
                    currentTrip = null,
                    driverName = null,
                    driverRating = null,
                    vehicleName = null,
                    vehiclePlate = null,
                    vehiclePhotoUrl = null
                )
            }

            try {
                val trip = Trip(
                    passengerId = passengerId,
                    driverId = "",
                    origin = pickup,
                    destination = destination,
                    estimatedPrice = estimate.price,
                    distanceKm = estimate.route.distanceKm,
                    durationMin = estimate.route.durationMin,
                    finalPrice = 0.0
                )

                val tripId = repo.createTrip(trip)
                // Mostra logo o pedido; o listener substitui-o pelos dados do Firestore.
                _state.update {
                    it.copy(
                        busy = false,
                        requestSent = true,
                        currentTrip = trip.copy(id = tripId)
                    )
                }
                observeTrip(tripId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = e.toUserMessage()) }
            }
        }
    }

    private fun observeTrip(tripId: String) {
        tripListener?.remove()

        tripListener = repo.observeTrip(
            tripId = tripId,
            onTripChanged = { trip ->
                _state.update {
                    it.copy(
                        requestSent = true,
                        currentTrip = trip,
                        error = null
                    )
                }

                if (trip.driverId.isNotBlank() && trip.driverId != loadedDriverId) {
                    loadedDriverId = trip.driverId
                    loadDriver(trip.driverId)
                }
            },
            onError = { exception ->
                _state.update { it.copy(error = exception.toUserMessage()) }
            }
        )
    }

    private fun loadDriver(driverId: String) {
        viewModelScope.launch {
            try {
                val user = repo.getUser(driverId)
                val driver = repo.getDriver(driverId)
                val vehicle = repo.getVehicleForDriver(driverId)
                val liveRating = try {
                    ratingRepository.getSummary(driverId).average
                } catch (_: Exception) {
                    null
                }

                val vehicleName = vehicle
                    ?.let {
                        listOf(it.brand, it.model)
                            .filter { value -> value.isNotBlank() }
                            .joinToString(" ")
                    }
                    ?.takeIf { it.isNotBlank() }

                val vehiclePlate = vehicle
                    ?.plate
                    ?.takeIf { it.isNotBlank() }

                val vehiclePhotoUrl = vehicle
                    ?.photoUrl
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }

                _state.update {
                    it.copy(
                        driverName = user?.name?.takeIf { name -> name.isNotBlank() },
                        driverRating = liveRating ?: driver?.rating,
                        vehicleName = vehicleName,
                        vehiclePlate = vehiclePlate,
                        vehiclePhotoUrl = vehiclePhotoUrl
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = e.toUserMessage()) }
            }
        }
    }

    override fun onCleared() {
        tripListener?.remove()
        tripListener = null
        super.onCleared()
    }

    companion object {
        private const val GEOCODING_ERROR =
            "Não foi possível procurar moradas. Verifica a ligação à internet."

        /** Fábrica que fornece os repositórios que precisam de contexto Android. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                PassengerViewModel(
                    geocoding = GeocodingRepository(app),
                    location = LocationRepository(app)
                )
            }
        }
    }
}

package pt.kaminho.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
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
import pt.kaminho.app.data.model.hasCoordinates
import pt.kaminho.app.data.repository.AndroidGeocodingRepository
import pt.kaminho.app.data.repository.FirestoreTripRatingRepository
import pt.kaminho.app.data.repository.FirestoreTripRepository
import pt.kaminho.app.data.repository.FusedLocationRepository
import pt.kaminho.app.data.repository.GeocodingException
import pt.kaminho.app.data.repository.GeocodingRepository
import pt.kaminho.app.data.repository.LocationRepository
import pt.kaminho.app.data.repository.OsrmRouteRepository
import pt.kaminho.app.data.repository.RouteRepository
import pt.kaminho.app.data.repository.Subscription
import pt.kaminho.app.data.repository.TripRatingRepository
import pt.kaminho.app.data.repository.TripRepository
import pt.kaminho.app.domain.FareCalculator
import pt.kaminho.app.domain.FareEstimate
import pt.kaminho.app.domain.TripActor
import pt.kaminho.app.domain.TripRequestValidator
import pt.kaminho.app.domain.TripRules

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
    val pickupError: String? = null,
    val destinationError: String? = null,
    val pickup: Place? = null,
    val destination: Place? = null,
    val estimate: FareEstimate? = null,
    val calculating: Boolean = false,
    val locating: Boolean = false,
    // Percurso por estrada da viagem ativa (vazio se o serviço de rotas falhar).
    val tripPath: List<Place> = emptyList()
) {
    val hasActiveTrip: Boolean
        get() = currentTrip?.let { TripRules.isActive(it.status) } == true

    val canCancel: Boolean
        get() = TripRules.canCancel(currentTrip?.status, TripActor.PASSENGER)
}

class PassengerViewModel(
    private val geocoding: GeocodingRepository,
    private val location: LocationRepository,
    private val repo: TripRepository = FirestoreTripRepository(),
    private val ratingRepository: TripRatingRepository = FirestoreTripRatingRepository(),
    private val routes: RouteRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(PassengerUiState())
    val state: StateFlow<PassengerUiState> = _state.asStateFlow()

    private var tripSubscription: Subscription? = null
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
                    loadTripPath(activeTrip)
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
            it.copy(pickupText = text, pickup = null, estimate = null, error = null, pickupError = null)
        }
    }

    fun onDestinationTextChange(text: String) {
        _state.update {
            it.copy(
                destinationText = text,
                destination = null,
                estimate = null,
                error = null,
                destinationError = null
            )
        }
    }

    /** Procura os dois locais (se ainda não estiverem resolvidos) e calcula a estimativa. */
    fun calculateEstimate() {
        val start = _state.value
        if (start.calculating || start.busy) return

        val validation = TripRequestValidator.validate(start.pickupText, start.destinationText)
        if (!validation.isValid) {
            _state.update {
                it.copy(
                    pickupError = validation.pickupError,
                    destinationError = validation.destinationError
                )
            }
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

                if (FareCalculator.haversineKm(pickup, destination) < FareCalculator.MIN_TRIP_STRAIGHT_KM) {
                    return@launch failCalculation(
                        "A recolha e o destino são demasiado próximos."
                    )
                }

                val road = routes?.route(pickup, destination)
                val estimate = if (road != null) {
                    FareCalculator.estimateForRoad(road.distanceKm, road.durationMin, road.geometry)
                } else {
                    FareCalculator.estimate(pickup, destination)
                }

                // Se o utilizador mexeu nos campos durante a pesquisa, descarta o resultado.
                val now = _state.value
                if (now.pickupText != start.pickupText ||
                    now.destinationText != start.destinationText
                ) {
                    _state.update { it.copy(calculating = false) }
                    return@launch
                }

                _state.update {
                    it.copy(
                        calculating = false,
                        pickup = pickup,
                        destination = destination,
                        estimate = estimate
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
                        pickupError = null,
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
        if (!_state.value.canCancel) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val cancelled = repo.cancelTrip(
                    tripId = trip.id,
                    actorId = passengerId,
                    actor = TripActor.PASSENGER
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
        if (pickup == null || destination == null || estimate == null) return
        if (start.busy || start.hasActiveTrip) return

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
                    vehiclePhotoUrl = null,
                    tripPath = emptyList()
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
                        currentTrip = trip.copy(id = tripId),
                        tripPath = estimate.path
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
        tripSubscription?.remove()

        tripSubscription = repo.observeTrip(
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

    private fun loadTripPath(trip: Trip) {
        val source = routes ?: return
        if (!trip.origin.hasCoordinates || !trip.destination.hasCoordinates) return
        viewModelScope.launch {
            val road = source.route(trip.origin, trip.destination) ?: return@launch
            _state.update {
                if (it.currentTrip?.id == trip.id) it.copy(tripPath = road.geometry) else it
            }
        }
    }

    private fun loadDriver(driverId: String) {
        viewModelScope.launch {
            try {
                val user = repo.getUser(driverId)
                val driver = repo.getDriver(driverId)
                val vehicle = repo.getVehicleForDriver(driverId)
                val liveRating = try {
                    ratingRepository.getSummary(driverId).average
                } catch (e: CancellationException) {
                    throw e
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
        tripSubscription?.remove()
        tripSubscription = null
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
                    geocoding = AndroidGeocodingRepository(app),
                    location = FusedLocationRepository(app),
                    routes = OsrmRouteRepository()
                )
            }
        }
    }
}

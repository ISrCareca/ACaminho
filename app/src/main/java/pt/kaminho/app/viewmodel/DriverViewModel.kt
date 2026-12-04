package pt.kaminho.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pt.kaminho.app.data.firebase.toUserMessage
import pt.kaminho.app.data.model.DriverStatus
import pt.kaminho.app.data.model.Place
import pt.kaminho.app.data.model.Trip
import pt.kaminho.app.data.model.TripStatus
import pt.kaminho.app.data.model.hasCoordinates
import pt.kaminho.app.data.repository.DriverRepository
import pt.kaminho.app.data.repository.FirestoreDriverRepository
import pt.kaminho.app.data.repository.FirestoreTripRepository
import pt.kaminho.app.data.repository.FusedLocationRepository
import pt.kaminho.app.data.repository.LocationRepository
import pt.kaminho.app.data.repository.OsrmRouteRepository
import pt.kaminho.app.data.repository.RouteRepository
import pt.kaminho.app.data.repository.Subscription
import pt.kaminho.app.data.repository.TripRepository
import pt.kaminho.app.domain.NearbyRequest
import pt.kaminho.app.domain.NearbyRequests
import pt.kaminho.app.domain.TripActor
import pt.kaminho.app.domain.TripRules

data class DriverUiState(
    val online: Boolean = false,
    val status: DriverStatus = DriverStatus.OFFLINE,
    val busy: Boolean = false,
    val error: String? = null,
    val trips: List<Trip> = emptyList(),
    val acceptedTrip: Trip? = null,
    val driverPosition: Place? = null,
    val maxDistanceKm: Double? = null,
    val locating: Boolean = false,
    val tripPath: List<Place> = emptyList()
) {
    val nearbyRequests: List<NearbyRequest>
        get() = NearbyRequests.build(trips, driverPosition, maxDistanceKm)
}

class DriverViewModel(
    private val repo: DriverRepository = FirestoreDriverRepository(),
    private val tripRepo: TripRepository = FirestoreTripRepository(),
    private val location: LocationRepository? = null,
    private val routes: RouteRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(DriverUiState())
    val state: StateFlow<DriverUiState> = _state.asStateFlow()

    private var uid: String? = null
    private var requestedTripsSubscription: Subscription? = null

    fun load(driverId: String) {
        if (uid == driverId) return
        uid = driverId

        viewModelScope.launch {
            try {
                when (repo.getStatus(driverId)) {
                    DriverStatus.OFFLINE -> {
                        stopRequestedTripsListener()
                        _state.update {
                            it.copy(online = false, status = DriverStatus.OFFLINE, trips = emptyList())
                        }
                    }
                    DriverStatus.ONLINE -> {
                        _state.update { it.copy(online = true, status = DriverStatus.ONLINE) }
                        observeRequestedTrips()
                        refreshLocation()
                    }
                    DriverStatus.ON_TRIP -> {
                        stopRequestedTripsListener()
                        val activeTrip = tripRepo.getActiveTripForDriver(driverId)
                        _state.update {
                            it.copy(
                                online = true,
                                status = DriverStatus.ON_TRIP,
                                trips = emptyList(),
                                acceptedTrip = activeTrip
                            )
                        }
                        activeTrip?.let { loadTripPath(it) }
                        refreshLocation()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = e.toUserMessage()) }
            }
        }
    }

    fun setOnline(online: Boolean) {
        val driverId = uid ?: return
        if (!online && _state.value.status == DriverStatus.ON_TRIP) return

        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val newStatus = if (online) DriverStatus.ONLINE else DriverStatus.OFFLINE
                repo.setStatus(driverId, newStatus)
                _state.update {
                    it.copy(
                        online = online,
                        status = newStatus,
                        busy = false,
                        trips = if (online) it.trips else emptyList()
                    )
                }
                if (online) {
                    observeRequestedTrips()
                    refreshLocation()
                } else {
                    stopRequestedTripsListener()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = e.toUserMessage()) }
            }
        }
    }

    fun acceptTrip(trip: Trip) {
        val driverId = uid ?: return

        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val accepted = tripRepo.acceptTrip(tripId = trip.id, driverId = driverId)
                if (!accepted) {
                    _state.update {
                        it.copy(busy = false, error = "Este pedido já não está disponível.")
                    }
                    return@launch
                }

                stopRequestedTripsListener()
                _state.update {
                    it.copy(
                        online = true,
                        status = DriverStatus.ON_TRIP,
                        busy = false,
                        trips = emptyList(),
                        acceptedTrip = trip.copy(driverId = driverId, status = TripStatus.ACCEPTED),
                        tripPath = emptyList()
                    )
                }
                loadTripPath(trip)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = e.toUserMessage()) }
            }
        }
    }

    fun driverArrived() = advance(TripStatus.DRIVER_ARRIVED, "Não foi possível atualizar o estado da viagem.")

    fun startTrip() = advance(TripStatus.IN_PROGRESS, "Não foi possível iniciar a viagem.")

    fun completeTrip() = advance(TripStatus.COMPLETED, "Não foi possível concluir esta viagem.")

    private fun advance(target: TripStatus, failureMessage: String) {
        val driverId = uid ?: return
        val trip = _state.value.acceptedTrip ?: return
        if (!TripRules.canDriverAdvance(trip.status, target)) return

        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val updated = when (target) {
                    TripStatus.DRIVER_ARRIVED -> tripRepo.driverArrived(trip.id, driverId)
                    TripStatus.IN_PROGRESS -> tripRepo.startTrip(trip.id, driverId)
                    TripStatus.COMPLETED -> tripRepo.completeTrip(trip.id, driverId)
                    else -> false
                }
                if (!updated) {
                    _state.update { it.copy(busy = false, error = failureMessage) }
                    return@launch
                }

                if (target == TripStatus.COMPLETED) {
                    _state.update {
                        it.copy(
                            online = true,
                            status = DriverStatus.ONLINE,
                            busy = false,
                            acceptedTrip = null,
                            trips = emptyList(),
                            tripPath = emptyList()
                        )
                    }
                    observeRequestedTrips()
                } else {
                    _state.update {
                        it.copy(
                            busy = false,
                            status = DriverStatus.ON_TRIP,
                            acceptedTrip = trip.copy(
                                status = target,
                                startedAt = if (target == TripStatus.IN_PROGRESS) {
                                    System.currentTimeMillis()
                                } else {
                                    trip.startedAt
                                }
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = e.toUserMessage()) }
            }
        }
    }

    fun cancelAcceptedTrip() {
        val driverId = uid ?: return
        val trip = _state.value.acceptedTrip ?: return
        if (!TripRules.canCancel(trip.status, TripActor.DRIVER)) return

        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val cancelled = tripRepo.cancelTrip(
                    tripId = trip.id,
                    actorId = driverId,
                    actor = TripActor.DRIVER
                )
                if (!cancelled) {
                    _state.update { it.copy(busy = false, error = "Esta viagem já não pode ser cancelada.") }
                    return@launch
                }
                _state.update {
                    it.copy(
                        online = true,
                        status = DriverStatus.ONLINE,
                        busy = false,
                        acceptedTrip = null,
                        trips = emptyList(),
                        tripPath = emptyList(),
                        error = null
                    )
                }
                observeRequestedTrips()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = e.toUserMessage()) }
            }
        }
    }

    fun refreshLocation() {
        val source = location ?: return
        if (_state.value.locating) return

        viewModelScope.launch {
            _state.update { it.copy(locating = true) }
            try {
                val here = source.currentPlace()
                _state.update { it.copy(locating = false, driverPosition = here ?: it.driverPosition) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Sem localização a lista continua a aparecer, só sem distâncias.
                _state.update { it.copy(locating = false) }
            }
        }
    }

    fun setMaxDistance(km: Double?) = _state.update { it.copy(maxDistanceKm = km) }

    private fun loadTripPath(trip: Trip) {
        val source = routes ?: return
        if (!trip.origin.hasCoordinates || !trip.destination.hasCoordinates) return
        viewModelScope.launch {
            val road = source.route(trip.origin, trip.destination) ?: return@launch
            _state.update {
                if (it.acceptedTrip?.id == trip.id) it.copy(tripPath = road.geometry) else it
            }
        }
    }

    private fun observeRequestedTrips() {
        stopRequestedTripsListener()
        requestedTripsSubscription = tripRepo.observeRequestedTrips(
            onTripsChanged = { trips -> _state.update { it.copy(trips = trips) } },
            onError = { exception -> _state.update { it.copy(error = exception.toUserMessage()) } }
        )
    }

    private fun stopRequestedTripsListener() {
        requestedTripsSubscription?.remove()
        requestedTripsSubscription = null
    }

    override fun onCleared() {
        stopRequestedTripsListener()
        super.onCleared()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                DriverViewModel(
                    location = FusedLocationRepository(app),
                    routes = OsrmRouteRepository()
                )
            }
        }
    }
}

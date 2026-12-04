package pt.kaminho.app.fakes

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import pt.kaminho.app.data.geo.DrivingRoute
import pt.kaminho.app.data.model.Driver
import pt.kaminho.app.data.model.DriverStatus
import pt.kaminho.app.data.model.Place
import pt.kaminho.app.data.model.Trip
import pt.kaminho.app.data.model.User
import pt.kaminho.app.data.model.UserRole
import pt.kaminho.app.data.model.Vehicle
import pt.kaminho.app.data.repository.AuthRepository
import pt.kaminho.app.data.repository.DriverRepository
import pt.kaminho.app.data.repository.GeocodingRepository
import pt.kaminho.app.data.repository.LocationRepository
import pt.kaminho.app.data.repository.RouteRepository
import pt.kaminho.app.data.repository.Subscription
import pt.kaminho.app.data.repository.TripRatingRepository
import pt.kaminho.app.data.repository.TripRepository
import pt.kaminho.app.data.repository.VehicleRepository
import pt.kaminho.app.domain.RatingRules
import pt.kaminho.app.domain.RatingSummary
import pt.kaminho.app.domain.TripActor
import pt.kaminho.app.domain.VehicleInput

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(UnconfinedTestDispatcher())
    override fun finished(description: Description) = Dispatchers.resetMain()
}

class FakeTripRepository : TripRepository {
    val createdTrips = mutableListOf<Trip>()
    var createError: Exception? = null
    var acceptResult = true
    var cancelResult = true
    var advanceResult = true
    var activePassengerTrip: Trip? = null
    var activeDriverTrip: Trip? = null
    val users = mutableMapOf<String, User>()
    val vehicles = mutableMapOf<String, Vehicle>()
    val cancelCalls = mutableListOf<Pair<String, TripActor>>()
    val advanceCalls = mutableListOf<String>()

    private var requestedListener: ((List<Trip>) -> Unit)? = null
    private var tripListener: ((Trip) -> Unit)? = null
    var activeSubscriptions = 0
        private set

    fun emitRequested(trips: List<Trip>) = requestedListener?.invoke(trips)
    fun emitTrip(trip: Trip) = tripListener?.invoke(trip)

    override suspend fun createTrip(trip: Trip): String {
        createError?.let { throw it }
        val id = "trip-${createdTrips.size + 1}"
        createdTrips += trip.copy(id = id)
        return id
    }

    override fun observeRequestedTrips(
        onTripsChanged: (List<Trip>) -> Unit,
        onError: (Exception) -> Unit
    ): Subscription {
        requestedListener = onTripsChanged
        activeSubscriptions++
        return Subscription {
            requestedListener = null
            activeSubscriptions--
        }
    }

    override fun observeTrip(
        tripId: String,
        onTripChanged: (Trip) -> Unit,
        onError: (Exception) -> Unit
    ): Subscription {
        tripListener = onTripChanged
        activeSubscriptions++
        return Subscription {
            tripListener = null
            activeSubscriptions--
        }
    }

    override suspend fun acceptTrip(tripId: String, driverId: String) = acceptResult

    override suspend fun cancelTrip(tripId: String, actorId: String, actor: TripActor): Boolean {
        cancelCalls += tripId to actor
        return cancelResult
    }

    override suspend fun driverArrived(tripId: String, driverId: String) =
        advanceResult.also { advanceCalls += "arrived" }

    override suspend fun startTrip(tripId: String, driverId: String) =
        advanceResult.also { advanceCalls += "start" }

    override suspend fun completeTrip(tripId: String, driverId: String) =
        advanceResult.also { advanceCalls += "complete" }

    override suspend fun getActiveTripForDriver(driverId: String) = activeDriverTrip
    override suspend fun getActiveTripForPassenger(passengerId: String) = activePassengerTrip
    override suspend fun getUser(userId: String) = users[userId]
    override suspend fun getDriver(driverId: String) = Driver(id = driverId, userId = driverId)
    override suspend fun getVehicleForDriver(driverId: String) = vehicles[driverId]
}

class FakeDriverRepository(var status: DriverStatus = DriverStatus.OFFLINE) : DriverRepository {
    override suspend fun getStatus(uid: String) = status
    override suspend fun setStatus(uid: String, driverStatus: DriverStatus) {
        status = driverStatus
    }
}

class FakeTripRatingRepository : TripRatingRepository {
    val ratings = mutableMapOf<String, Int>()
    val scoresByTarget = mutableMapOf<String, MutableList<Int>>()
    var targetId = "driver-1"

    override suspend fun getExistingRating(tripId: String, raterId: String) =
        ratings[RatingRules.ratingDocumentId(tripId, raterId)]

    override suspend fun getTargetIdForTrip(tripId: String, raterId: String, raterRole: UserRole) = targetId

    override suspend fun submitRating(tripId: String, raterId: String, raterRole: UserRole, score: Int): String {
        val id = RatingRules.ratingDocumentId(tripId, raterId)
        check(id !in ratings) { "Já enviaste uma avaliação para esta viagem." }
        ratings[id] = score
        scoresByTarget.getOrPut(targetId) { mutableListOf() } += score
        return targetId
    }

    override suspend fun getSummary(targetId: String): RatingSummary =
        RatingRules.summarize(scoresByTarget[targetId].orEmpty())
}

class FakeAuthRepository(
    private val accounts: MutableMap<String, Pair<String, User>> = mutableMapOf()
) : AuthRepository {
    var signedIn: User? = null
    var loginCalls = 0

    fun addAccount(email: String, password: String, user: User) {
        accounts[email] = password to user
    }

    override suspend fun register(name: String, email: String, phone: String, password: String, role: UserRole): User {
        check(email !in accounts) { "Já existe uma conta com este email." }
        val user = User(id = "uid-${accounts.size + 1}", name = name, email = email, phone = phone, role = role)
        accounts[email] = password to user
        signedIn = user
        return user
    }

    override suspend fun login(email: String, password: String): User {
        loginCalls++
        val account = accounts[email]
        check(account != null && account.first == password) { "Email ou palavra-passe incorretos." }
        signedIn = account.second
        return account.second
    }

    override suspend fun currentUser() = signedIn
    override fun logout() {
        signedIn = null
    }
}

class FakeVehicleRepository : VehicleRepository {
    val saved = mutableMapOf<String, Vehicle>()

    override suspend fun getVehicleForDriver(driverId: String) = saved[driverId]

    override suspend fun saveVehicle(driverId: String, input: VehicleInput): Vehicle {
        val vehicle = Vehicle(driverId, driverId, input.brand, input.model, input.plate, input.year, input.photoUrl)
        saved[driverId] = vehicle
        return vehicle
    }
}

class FakeGeocodingRepository : GeocodingRepository {
    val places = mutableMapOf<String, Place>()
    var reverseName: String? = null
    var searchError: Exception? = null
    val searches = mutableListOf<String>()

    override suspend fun search(query: String): Place? {
        searchError?.let { throw it }
        searches += query
        return places[query.trim()]
    }

    override suspend fun reverse(lat: Double, lng: Double): String? = reverseName
}

class FakeRouteRepository(var result: DrivingRoute? = null) : RouteRepository {
    val calls = mutableListOf<Pair<Place, Place>>()

    override suspend fun route(origin: Place, destination: Place): DrivingRoute? {
        calls += origin to destination
        return result
    }
}

class FakeLocationRepository(var place: Place? = null) : LocationRepository {
    var error: Exception? = null

    override suspend fun currentPlace(): Place? {
        error?.let { throw it }
        return place
    }
}

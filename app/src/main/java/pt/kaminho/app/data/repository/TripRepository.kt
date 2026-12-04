package pt.kaminho.app.data.repository

import pt.kaminho.app.data.model.Driver
import pt.kaminho.app.data.model.Trip
import pt.kaminho.app.data.model.User
import pt.kaminho.app.data.model.Vehicle
import pt.kaminho.app.domain.TripActor

interface TripRepository {

    suspend fun createTrip(trip: Trip): String

    fun observeRequestedTrips(
        onTripsChanged: (List<Trip>) -> Unit,
        onError: (Exception) -> Unit
    ): Subscription

    fun observeTrip(
        tripId: String,
        onTripChanged: (Trip) -> Unit,
        onError: (Exception) -> Unit
    ): Subscription

    suspend fun acceptTrip(tripId: String, driverId: String): Boolean

    suspend fun cancelTrip(tripId: String, actorId: String, actor: TripActor): Boolean

    suspend fun driverArrived(tripId: String, driverId: String): Boolean

    suspend fun startTrip(tripId: String, driverId: String): Boolean

    suspend fun completeTrip(tripId: String, driverId: String): Boolean

    suspend fun getActiveTripForDriver(driverId: String): Trip?

    suspend fun getActiveTripForPassenger(passengerId: String): Trip?

    suspend fun getUser(userId: String): User?

    suspend fun getDriver(driverId: String): Driver?

    suspend fun getVehicleForDriver(driverId: String): Vehicle?
}

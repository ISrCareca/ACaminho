package pt.kaminho.app.data.repository

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import pt.kaminho.app.data.model.Driver
import pt.kaminho.app.data.model.DriverStatus
import pt.kaminho.app.data.model.Place
import pt.kaminho.app.data.model.Trip
import pt.kaminho.app.data.model.TripStatus
import pt.kaminho.app.data.model.User
import pt.kaminho.app.data.model.Vehicle
import pt.kaminho.app.domain.TripActor
import pt.kaminho.app.domain.TripRules

class FirestoreTripRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val vehicles: VehicleRepository = FirestoreVehicleRepository(db),
    private val clock: () -> Long = System::currentTimeMillis
) : TripRepository {

    private val trips get() = db.collection("trips")
    private val drivers get() = db.collection("drivers")

    override suspend fun createTrip(trip: Trip): String {
        val document = trips.document()
        document.set(trip.copy(id = document.id, createdAt = clock())).await()
        return document.id
    }

    override fun observeRequestedTrips(
        onTripsChanged: (List<Trip>) -> Unit,
        onError: (Exception) -> Unit
    ): Subscription {
        val registration = trips
            .whereEqualTo("status", TripStatus.REQUESTED.name)
            .addSnapshotListener { snapshot, error ->
                when {
                    error != null -> onError(error)
                    snapshot != null -> try {
                        onTripsChanged(
                            snapshot.documents.map(::documentToTrip).sortedBy { it.createdAt ?: 0L }
                        )
                    } catch (e: Exception) {
                        onError(e)
                    }
                }
            }
        return Subscription(registration::remove)
    }

    override fun observeTrip(
        tripId: String,
        onTripChanged: (Trip) -> Unit,
        onError: (Exception) -> Unit
    ): Subscription {
        val registration = trips.document(tripId).addSnapshotListener { snapshot, error ->
            when {
                error != null -> onError(error)
                snapshot != null && snapshot.exists() -> try {
                    onTripChanged(documentToTrip(snapshot))
                } catch (e: Exception) {
                    onError(e)
                }
            }
        }
        return Subscription(registration::remove)
    }

    override suspend fun acceptTrip(tripId: String, driverId: String): Boolean {
        val tripRef = trips.document(tripId)
        val driverRef = drivers.document(driverId)

        return db.runTransaction { transaction ->
            // Numa transação Firestore todas as leituras têm de vir antes das escritas.
            val tripSnapshot = transaction.get(tripRef)
            val driverSnapshot = transaction.get(driverRef)

            if (!tripSnapshot.exists() || !driverSnapshot.exists()) return@runTransaction false

            // Ler a viagem impede dois motoristas de aceitarem o mesmo pedido;
            // ler o motorista impede o mesmo motorista de aceitar dois pedidos.
            val canAccept = TripRules.canAccept(
                tripStatus = TripRules.parseStatus(tripSnapshot.getString("status")),
                driverStatus = TripRules.parseDriverStatus(driverSnapshot.getString("status"))
            )
            if (!canAccept) return@runTransaction false

            transaction.update(
                tripRef,
                mapOf("driverId" to driverId, "status" to TripStatus.ACCEPTED.name)
            )
            transaction.update(driverRef, "status", DriverStatus.ON_TRIP.name)
            true
        }.await()
    }

    override suspend fun cancelTrip(tripId: String, actorId: String, actor: TripActor): Boolean {
        val tripRef = trips.document(tripId)

        return db.runTransaction { transaction ->
            val tripSnapshot = transaction.get(tripRef)
            if (!tripSnapshot.exists()) return@runTransaction false

            val passengerId = tripSnapshot.getString("passengerId").orEmpty()
            val driverId = tripSnapshot.getString("driverId").orEmpty()
            val status = TripRules.parseStatus(tripSnapshot.getString("status"))

            if (!TripRules.canCancel(status, actor)) return@runTransaction false
            val ownerId = if (actor == TripActor.DRIVER) driverId else passengerId
            if (ownerId != actorId) return@runTransaction false

            val driverRef = driverId.takeIf { it.isNotBlank() }?.let(drivers::document)
            val driverSnapshot = driverRef?.let(transaction::get)

            transaction.update(
                tripRef,
                mapOf(
                    "status" to TripStatus.CANCELLED.name,
                    "cancelledAt" to clock(),
                    "cancelledBy" to actor.name
                )
            )
            if (driverRef != null &&
                driverSnapshot?.getString("status") == DriverStatus.ON_TRIP.name
            ) {
                transaction.update(driverRef, "status", DriverStatus.ONLINE.name)
            }
            true
        }.await()
    }

    override suspend fun driverArrived(tripId: String, driverId: String): Boolean =
        advanceTrip(tripId, driverId, TripStatus.DRIVER_ARRIVED)

    override suspend fun startTrip(tripId: String, driverId: String): Boolean =
        advanceTrip(tripId, driverId, TripStatus.IN_PROGRESS)

    override suspend fun completeTrip(tripId: String, driverId: String): Boolean =
        advanceTrip(tripId, driverId, TripStatus.COMPLETED)

    private suspend fun advanceTrip(
        tripId: String,
        driverId: String,
        newStatus: TripStatus
    ): Boolean {
        val tripRef = trips.document(tripId)
        val driverRef = drivers.document(driverId)

        return db.runTransaction { transaction ->
            val tripSnapshot = transaction.get(tripRef)
            if (!tripSnapshot.exists()) return@runTransaction false
            if (tripSnapshot.getString("driverId") != driverId) return@runTransaction false

            val currentStatus = TripRules.parseStatus(tripSnapshot.getString("status"))
            if (!TripRules.canDriverAdvance(currentStatus, newStatus)) return@runTransaction false

            val updates = mutableMapOf<String, Any>("status" to newStatus.name)
            when (newStatus) {
                TripStatus.IN_PROGRESS -> updates["startedAt"] = clock()
                TripStatus.COMPLETED -> updates["completedAt"] = clock()
                else -> Unit
            }
            transaction.update(tripRef, updates)

            if (newStatus == TripStatus.COMPLETED) {
                transaction.update(driverRef, "status", DriverStatus.ONLINE.name)
            }
            true
        }.await()
    }

    override suspend fun getActiveTripForDriver(driverId: String): Trip? =
        trips.whereEqualTo("driverId", driverId).get().await()
            .documents
            .map(::documentToTrip)
            .filter { TripRules.isActive(it.status) }
            .maxByOrNull { it.createdAt ?: 0L }

    override suspend fun getActiveTripForPassenger(passengerId: String): Trip? =
        trips.whereEqualTo("passengerId", passengerId).get().await()
            .documents
            .map(::documentToTrip)
            .filter { TripRules.isActive(it.status) }
            .maxByOrNull { it.createdAt ?: 0L }

    override suspend fun getUser(userId: String): User? =
        db.collection("users").document(userId).get().await()
            .toObject(User::class.java)
            ?.copy(id = userId)

    override suspend fun getDriver(driverId: String): Driver? =
        drivers.document(driverId).get().await()
            .toObject(Driver::class.java)
            ?.copy(id = driverId)

    override suspend fun getVehicleForDriver(driverId: String): Vehicle? =
        vehicles.getVehicleForDriver(driverId)

    private fun documentToTrip(document: DocumentSnapshot): Trip = Trip(
        id = document.id,
        passengerId = document.getString("passengerId").orEmpty(),
        driverId = document.getString("driverId").orEmpty(),
        origin = placeFrom(document.get("origin")),
        destination = placeFrom(document.get("destination")),
        estimatedPrice = document.getDouble("estimatedPrice") ?: 0.0,
        distanceKm = document.getDouble("distanceKm") ?: 0.0,
        durationMin = document.getLong("durationMin")?.toInt() ?: 0,
        finalPrice = document.getDouble("finalPrice") ?: 0.0,
        // Um estado desconhecido não pode aparecer como pedido disponível.
        status = TripRules.parseStatus(document.getString("status")) ?: TripStatus.CANCELLED,
        createdAt = document.getLong("createdAt"),
        startedAt = document.getLong("startedAt"),
        completedAt = document.getLong("completedAt")
    )

    private fun placeFrom(raw: Any?): Place {
        val data = raw as? Map<*, *> ?: return Place()
        return Place(
            name = data["name"] as? String ?: "",
            lat = (data["lat"] as? Number)?.toDouble() ?: 0.0,
            lng = (data["lng"] as? Number)?.toDouble() ?: 0.0
        )
    }
}

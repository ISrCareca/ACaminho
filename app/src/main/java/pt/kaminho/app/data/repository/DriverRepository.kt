package pt.kaminho.app.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import pt.kaminho.app.data.model.DriverStatus
import pt.kaminho.app.domain.TripRules

interface DriverRepository {
    suspend fun getStatus(uid: String): DriverStatus
    suspend fun setStatus(uid: String, driverStatus: DriverStatus)
}

class FirestoreDriverRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : DriverRepository {

    override suspend fun getStatus(uid: String): DriverStatus {
        val snapshot = db.collection("drivers").document(uid).get().await()
        return TripRules.parseDriverStatus(snapshot.getString("status")) ?: DriverStatus.OFFLINE
    }

    override suspend fun setStatus(uid: String, driverStatus: DriverStatus) {
        db.collection("drivers").document(uid).update("status", driverStatus.name).await()
    }
}

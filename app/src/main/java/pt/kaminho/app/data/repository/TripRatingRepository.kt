package pt.kaminho.app.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import pt.kaminho.app.data.model.UserRole
import pt.kaminho.app.domain.RatingRules
import pt.kaminho.app.domain.RatingSummary

interface TripRatingRepository {
    suspend fun getExistingRating(tripId: String, raterId: String): Int?
    suspend fun getTargetIdForTrip(tripId: String, raterId: String, raterRole: UserRole): String
    suspend fun submitRating(tripId: String, raterId: String, raterRole: UserRole, score: Int): String
    suspend fun getSummary(targetId: String): RatingSummary
}

/**
 * Avaliações mútuas associadas a uma viagem concluída.
 * O ID determinístico (viagem + avaliador) impede avaliações duplicadas.
 */
class FirestoreTripRatingRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : TripRatingRepository {

    override suspend fun getExistingRating(tripId: String, raterId: String): Int? =
        db.collection("ratings")
            .document(RatingRules.ratingDocumentId(tripId, raterId))
            .get()
            .await()
            .getLong("score")
            ?.toInt()

    override suspend fun getTargetIdForTrip(
        tripId: String,
        raterId: String,
        raterRole: UserRole
    ): String {
        val trip = db.collection("trips").document(tripId).get().await()
        check(trip.exists()) { "A viagem já não existe." }
        return RatingRules.targetFor(
            tripStatus = trip.getString("status"),
            driverId = trip.getString("driverId").orEmpty(),
            passengerId = trip.getString("passengerId").orEmpty(),
            raterId = raterId,
            raterRole = raterRole
        )
    }

    override suspend fun submitRating(
        tripId: String,
        raterId: String,
        raterRole: UserRole,
        score: Int
    ): String {
        require(RatingRules.isValidScore(score)) { "A avaliação tem de estar entre 1 e 5 estrelas." }

        val tripRef = db.collection("trips").document(tripId)
        val ratingRef = db.collection("ratings")
            .document(RatingRules.ratingDocumentId(tripId, raterId))

        return db.runTransaction { transaction ->
            val tripSnapshot = transaction.get(tripRef)
            val ratingSnapshot = transaction.get(ratingRef)

            check(tripSnapshot.exists()) { "A viagem já não existe." }
            check(!ratingSnapshot.exists()) { "Já enviaste uma avaliação para esta viagem." }

            val targetId = RatingRules.targetFor(
                tripStatus = tripSnapshot.getString("status"),
                driverId = tripSnapshot.getString("driverId").orEmpty(),
                passengerId = tripSnapshot.getString("passengerId").orEmpty(),
                raterId = raterId,
                raterRole = raterRole
            )

            transaction.set(
                ratingRef,
                mapOf(
                    "tripId" to tripId,
                    "raterId" to raterId,
                    "raterRole" to raterRole.name,
                    "targetId" to targetId,
                    "targetRole" to if (raterRole == UserRole.DRIVER) {
                        UserRole.PASSENGER.name
                    } else {
                        UserRole.DRIVER.name
                    },
                    "score" to score,
                    "createdAt" to System.currentTimeMillis()
                )
            )
            targetId
        }.await()
    }

    override suspend fun getSummary(targetId: String): RatingSummary {
        if (targetId.isBlank()) return RatingSummary()
        val scores = db.collection("ratings")
            .whereEqualTo("targetId", targetId)
            .get()
            .await()
            .documents
            .mapNotNull { it.getLong("score")?.toInt() }
        return RatingRules.summarize(scores)
    }
}

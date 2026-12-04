package pt.kaminho.app.domain

import pt.kaminho.app.data.model.UserRole

data class RatingSummary(
    val average: Double? = null,
    val count: Int = 0
)

object RatingRules {

    val SCORE_RANGE = 1..5

    fun isValidScore(score: Int): Boolean = score in SCORE_RANGE

    fun summarize(scores: List<Int>): RatingSummary {
        val valid = scores.filter(::isValidScore)
        if (valid.isEmpty()) return RatingSummary()
        return RatingSummary(average = valid.average(), count = valid.size)
    }

    // Devolve o id de quem vai ser avaliado
    fun targetFor(
        tripStatus: String?,
        driverId: String,
        passengerId: String,
        raterId: String,
        raterRole: UserRole
    ): String {
        check(tripStatus == "COMPLETED") { "Só é possível avaliar uma viagem concluída." }

        val targetId = when (raterRole) {
            UserRole.DRIVER -> {
                check(driverId == raterId) { "Só o motorista desta viagem pode avaliar o passageiro." }
                passengerId
            }
            UserRole.PASSENGER -> {
                check(passengerId == raterId) { "Só o passageiro desta viagem pode avaliar o motorista." }
                driverId
            }
            UserRole.ADMIN -> error("A administração não pode avaliar uma viagem.")
        }

        check(targetId.isNotBlank()) { "Não foi possível identificar quem será avaliado." }
        return targetId
    }

    fun ratingDocumentId(tripId: String, raterId: String): String = "${tripId}_${raterId}"
}

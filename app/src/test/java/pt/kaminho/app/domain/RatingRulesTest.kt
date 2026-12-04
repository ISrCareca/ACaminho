package pt.kaminho.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import pt.kaminho.app.data.model.UserRole

class RatingRulesTest {

    @Test
    fun US06_scores_must_be_between_1_and_5() {
        assertTrue(RatingRules.isValidScore(1))
        assertTrue(RatingRules.isValidScore(5))
        assertFalse(RatingRules.isValidScore(0))
        assertFalse(RatingRules.isValidScore(6))
    }

    @Test
    fun US06_average_ignores_invalid_scores() {
        val summary = RatingRules.summarize(listOf(5, 4, 3, 0, 9))
        assertEquals(4.0, summary.average!!, 0.0001)
        assertEquals(3, summary.count)
    }

    @Test
    fun US06_no_ratings_gives_empty_summary() {
        val summary = RatingRules.summarize(emptyList())
        assertNull(summary.average)
        assertEquals(0, summary.count)
    }

    @Test
    fun US06_passenger_rates_the_driver_and_driver_rates_the_passenger() {
        assertEquals(
            "drv",
            RatingRules.targetFor("COMPLETED", "drv", "pax", raterId = "pax", raterRole = UserRole.PASSENGER)
        )
        assertEquals(
            "pax",
            RatingRules.targetFor("COMPLETED", "drv", "pax", raterId = "drv", raterRole = UserRole.DRIVER)
        )
    }

    @Test
    fun US06_cannot_rate_trip_that_is_not_completed() {
        val error = assertThrows(IllegalStateException::class.java) {
            RatingRules.targetFor("IN_PROGRESS", "drv", "pax", "pax", UserRole.PASSENGER)
        }
        assertEquals("Só é possível avaliar uma viagem concluída.", error.message)
    }

    @Test
    fun US06_non_participant_cannot_rate() {
        assertThrows(IllegalStateException::class.java) {
            RatingRules.targetFor("COMPLETED", "drv", "pax", "intruso", UserRole.PASSENGER)
        }
    }

    @Test
    fun US06_rating_id_is_deterministic_to_prevent_duplicates() {
        assertEquals("trip1_user1", RatingRules.ratingDocumentId("trip1", "user1"))
    }
}

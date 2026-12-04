package pt.kaminho.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripRequestValidatorTest {

    @Test
    fun US02_valid_pickup_and_destination_are_accepted() {
        val result = TripRequestValidator.validate("Rua de Santa Catarina", "Avenida da Boavista")
        assertTrue(result.isValid)
    }

    @Test
    fun US02_missing_fields_are_identified_individually() {
        val result = TripRequestValidator.validate("   ", "")
        assertFalse(result.isValid)
        assertEquals("Indica o local de recolha.", result.pickupError)
        assertEquals("Indica o destino.", result.destinationError)
    }

    @Test
    fun US02_only_the_missing_field_is_flagged() {
        val result = TripRequestValidator.validate("Trindade", "")
        assertNull(result.pickupError)
        assertEquals("Indica o destino.", result.destinationError)
    }

    @Test
    fun US02_too_short_locations_are_rejected() {
        val result = TripRequestValidator.validate("ab", "Porto")
        assertEquals("O local de recolha é demasiado curto.", result.pickupError)
    }

    @Test
    fun US02_destination_equal_to_pickup_is_rejected_ignoring_case_and_spaces() {
        val result = TripRequestValidator.validate("Aliados", "  aliados ")
        assertEquals("O destino tem de ser diferente do local de recolha.", result.destinationError)
    }
}

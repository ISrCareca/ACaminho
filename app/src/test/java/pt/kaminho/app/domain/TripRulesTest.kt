package pt.kaminho.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pt.kaminho.app.data.model.DriverStatus
import pt.kaminho.app.data.model.TripStatus

class TripRulesTest {

    @Test
    fun US03_online_driver_can_accept_requested_trip() {
        assertTrue(TripRules.canAccept(TripStatus.REQUESTED, DriverStatus.ONLINE))
    }

    @Test
    fun US03_trip_already_accepted_cannot_be_accepted_again() {
        assertFalse(TripRules.canAccept(TripStatus.ACCEPTED, DriverStatus.ONLINE))
    }

    @Test
    fun US03_driver_on_trip_or_offline_cannot_accept() {
        assertFalse(TripRules.canAccept(TripStatus.REQUESTED, DriverStatus.ON_TRIP))
        assertFalse(TripRules.canAccept(TripStatus.REQUESTED, DriverStatus.OFFLINE))
        assertFalse(TripRules.canAccept(TripStatus.REQUESTED, null))
    }

    @Test
    fun US04_driver_advances_through_states_in_order() {
        assertEquals(TripStatus.DRIVER_ARRIVED, TripRules.nextDriverStatus(TripStatus.ACCEPTED))
        assertEquals(TripStatus.IN_PROGRESS, TripRules.nextDriverStatus(TripStatus.DRIVER_ARRIVED))
        assertEquals(TripStatus.COMPLETED, TripRules.nextDriverStatus(TripStatus.IN_PROGRESS))
        assertNull(TripRules.nextDriverStatus(TripStatus.COMPLETED))
    }

    @Test
    fun US04_driver_cannot_skip_states() {
        assertFalse(TripRules.canDriverAdvance(TripStatus.ACCEPTED, TripStatus.IN_PROGRESS))
        assertFalse(TripRules.canDriverAdvance(TripStatus.ACCEPTED, TripStatus.COMPLETED))
        assertFalse(TripRules.canDriverAdvance(TripStatus.REQUESTED, TripStatus.DRIVER_ARRIVED))
        assertFalse(TripRules.canDriverAdvance(TripStatus.CANCELLED, TripStatus.IN_PROGRESS))
    }

    @Test
    fun US04_passenger_can_only_cancel_before_a_driver_accepts() {
        assertTrue(TripRules.canCancel(TripStatus.REQUESTED, TripActor.PASSENGER))
        // Regressão: antes a app permitia, mas a Firestore rejeitava com permission-denied.
        assertFalse(TripRules.canCancel(TripStatus.ACCEPTED, TripActor.PASSENGER))
        assertFalse(TripRules.canCancel(TripStatus.IN_PROGRESS, TripActor.PASSENGER))
    }

    @Test
    fun US04_driver_can_cancel_only_before_trip_starts() {
        assertTrue(TripRules.canCancel(TripStatus.ACCEPTED, TripActor.DRIVER))
        assertTrue(TripRules.canCancel(TripStatus.DRIVER_ARRIVED, TripActor.DRIVER))
        assertFalse(TripRules.canCancel(TripStatus.IN_PROGRESS, TripActor.DRIVER))
        assertFalse(TripRules.canCancel(TripStatus.REQUESTED, TripActor.DRIVER))
    }

    @Test
    fun US04_completed_and_cancelled_trips_are_not_active() {
        assertTrue(TripRules.isActive(TripStatus.IN_PROGRESS))
        assertFalse(TripRules.isActive(TripStatus.COMPLETED))
        assertFalse(TripRules.isActive(TripStatus.CANCELLED))
    }

    @Test
    fun US04_unknown_stored_status_is_rejected() {
        assertEquals(TripStatus.ACCEPTED, TripRules.parseStatus("ACCEPTED"))
        assertNull(TripRules.parseStatus("accepted"))
        assertNull(TripRules.parseStatus(null))
    }
}

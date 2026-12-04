package pt.kaminho.app.domain

import pt.kaminho.app.data.model.DriverStatus
import pt.kaminho.app.data.model.TripStatus

enum class TripActor {
    PASSENGER,
    DRIVER
}

// Tem de bater certo com as regras de trips no firestore.rules.
object TripRules {

    val ACTIVE_STATUSES: Set<TripStatus> = setOf(
        TripStatus.REQUESTED,
        TripStatus.ACCEPTED,
        TripStatus.DRIVER_ARRIVED,
        TripStatus.IN_PROGRESS
    )

    private val driverTransitions: Map<TripStatus, TripStatus> = mapOf(
        TripStatus.ACCEPTED to TripStatus.DRIVER_ARRIVED,
        TripStatus.DRIVER_ARRIVED to TripStatus.IN_PROGRESS,
        TripStatus.IN_PROGRESS to TripStatus.COMPLETED
    )

    // O passageiro só pode cancelar antes de haver motorista (as regras não o deixam mexer no driver).
    private val cancellableBy: Map<TripActor, Set<TripStatus>> = mapOf(
        TripActor.PASSENGER to setOf(TripStatus.REQUESTED),
        TripActor.DRIVER to setOf(TripStatus.ACCEPTED, TripStatus.DRIVER_ARRIVED)
    )

    fun isActive(status: TripStatus): Boolean = status in ACTIVE_STATUSES

    fun canAccept(tripStatus: TripStatus?, driverStatus: DriverStatus?): Boolean =
        tripStatus == TripStatus.REQUESTED && driverStatus == DriverStatus.ONLINE

    fun nextDriverStatus(current: TripStatus): TripStatus? = driverTransitions[current]

    fun canDriverAdvance(from: TripStatus?, to: TripStatus): Boolean =
        from != null && driverTransitions[from] == to

    fun canCancel(status: TripStatus?, actor: TripActor): Boolean =
        status != null && status in cancellableBy.getValue(actor)

    fun parseStatus(raw: String?): TripStatus? =
        TripStatus.entries.firstOrNull { it.name == raw }

    fun parseDriverStatus(raw: String?): DriverStatus? =
        DriverStatus.entries.firstOrNull { it.name == raw }
}

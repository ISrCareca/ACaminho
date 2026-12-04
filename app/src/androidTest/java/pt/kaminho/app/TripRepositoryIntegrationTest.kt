package pt.kaminho.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pt.kaminho.app.data.model.Driver
import pt.kaminho.app.data.model.DriverStatus
import pt.kaminho.app.data.model.Place
import pt.kaminho.app.data.model.Trip
import pt.kaminho.app.data.model.TripStatus
import pt.kaminho.app.data.model.User
import pt.kaminho.app.data.model.UserRole
import pt.kaminho.app.data.repository.FirestoreTripRepository
import pt.kaminho.app.domain.TripActor

@RunWith(AndroidJUnit4::class)
class TripRepositoryIntegrationTest {

    private lateinit var passenger: EmulatorUser
    private lateinit var driverA: EmulatorUser
    private lateinit var driverB: EmulatorUser

    @Before
    fun setUp() = runBlocking {
        passenger = EmulatorFirebase.newUser("pax")
        driverA = EmulatorFirebase.newUser("drvA")
        driverB = EmulatorFirebase.newUser("drvB")

        passenger.db.collection("users").document(passenger.uid)
            .set(User(id = passenger.uid, name = "Ana", role = UserRole.PASSENGER)).await()
        for (driver in listOf(driverA, driverB)) {
            driver.db.collection("users").document(driver.uid)
                .set(User(id = driver.uid, name = "Motorista", role = UserRole.DRIVER)).await()
            driver.db.collection("drivers").document(driver.uid)
                .set(Driver(id = driver.uid, userId = driver.uid)).await()
            driver.db.collection("drivers").document(driver.uid)
                .update("status", DriverStatus.ONLINE.name).await()
        }
    }

    @After
    fun tearDown() = runBlocking { EmulatorFirebase.closeAll() }

    private suspend fun createRequest(): String =
        FirestoreTripRepository(passenger.db).createTrip(
            Trip(
                passengerId = passenger.uid,
                origin = Place("Trindade"),
                destination = Place("Boavista")
            )
        )

    @Test
    fun US03_dois_motoristas_aceitam_ao_mesmo_tempo_e_so_um_fica_com_a_viagem() = runBlocking {
        val tripId = createRequest()
        val repoA = FirestoreTripRepository(driverA.db)
        val repoB = FirestoreTripRepository(driverB.db)

        val results = listOf(
            async { runCatching { repoA.acceptTrip(tripId, driverA.uid) }.getOrDefault(false) },
            async { runCatching { repoB.acceptTrip(tripId, driverB.uid) }.getOrDefault(false) }
        ).awaitAll()

        assertEquals(1, results.count { it })
        val winner = if (results[0]) driverA else driverB
        val trip = passenger.db.collection("trips").document(tripId).get().await()
        assertEquals(TripStatus.ACCEPTED.name, trip.getString("status"))
        assertEquals(winner.uid, trip.getString("driverId"))
    }

    @Test
    fun US03_motorista_com_viagem_nao_aceita_segundo_pedido() = runBlocking {
        val first = createRequest()
        val second = createRequest()
        val repo = FirestoreTripRepository(driverA.db)

        assertTrue(repo.acceptTrip(first, driverA.uid))
        assertFalse(repo.acceptTrip(second, driverA.uid))
    }

    @Test
    fun US04_viagem_completa_e_motorista_volta_a_ficar_online() = runBlocking {
        val tripId = createRequest()
        val repo = FirestoreTripRepository(driverA.db)

        assertTrue(repo.acceptTrip(tripId, driverA.uid))
        assertTrue(repo.driverArrived(tripId, driverA.uid))
        assertTrue(repo.startTrip(tripId, driverA.uid))
        assertTrue(repo.completeTrip(tripId, driverA.uid))

        val trip = FirestoreTripRepository(passenger.db).getActiveTripForPassenger(passenger.uid)
        assertEquals(null, trip)
        val status = driverA.db.collection("drivers").document(driverA.uid).get().await().getString("status")
        assertEquals(DriverStatus.ONLINE.name, status)
    }

    @Test
    fun US04_passageiro_nao_cancela_depois_de_aceite_e_motorista_cancela() = runBlocking {
        val tripId = createRequest()
        val driverRepo = FirestoreTripRepository(driverA.db)
        val passengerRepo = FirestoreTripRepository(passenger.db)
        assertTrue(driverRepo.acceptTrip(tripId, driverA.uid))

        assertFalse(passengerRepo.cancelTrip(tripId, passenger.uid, TripActor.PASSENGER))
        assertTrue(driverRepo.cancelTrip(tripId, driverA.uid, TripActor.DRIVER))

        val status = driverA.db.collection("drivers").document(driverA.uid).get().await().getString("status")
        assertEquals(DriverStatus.ONLINE.name, status)
    }

    @Test
    fun US04_passageiro_recupera_viagem_ativa() = runBlocking {
        val tripId = createRequest()

        val active = FirestoreTripRepository(passenger.db).getActiveTripForPassenger(passenger.uid)

        assertEquals(tripId, active?.id)
        assertEquals(TripStatus.REQUESTED, active?.status)
    }
}

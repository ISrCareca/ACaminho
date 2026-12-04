package pt.kaminho.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// Testes das firestore.rules contra o emulador. Cada utilizador tem a sua FirebaseApp,
// por isso o estado inicial é criado com operações que as próprias regras permitem.
@RunWith(AndroidJUnit4::class)
class RegrasFirestoreTest {

    private lateinit var pax1: EmulatorUser
    private lateinit var pax2: EmulatorUser
    private lateinit var drv1: EmulatorUser
    private lateinit var drv2: EmulatorUser
    private lateinit var drv3: EmulatorUser

    private fun place(name: String) = mapOf("name" to name, "lat" to 41.15, "lng" to -8.61)

    private fun request(passengerId: String, driverId: String = "", status: String = "REQUESTED") = mapOf(
        "passengerId" to passengerId,
        "driverId" to driverId,
        "status" to status,
        "origin" to place("Trindade"),
        "destination" to place("Boavista"),
        "estimatedPrice" to 5.2
    )

    private suspend fun passenger(name: String): EmulatorUser {
        val user = EmulatorFirebase.newUser(name)
        user.db.collection("users").document(user.uid)
            .set(mapOf("id" to user.uid, "name" to name, "role" to "PASSENGER")).await()
        return user
    }

    private suspend fun driver(name: String, online: Boolean): EmulatorUser {
        val user = EmulatorFirebase.newUser(name)
        user.db.collection("users").document(user.uid)
            .set(mapOf("id" to user.uid, "name" to name, "role" to "DRIVER")).await()
        user.db.collection("drivers").document(user.uid)
            .set(mapOf("id" to user.uid, "userId" to user.uid, "status" to "OFFLINE", "vehicleId" to "", "rating" to 0.0))
            .await()
        if (online) user.db.collection("drivers").document(user.uid).update("status", "ONLINE").await()
        return user
    }

    @Before
    fun setUp() = runBlocking {
        pax1 = passenger("pax1")
        pax2 = passenger("pax2")
        drv1 = driver("drv1", online = true)
        drv2 = driver("drv2", online = true)
        drv3 = driver("drv3", online = false)
    }

    @After
    fun tearDown() = runBlocking { EmulatorFirebase.closeAll() }

    private suspend fun allowed(task: Task<*>) {
        task.await()
    }

    private suspend fun denied(task: Task<*>) {
        try {
            task.await()
            fail("A operação devia ter sido recusada pelas regras.")
        } catch (e: FirebaseFirestoreException) {
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, e.code)
        }
    }

    private suspend fun newRequest(owner: EmulatorUser = pax1): String {
        val ref = owner.db.collection("trips").document()
        ref.set(request(owner.uid)).await()
        return ref.id
    }

    private fun accept(driver: EmulatorUser, tripId: String): Task<Void> =
        driver.db.batch()
            .update(driver.db.collection("trips").document(tripId), mapOf("driverId" to driver.uid, "status" to "ACCEPTED"))
            .update(driver.db.collection("drivers").document(driver.uid), "status", "ON_TRIP")
            .commit()

    private fun trip(user: EmulatorUser, tripId: String) = user.db.collection("trips").document(tripId)

    private suspend fun completedTrip(): String {
        val tripId = newRequest()
        allowed(accept(drv1, tripId))
        allowed(trip(drv1, tripId).update("status", "DRIVER_ARRIVED"))
        allowed(trip(drv1, tripId).update(mapOf("status" to "IN_PROGRESS", "startedAt" to System.currentTimeMillis())))
        allowed(trip(drv1, tripId).update(mapOf("status" to "COMPLETED", "completedAt" to System.currentTimeMillis())))
        return tripId
    }

    private fun rating(tripId: String, rater: EmulatorUser, score: Int) = mapOf(
        "tripId" to tripId,
        "raterId" to rater.uid,
        "raterRole" to "PASSENGER",
        "targetId" to drv1.uid,
        "targetRole" to "DRIVER",
        "score" to score,
        "createdAt" to System.currentTimeMillis()
    )

    @Test
    fun US01_nao_e_possivel_criar_perfil_de_administrador() = runBlocking {
        val novo = EmulatorFirebase.newUser("novo")
        val ref = novo.db.collection("users").document(novo.uid)

        denied(ref.set(mapOf("id" to novo.uid, "name" to "X", "role" to "ADMIN")))
        allowed(ref.set(mapOf("id" to novo.uid, "name" to "X", "role" to "PASSENGER")))
    }

    @Test
    fun US01_passageiro_nao_le_perfil_de_outro_passageiro() = runBlocking {
        denied(pax2.db.collection("users").document(pax1.uid).get())
        allowed(pax1.db.collection("users").document(drv1.uid).get())
    }

    @Test
    fun US02_passageiro_cria_pedido_em_seu_nome() = runBlocking {
        allowed(pax1.db.collection("trips").document().set(request(pax1.uid)))
    }

    @Test
    fun US02_nao_cria_pedido_de_outro_passageiro_nem_ja_aceite() = runBlocking {
        denied(pax1.db.collection("trips").document().set(request(pax2.uid)))
        denied(pax1.db.collection("trips").document().set(request(pax1.uid, drv1.uid, "ACCEPTED")))
    }

    @Test
    fun US03_motorista_online_aceita_pedido() = runBlocking {
        allowed(accept(drv1, newRequest()))
    }

    @Test
    fun US03_segundo_motorista_nao_aceita_pedido_ja_aceite() = runBlocking {
        val tripId = newRequest()
        allowed(accept(drv1, tripId))
        denied(accept(drv2, tripId))
    }

    @Test
    fun US03_motorista_offline_nao_aceita_pedido() = runBlocking {
        denied(accept(drv3, newRequest()))
    }

    @Test
    fun US03_motorista_em_viagem_nao_aceita_segundo_pedido() = runBlocking {
        val first = newRequest()
        val second = newRequest(pax2)
        allowed(accept(drv1, first))
        denied(accept(drv1, second))
    }

    @Test
    fun US04_motorista_avanca_estados_por_ordem() = runBlocking {
        completedTrip()
        Unit
    }

    @Test
    fun US04_motorista_nao_salta_estados() = runBlocking {
        val tripId = newRequest()
        allowed(accept(drv1, tripId))
        denied(trip(drv1, tripId).update(mapOf("status" to "IN_PROGRESS", "startedAt" to System.currentTimeMillis())))
        denied(trip(drv1, tripId).update(mapOf("status" to "COMPLETED", "completedAt" to System.currentTimeMillis())))
    }

    @Test
    fun US04_outro_motorista_nao_altera_viagem() = runBlocking {
        val tripId = newRequest()
        allowed(accept(drv1, tripId))
        denied(trip(drv2, tripId).update("status", "DRIVER_ARRIVED"))
    }

    @Test
    fun US04_passageiro_cancela_pedido_sem_motorista() = runBlocking {
        val tripId = newRequest()
        allowed(
            trip(pax1, tripId).update(
                mapOf("status" to "CANCELLED", "cancelledBy" to "PASSENGER", "cancelledAt" to System.currentTimeMillis())
            )
        )
    }

    @Test
    fun US04_passageiro_nao_cancela_depois_de_aceite() = runBlocking {
        val tripId = newRequest()
        allowed(accept(drv1, tripId))
        denied(
            trip(pax1, tripId).update(
                mapOf("status" to "CANCELLED", "cancelledBy" to "PASSENGER", "cancelledAt" to System.currentTimeMillis())
            )
        )
    }

    @Test
    fun US04_motorista_cancela_antes_de_iniciar() = runBlocking {
        val tripId = newRequest()
        allowed(accept(drv1, tripId))
        allowed(
            trip(drv1, tripId).update(
                mapOf("status" to "CANCELLED", "cancelledBy" to "DRIVER", "cancelledAt" to System.currentTimeMillis())
            )
        )
    }

    @Test
    fun US04_so_participantes_leem_a_viagem() = runBlocking {
        val tripId = newRequest()
        allowed(accept(drv1, tripId))

        allowed(trip(pax1, tripId).get())
        allowed(trip(drv1, tripId).get())
        denied(trip(pax2, tripId).get())
        denied(trip(drv2, tripId).get())
    }

    @Test
    fun US05_motorista_so_edita_o_seu_veiculo() = runBlocking {
        val vehicle = mapOf(
            "id" to drv1.uid, "driverId" to drv1.uid, "brand" to "Toyota", "model" to "Corolla",
            "plate" to "AA-11-BB", "year" to 2020, "photoUrl" to ""
        )
        allowed(drv1.db.collection("vehicles").document(drv1.uid).set(vehicle))
        denied(drv2.db.collection("vehicles").document(drv1.uid).set(vehicle))
        denied(drv1.db.collection("vehicles").document(drv1.uid).set(vehicle + ("year" to "2020")))
    }

    @Test
    fun US06_avaliacao_so_em_viagem_concluida_e_por_participante() = runBlocking {
        val completed = completedTrip()
        val accepted = newRequest()
        allowed(accept(drv2, accepted))

        allowed(pax1.db.collection("ratings").document("${completed}_${pax1.uid}").set(rating(completed, pax1, 5)))
        denied(pax1.db.collection("ratings").document("${accepted}_${pax1.uid}").set(rating(accepted, pax1, 5)))
        denied(pax2.db.collection("ratings").document("${completed}_${pax2.uid}").set(rating(completed, pax2, 5)))
    }

    @Test
    fun US06_avaliacao_nao_pode_ser_alterada_nem_fora_de_1_a_5() = runBlocking {
        val tripId = completedTrip()
        val ref = pax1.db.collection("ratings").document("${tripId}_${pax1.uid}")

        denied(ref.set(rating(tripId, pax1, 6)))
        allowed(ref.set(rating(tripId, pax1, 4)))
        denied(ref.update("score", 1))
    }
}

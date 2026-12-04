package pt.kaminho.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import pt.kaminho.app.data.model.Place
import pt.kaminho.app.domain.FareCalculator

// Cria as contas de demonstração no emulador. Só corre quando é pedido explicitamente:
// gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=pt.kaminho.app.SeedDadosDemo
//   -Pandroid.testInstrumentationRunnerArguments.seed=true
@RunWith(AndroidJUnit4::class)
class SeedDadosDemo {

    @Test
    fun criarDadosDeDemonstracao() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("seed") == "true")

        val passageiro = EmulatorFirebase.account("passageiro@acaminho.pt", "demo1234")
        passageiro.db.collection("users").document(passageiro.uid).set(
            mapOf("id" to passageiro.uid, "name" to "Ana Passageira", "email" to "passageiro@acaminho.pt",
                "phone" to "912000001", "role" to "PASSENGER")
        ).await()

        val motorista = EmulatorFirebase.account("motorista@acaminho.pt", "demo1234")
        val drivers = motorista.db.collection("drivers").document(motorista.uid)
        motorista.db.collection("users").document(motorista.uid).set(
            mapOf("id" to motorista.uid, "name" to "Rui Motorista", "email" to "motorista@acaminho.pt",
                "phone" to "912000002", "role" to "DRIVER")
        ).await()
        if (!drivers.get().await().exists()) {
            drivers.set(mapOf("id" to motorista.uid, "userId" to motorista.uid, "status" to "OFFLINE",
                "vehicleId" to "", "rating" to 0.0)).await()
        }
        motorista.db.collection("vehicles").document(motorista.uid).set(
            mapOf("id" to motorista.uid, "driverId" to motorista.uid, "brand" to "Toyota", "model" to "Corolla",
                "plate" to "AA-12-BC", "year" to 2020, "photoUrl" to "")
        ).await()
        drivers.set(mapOf("status" to "ONLINE", "vehicleId" to motorista.uid), SetOptions.merge()).await()

        // Um pedido já feito por outro passageiro, para o motorista ver logo a lista com distâncias.
        val outro = EmulatorFirebase.account("passageiro2@acaminho.pt", "demo1234")
        outro.db.collection("users").document(outro.uid).set(
            mapOf("id" to outro.uid, "name" to "Bruno Passageiro", "email" to "passageiro2@acaminho.pt",
                "phone" to "912000003", "role" to "PASSENGER")
        ).await()
        val pendentes = outro.db.collection("trips")
            .whereEqualTo("passengerId", outro.uid)
            .whereEqualTo("status", "REQUESTED")
            .get().await()
        if (pendentes.isEmpty) {
            val origem = Place("Estação de São Bento, Porto", 41.1456, -8.6106)
            val destino = Place("Casa da Música, Porto", 41.1588, -8.6307)
            val estimativa = FareCalculator.estimate(origem, destino)
            outro.db.collection("trips").document().set(
                mapOf(
                    "passengerId" to outro.uid,
                    "driverId" to "",
                    "status" to "REQUESTED",
                    "origin" to origem,
                    "destination" to destino,
                    "estimatedPrice" to estimativa.price,
                    "finalPrice" to 0.0,
                    "distanceKm" to estimativa.route.distanceKm,
                    "durationMin" to estimativa.route.durationMin,
                    "createdAt" to System.currentTimeMillis()
                )
            ).await()
        }
        EmulatorFirebase.closeAll()
    }
}

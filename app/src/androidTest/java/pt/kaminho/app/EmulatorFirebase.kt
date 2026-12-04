package pt.kaminho.app

import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

// Cada utilizador do teste tem a sua FirebaseApp, para simular telemoveis diferentes.
// Precisa dos emuladores a correr: firebase emulators:start --only auth,firestore
class EmulatorUser(val app: FirebaseApp) {
    val auth: FirebaseAuth = FirebaseAuth.getInstance(app)
    val db: FirebaseFirestore = FirebaseFirestore.getInstance(app)
    val uid: String get() = auth.currentUser!!.uid
}

object EmulatorFirebase {
    private const val HOST = "10.0.2.2"
    private const val PROJECT_ID = "demo-acaminho"
    private val open = mutableListOf<EmulatorUser>()

    // O Android limita os callbacks de rede por processo, por isso cada teste fecha as suas apps.
    suspend fun closeAll() {
        open.forEach { user ->
            runCatching { user.db.terminate().await() }
            runCatching { user.app.delete() }
        }
        open.clear()
    }

    suspend fun newUser(name: String): EmulatorUser {
        val appName = "$name-${System.nanoTime()}"
        val user = connect(appName)
        user.auth.createUserWithEmailAndPassword("$appName@teste.pt", "segredo1").await()
        return user
    }

    // Usado nos dados de demonstração: entra na conta se já existir, senão cria-a.
    suspend fun account(email: String, password: String): EmulatorUser {
        val user = connect("${email.substringBefore('@')}-${System.nanoTime()}")
        try {
            user.auth.signInWithEmailAndPassword(email, password).await()
        } catch (e: Exception) {
            user.auth.createUserWithEmailAndPassword(email, password).await()
        }
        return user
    }

    private fun connect(appName: String): EmulatorUser {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val options = FirebaseOptions.Builder()
            .setProjectId(PROJECT_ID)
            .setApplicationId("1:000000000000:android:0000000000000000")
            .setApiKey("fake-api-key")
            .build()
        val app = FirebaseApp.initializeApp(context, options, appName)
        val user = EmulatorUser(app)
        user.auth.useEmulator(HOST, 9099)
        user.db.useEmulator(HOST, 8080)
        open += user
        return user
    }
}

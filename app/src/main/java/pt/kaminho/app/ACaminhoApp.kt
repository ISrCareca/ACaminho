package pt.kaminho.app

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class ACaminhoApp : Application() {

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.USAR_EMULADOR) ligarAoEmulador()
    }

    // Tem de correr antes de qualquer repositório usar o Firebase.
    // 10.0.2.2 é o endereço do computador visto a partir do emulador Android.
    private fun ligarAoEmulador() {
        val app = FirebaseApp.getApps(this).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
            ?: FirebaseApp.initializeApp(
                this,
                FirebaseOptions.Builder()
                    .setProjectId("demo-acaminho")
                    .setApplicationId("1:000000000000:android:0000000000000000")
                    .setApiKey("fake-api-key")
                    .build()
            )
        FirebaseAuth.getInstance(app).useEmulator(EMULADOR_HOST, 9099)
        FirebaseFirestore.getInstance(app).useEmulator(EMULADOR_HOST, 8080)
    }

    private companion object {
        const val EMULADOR_HOST = "10.0.2.2"
    }
}

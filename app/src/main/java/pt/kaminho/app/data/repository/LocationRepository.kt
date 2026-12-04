package pt.kaminho.app.data.repository

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import pt.kaminho.app.data.model.Place

interface LocationRepository {
    suspend fun currentPlace(): Place?
}

/** Localização atual do dispositivo. A permissão tem de ser pedida antes pela interface. */
class FusedLocationRepository(context: Context) : LocationRepository {

    private val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)

    /** Coordenadas atuais (sem nome), ou null se o dispositivo não conseguir localizar-se. */
    @SuppressLint("MissingPermission")
    override suspend fun currentPlace(): Place? {
        val cancellation = CancellationTokenSource()
        try {
            // Dentro de edifícios a posição atual pode demorar; nesse caso usa a última conhecida.
            val location = withTimeoutOrNull(10_000) {
                client
                    .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancellation.token)
                    .await()
            } ?: client.lastLocation.await()
                ?: return null
            return Place(lat = location.latitude, lng = location.longitude)
        } finally {
            cancellation.cancel()
        }
    }
}

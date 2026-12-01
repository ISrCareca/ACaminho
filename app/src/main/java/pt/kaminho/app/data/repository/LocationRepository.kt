package pt.kaminho.app.data.repository

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import pt.kaminho.app.data.model.Place

/** Localização atual do dispositivo. A permissão tem de ser pedida antes pela interface. */
class LocationRepository(context: Context) {

    private val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)

    /** Coordenadas atuais (sem nome), ou null se o dispositivo não conseguir localizar-se. */
    @SuppressLint("MissingPermission")
    suspend fun currentPlace(): Place? {
        val cancellation = CancellationTokenSource()
        try {
            val location = client
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancellation.token)
                .await()
                ?: return null
            return Place(lat = location.latitude, lng = location.longitude)
        } catch (e: CancellationException) {
            cancellation.cancel()
            throw e
        }
    }
}

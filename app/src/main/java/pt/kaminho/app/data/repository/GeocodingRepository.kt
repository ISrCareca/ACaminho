package pt.kaminho.app.data.repository

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import pt.kaminho.app.data.model.Place

/** Falha da pesquisa de moradas com uma mensagem já pronta para o utilizador. */
class GeocodingException(message: String) : IOException(message)

interface GeocodingRepository {
    suspend fun search(query: String): Place?
    suspend fun reverse(lat: Double, lng: Double): String?
}

/**
 * Converte moradas em coordenadas (e o inverso) com o [Geocoder] do Android.
 *
 * Não precisa de chave própria, mas depende do serviço de moradas do dispositivo
 * (Google Play Services). Sem esse serviço lança [GeocodingException]; falhas de
 * rede lançam [IOException]. As pesquisas são favorecidas para Portugal continental.
 */
class AndroidGeocodingRepository(context: Context) : GeocodingRepository {

    private val geocoder: Geocoder by lazy {
        Geocoder(context.applicationContext, Locale("pt", "PT"))
    }

    /** Devolve o primeiro resultado para [query], ou null se não encontrar nada. */
    override suspend fun search(query: String): Place? {
        val text = query.trim()
        if (text.isEmpty()) return null
        val address = firstByName(text) ?: return null
        return Place(
            name = address.displayName() ?: text,
            lat = address.latitude,
            lng = address.longitude,
        )
    }

    /** Nome legível para umas coordenadas, ou null se não for possível obtê-lo. */
    override suspend fun reverse(lat: Double, lng: Double): String? =
        firstByLocation(lat, lng)?.displayName()

    private suspend fun firstByName(text: String): Address? {
        requireGeocoder()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine<Address?> { cont ->
                geocoder.getFromLocationName(
                    text, 1, PT_SOUTH, PT_WEST, PT_NORTH, PT_EAST,
                    object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (cont.isActive) cont.resume(addresses.firstOrNull())
                        }

                        override fun onError(errorMessage: String?) {
                            if (cont.isActive) cont.resumeWithException(GeocodingException(ERROR_LOOKUP))
                        }
                    },
                )
            }
        } else {
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                geocoder.getFromLocationName(text, 1, PT_SOUTH, PT_WEST, PT_NORTH, PT_EAST)
                    ?.firstOrNull()
            }
        }
    }

    private suspend fun firstByLocation(lat: Double, lng: Double): Address? {
        requireGeocoder()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine<Address?> { cont ->
                geocoder.getFromLocation(
                    lat, lng, 1,
                    object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (cont.isActive) cont.resume(addresses.firstOrNull())
                        }

                        override fun onError(errorMessage: String?) {
                            if (cont.isActive) cont.resumeWithException(GeocodingException(ERROR_LOOKUP))
                        }
                    },
                )
            }
        } else {
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
            }
        }
    }

    private fun requireGeocoder() {
        if (!Geocoder.isPresent()) {
            throw GeocodingException("O serviço de moradas não está disponível neste dispositivo.")
        }
    }

    private fun Address.displayName(): String? {
        if (maxAddressLineIndex >= 0) {
            getAddressLine(0)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return listOfNotNull(thoroughfare, subThoroughfare, locality)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .takeIf { it.isNotBlank() }
    }

    private companion object {
        // Caixa que envolve Portugal continental (usada para favorecer resultados).
        const val PT_SOUTH = 36.9
        const val PT_WEST = -9.6
        const val PT_NORTH = 42.2
        const val PT_EAST = -6.1

        const val ERROR_LOOKUP = "Não foi possível procurar a morada. Tenta novamente daqui a pouco."
    }
}

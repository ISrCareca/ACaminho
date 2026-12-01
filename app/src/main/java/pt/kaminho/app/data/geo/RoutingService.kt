
package pt.kaminho.app.data.geo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import pt.kaminho.app.data.model.Place
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

class RoutingService(
    private val photonBaseUrl: String = "https://photon.komoot.io/api/",
    private val osrmBaseUrl: String = "https://router.project-osrm.org/route/v1/driving/"
) {

    /**
     * Pesquisa um local através do Photon.
     * Analisa vários resultados e tenta selecionar o mais adequado.
     */
    suspend fun geocode(query: String): Place = withContext(Dispatchers.IO) {

        require(query.isNotBlank()) {
            "Introduz um local para pesquisar."
        }

        val encodedQuery = URLEncoder.encode(
            query.trim(),
            Charsets.UTF_8.name()
        )

        val url = "${photonBaseUrl}?q=$encodedQuery&limit=10"

        val json = JSONObject(get("Photon", url))
        val features = json.optJSONArray("features")
            ?: throw IllegalStateException("Não foram encontrados resultados.")

        if (features.length() == 0) {
            throw IllegalStateException("Não foram encontrados resultados para: $query")
        }

        var bestPlace: Place? = null
        var bestScore = Int.MIN_VALUE

        for (i in 0 until features.length()) {

            val feature = features.optJSONObject(i) ?: continue
            val properties = feature.optJSONObject("properties") ?: continue
            val geometry = feature.optJSONObject("geometry") ?: continue
            val coordinates = geometry.optJSONArray("coordinates") ?: continue

            if (coordinates.length() < 2) continue

            val longitude = coordinates.optDouble(0, Double.NaN)
            val latitude = coordinates.optDouble(1, Double.NaN)

            if (!longitude.isFinite() || !latitude.isFinite()) continue

            val name = properties.optString("name", "").trim()
            val street = properties.optString("street", "").trim()
            val housenumber = properties.optString("housenumber", "").trim()
            val city = properties.optString("city", "").trim()
                .ifBlank { properties.optString("locality", "").trim() }

            val osmKey = properties.optString("osm_key", "").lowercase()
            val osmValue = properties.optString("osm_value", "").lowercase()

            val displayName = listOf(
                name,
                street,
                housenumber,
                city
            ).filter { it.isNotBlank() }
                .distinct()
                .joinToString(", ")
                .ifBlank { query }

            var score = 0

            val normalizedName = name.lowercase()
            val normalizedQuery = query.lowercase()

            if (normalizedName == normalizedQuery) score += 100
            if (normalizedName.contains(normalizedQuery)) score += 50

            val queryWords = normalizedQuery
                .split(Regex("\\s+"))
                .filter { it.length > 2 }

            for (word in queryWords) {
                if (normalizedName.contains(word)) score += 10
                if (street.lowercase().contains(word)) score += 3
                if (city.lowercase().contains(word)) score += 2
            }

            // Evitar resultados pouco relevantes, como bombeiros.
            if (normalizedName.contains("bombeiros")) score -= 100
            if (normalizedName.contains("fire station")) score -= 100

            // Dar preferência a instalações aeroportuárias.
            if (osmKey == "aeroway") {
                score += 30

                if (osmValue == "terminal") score += 100
                if (osmValue == "aerodrome") score += 40
            }

            // Penalizar resultados genéricos que não sejam o terminal.
            if (osmValue == "aerodrome") score -= 10

            val place = Place(
                name = displayName,
                lat = latitude,
                lng = longitude
            )

            if (score > bestScore) {
                bestScore = score
                bestPlace = place
            }
        }

        bestPlace ?: throw IllegalStateException(
            "Não foi possível identificar uma localização válida para: $query"
        )
    }

    /**
     * Calcula uma rota rodoviária através do OSRM.
     */
    suspend fun route(
        origin: Place,
        destination: Place
    ): DrivingRoute = withContext(Dispatchers.IO) {

        val url = buildString {
            append(osrmBaseUrl)
            append("${origin.lng},${origin.lat};")
            append("${destination.lng},${destination.lat}")
            append("?overview=full&geometries=geojson")
        }

        val json = JSONObject(get("OSRM", url))

        if (json.optString("code") != "Ok") {
            throw IllegalStateException(
                "Não foi possível calcular a rota: ${json.optString("message")}"
            )
        }

        val routes = json.optJSONArray("routes")
            ?: throw IllegalStateException("O serviço de rotas não devolveu resultados.")

        if (routes.length() == 0) {
            throw IllegalStateException("Não foi encontrada uma rota.")
        }

        val route = routes.getJSONObject(0)

        val distanceMeters = route.optDouble("distance", 0.0)
        val durationSeconds = route.optDouble("duration", 0.0)

        val geometry = route
            .optJSONObject("geometry")
            ?.optJSONArray("coordinates")
            ?: throw IllegalStateException("A rota não contém geometria.")

        val points = mutableListOf<Place>()

        for (i in 0 until geometry.length()) {
            val coordinate = geometry.optJSONArray(i) ?: continue
            if (coordinate.length() < 2) continue

            val longitude = coordinate.optDouble(0, Double.NaN)
            val latitude = coordinate.optDouble(1, Double.NaN)

            if (!longitude.isFinite() || !latitude.isFinite()) continue

            points.add(
                Place(
                    name = "Ponto ${i + 1}",
                    lat = latitude,
                    lng = longitude
                )
            )
        }

        DrivingRoute(
            distanceKm = distanceMeters / 1000.0,
            durationMin = (durationSeconds / 60.0).roundToInt(),
            geometry = points
        )
    }

    /**
     * Pesquisa específica para diagnóstico do aeroporto.
     * Devolve o JSON original do Photon para analisar os resultados.
     */
    suspend fun debugAirport(): String = withContext(Dispatchers.IO) {

        val query = URLEncoder.encode(
            "Aeroporto Francisco Sá Carneiro",
            Charsets.UTF_8.name()
        )

        val url = "${photonBaseUrl}?q=$query&limit=10"

        get("Photon", url)
    }

    /**
     * Executa pedidos HTTP e trata os erros de comunicação.
     */
    private fun get(
        service: String,
        address: String
    ): String {

        val connection = URL(address).openConnection() as HttpURLConnection

        connection.requestMethod = "GET"
        connection.connectTimeout = 12_000
        connection.readTimeout = 18_000

        connection.setRequestProperty(
            "User-Agent",
            "ACaminho-Android/0.2 (prototype)"
        )

        connection.setRequestProperty(
            "Accept",
            "application/json"
        )

        return try {

            val code = connection.responseCode

            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val body = stream
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()

            if (code !in 200..299) {
                throw IllegalStateException(
                    "Erro no serviço $service (HTTP $code). " +
                        "Resposta: ${body.take(1000)}"
                )
            }

            body

        } catch (e: IllegalStateException) {
            throw e

        } catch (e: Exception) {
            throw IllegalStateException(
                "Falha de comunicação com $service: ${e.message}",
                e
            )

        } finally {
            connection.disconnect()
        }
    }
}

/**
 * Representa uma rota rodoviária.
 */
data class DrivingRoute(
    val distanceKm: Double,
    val durationMin: Int,
    val geometry: List<Place>
)

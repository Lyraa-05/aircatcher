package ie.setu.aircatcher

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST

@Serializable
data class IdentifyRequest(
    val lat: Double,
    val lon: Double,
    val alt: Double,        // metres above WGS84 ellipsoid (Location.getAltitude)
    val azimuth: Double,    // true north
    val elevation: Double,
    val timestamp: Double,  // epoch seconds
    val phone_model: String,
)

@Serializable
data class Candidate(
    val hex: String,
    val callsign: String? = null,
    val airline: String? = null,
    val type: String? = null,
    val route: String? = null,
    val azimuth: Double,
    val elevation: Double,
    val range_km: Double,
    val angular_error: Double,
    val alt_source: String,
)

@Serializable
data class IdentifyResponse(
    val best: Candidate? = null,
    val alternatives: List<Candidate> = emptyList(),
    val aircraft_in_range: Int = 0,
)

interface AirCatcherApi {
    @POST("identify")
    suspend fun identify(@Body req: IdentifyRequest): IdentifyResponse

    companion object {
        val instance: AirCatcherApi by lazy {
            Retrofit.Builder()
                .baseUrl(BuildConfig.API_BASE_URL)
                .addConverterFactory(Json { ignoreUnknownKeys = true }.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(AirCatcherApi::class.java)
        }
    }
}

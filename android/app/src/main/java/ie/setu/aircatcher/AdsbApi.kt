package ie.setu.aircatcher

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path

/** One aircraft from adsb.lol (readsb JSON format). Only the fields we use. */
@Serializable
data class Aircraft(
    val hex: String,
    val flight: String? = null,     // callsign, padded with spaces
    val r: String? = null,          // registration
    val t: String? = null,          // ICAO type code, e.g. B738
    val lat: Double? = null,
    val lon: Double? = null,
    val alt_baro: JsonElement? = null, // feet, or the string "ground"
    val alt_geom: Int? = null,      // feet, GNSS height
    val gs: Double? = null,         // ground speed, knots
    val track: Double? = null,      // degrees clockwise from true north
    val seen_pos: Double? = null,   // seconds since the position was received
) {
    val callsign: String? get() = flight?.trim()?.ifEmpty { null }

    /** Barometric altitude in feet, null if on the ground or unknown. */
    val altBaroFt: Int? get() = (alt_baro as? JsonPrimitive)?.intOrNull

    val onGround: Boolean get() = (alt_baro as? JsonPrimitive)?.content == "ground"
}

@Serializable
data class AdsbResponse(
    val ac: List<Aircraft> = emptyList(),
    val now: Long? = null,          // server time, epoch ms
)

/** adsb.lol: free, no API key. lat/lon is the centre of the search circle, radius in nautical miles (max 250). */
interface AdsbApi {
    @GET("v2/point/{lat}/{lon}/{radius}")
    suspend fun aircraftAround(
        @Path("lat") lat: Double,
        @Path("lon") lon: Double,
        @Path("radius") radiusNm: Int,
    ): AdsbResponse

    companion object {
        val instance: AdsbApi by lazy {
            Retrofit.Builder()
                .baseUrl("https://api.adsb.lol/")
                .addConverterFactory(Json { ignoreUnknownKeys = true }.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(AdsbApi::class.java)
        }
    }
}

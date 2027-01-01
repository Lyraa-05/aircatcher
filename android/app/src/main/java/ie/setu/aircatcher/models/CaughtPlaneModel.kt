package ie.setu.aircatcher.models

import ie.setu.aircatcher.Aircraft
import kotlinx.serialization.Serializable

/**
 * One plane in the user's collection: a snapshot of the aircraft at the moment it was caught.
 * Stored as JSON by [CollectionStore].
 */
@Serializable
data class CaughtPlaneModel(
    val id: Long = 0L,
    val hex: String,                    // ICAO24 address, unique per airframe
    val callsign: String? = null,
    val registration: String? = null,
    val type: String? = null,           // ICAO type code, e.g. B738
    val airline: String? = null,        // filled from adsbdb later
    val route: String? = null,          // filled from adsbdb later
    val lat: Double,                    // aircraft position when caught
    val lon: Double,
    val altitudeFt: Int? = null,        // barometric altitude
    val groundSpeedKt: Double? = null,
    val track: Double? = null,
    val userLat: Double? = null,        // where the user was, if known
    val userLon: Double? = null,
    val caughtAt: Long,                 // epoch milliseconds
) {
    /** Name to show on cards: callsign if it has one, otherwise the hex code. */
    val displayName: String get() = callsign ?: hex.uppercase()

    fun validate() {
        require(hex.isNotBlank()) { "Aircraft hex must not be empty." }
        require(lat.isFinite() && lat in -90.0..90.0) { "Latitude must be between -90 and 90." }
        require(lon.isFinite() && lon in -180.0..180.0) { "Longitude must be between -180 and 180." }
        require(caughtAt > 0) { "Catch time must be set." }
    }

    companion object {
        /** Snapshot a live adsb.lol aircraft. Returns null if it has no position. */
        fun fromAircraft(ac: Aircraft, userLat: Double?, userLon: Double?, now: Long): CaughtPlaneModel? {
            val lat = ac.lat ?: return null
            val lon = ac.lon ?: return null
            return CaughtPlaneModel(
                hex = ac.hex.lowercase(),
                callsign = ac.callsign,
                registration = ac.r,
                type = ac.t,
                lat = lat,
                lon = lon,
                altitudeFt = ac.altBaroFt,
                groundSpeedKt = ac.gs,
                track = ac.track,
                userLat = userLat,
                userLon = userLon,
                caughtAt = now,
            )
        }
    }
}

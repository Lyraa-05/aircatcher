package ie.setu.aircatcher.models

import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Distance helpers for the live map.
 *
 * Uses the haversine formula on a sphere (mean Earth radius). Over the tens to hundreds of km we
 * deal with, the error versus the WGS84 ellipsoid is well under 0.5%, which is fine for deciding
 * whether a plane is in catch range and how far to search. (The pointing/matching maths in the
 * backend uses full WGS84 -> ECEF -> ENU instead.)
 */
object Geo {
    const val EARTH_RADIUS_KM = 6371.0088
    const val KM_PER_NM = 1.852

    /** adsb.lol rejects /v2/point requests above this radius (HTTP 403). */
    const val MAX_FETCH_RADIUS_NM = 250

    /** Great-circle distance in kilometres between two lat/lon points (degrees). */
    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_KM * asin(sqrt(min(1.0, a)))
    }

    fun kmToNm(km: Double): Double = km / KM_PER_NM

    /**
     * Search radius (whole nm) that covers the visible map: the distance from the map centre to a
     * corner of the visible area, rounded up and clamped to 1..[MAX_FETCH_RADIUS_NM].
     */
    fun fetchRadiusNm(centreLat: Double, centreLon: Double, cornerLat: Double, cornerLon: Double): Int {
        val nm = kmToNm(distanceKm(centreLat, centreLon, cornerLat, cornerLon))
        return ceil(nm).toInt().coerceIn(1, MAX_FETCH_RADIUS_NM)
    }
}

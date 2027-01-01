package ie.setu.aircatcher.models

import org.junit.Assert.assertEquals
import org.junit.Test

class GeoTest {

    // Dublin Airport and London Heathrow runway-area coordinates
    private val dub = 53.4213 to -6.2701
    private val lhr = 51.4700 to -0.4543

    @Test
    fun samePointIsZero() {
        assertEquals(0.0, Geo.distanceKm(dub.first, dub.second, dub.first, dub.second), 1e-9)
    }

    @Test
    fun dublinToHeathrowIsAbout449Km() {
        assertEquals(449.0, Geo.distanceKm(dub.first, dub.second, lhr.first, lhr.second), 3.0)
    }

    @Test
    fun distanceIsSymmetric() {
        val there = Geo.distanceKm(dub.first, dub.second, lhr.first, lhr.second)
        val back = Geo.distanceKm(lhr.first, lhr.second, dub.first, dub.second)
        assertEquals(there, back, 1e-9)
    }

    @Test
    fun oneDegreeOfLatitudeIsAbout111Km() {
        assertEquals(111.2, Geo.distanceKm(53.0, -6.0, 54.0, -6.0), 0.2)
    }

    @Test
    fun fetchRadiusRoundsUpToWholeNm() {
        // 1 degree of latitude = ~60.04 nm, so 61
        assertEquals(61, Geo.fetchRadiusNm(53.0, -6.0, 54.0, -6.0))
    }

    @Test
    fun fetchRadiusIsCappedAtAdsbLolLimit() {
        // Whole-continent view
        assertEquals(Geo.MAX_FETCH_RADIUS_NM, Geo.fetchRadiusNm(50.0, 0.0, 70.0, 40.0))
    }

    @Test
    fun fetchRadiusIsAtLeastOne() {
        assertEquals(1, Geo.fetchRadiusNm(53.0, -6.0, 53.0, -6.0))
    }
}

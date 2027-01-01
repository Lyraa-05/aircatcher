package ie.setu.aircatcher

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ie.setu.aircatcher.models.CaughtPlaneModel
import ie.setu.aircatcher.models.Geo
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.osmdroid.config.Configuration
import org.osmdroid.events.DelayedMapListener
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import retrofit2.HttpException
import java.util.Locale

/**
 * Live map screen (opened from the menu): an OSM map with live aircraft from adsb.lol drawn on top.
 *
 * Every aircraft in the visible area is shown. Only those within [CATCH_RANGE_KM] of the user can be
 * caught; the rest are drawn faded and their card explains why Catch is disabled. The search follows
 * the map (centre + visible radius), while catch range always follows the user's own location.
 */
class LiveMapActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "LiveMap"
        const val POLL_MS = 5_000L

        /** Roughly how far an airliner can be spotted by eye in good conditions. Tune from testing. */
        const val CATCH_RANGE_KM = 30.0

        /** Opacity of aircraft outside catch range. */
        const val OUT_OF_RANGE_ALPHA = 0.4f

        /** Wait this long after the user stops panning/zooming before loading the new area. */
        const val MAP_SETTLE_MS = 600L

        /** Never call adsb.lol more often than this, even when panning (collapses bursts on open). */
        const val MIN_REQUEST_GAP_MS = 3_000L

        /** Back-off after adsb.lol says "too many requests" (HTTP 429): 15 s, 30 s, 60 s, capped. */
        const val BACKOFF_START_MS = 15_000L
        const val BACKOFF_MAX_MS = 120_000L

        val DEFAULT_CENTRE = GeoPoint(53.4264, -6.2499) // Dublin Airport, until we get a fix
    }

    private lateinit var map: MapView
    private lateinit var statusText: TextView
    private lateinit var planeCard: View
    private lateinit var cardTitle: TextView
    private lateinit var cardType: TextView
    private lateinit var cardStats: TextView
    private lateinit var cardDistance: TextView
    private lateinit var catchButton: Button

    private var myLocation: MyLocationNewOverlay? = null
    private val planeMarkers = mutableMapOf<String, Marker>() // keyed by ICAO hex

    /** Translucent circle showing the catch range around the user (added once we have a fix). */
    private val catchRangeCircle = Polygon().apply {
        fillPaint.color = 0 // set in onCreate once resources are available
        infoWindow = null   // no popup when tapping inside the circle
    }
    private var catchRangeShown = false

    /** The plane whose details card is open, refreshed with each poll. */
    private var selected: Aircraft? = null

    /** Lets a pan/zoom trigger a refresh straight away instead of waiting for the next poll. */
    private val refreshNow = Channel<Unit>(Channel.CONFLATED)

    private var lastRequestAt = 0L
    /** Current back-off after a 429, or 0 when adsb.lol is happy. */
    private var backoffMs = 0L

    private val permissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            if (results.values.any { it }) enableMyLocation()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // OSM tile servers require an identifying user agent (set before the MapView is inflated)
        Configuration.getInstance().userAgentValue = packageName
        setContentView(R.layout.activity_live_map)

        // The map draws behind the system bars; only the overlay controls are kept clear of them
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mapOverlay)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        // Initialise views
        map = findViewById(R.id.liveMap)
        statusText = findViewById(R.id.statusText)
        planeCard = findViewById(R.id.planeCard)
        cardTitle = findViewById(R.id.cardTitle)
        cardType = findViewById(R.id.cardType)
        cardStats = findViewById(R.id.cardStats)
        cardDistance = findViewById(R.id.cardDistance)
        catchButton = findViewById(R.id.catchButton)

        // Configure OpenStreetMap
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        // Pinch to zoom; the built-in +/- buttons would sit under the plane details card
        map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        map.controller.setZoom(9.0)
        map.controller.setCenter(DEFAULT_CENTRE)
        map.overlays.add(CopyrightOverlay(this))

        catchRangeCircle.fillPaint.color = ContextCompat.getColor(this, R.color.catch_range_fill)
        catchRangeCircle.outlinePaint.color = ContextCompat.getColor(this, R.color.catch_range_stroke)
        catchRangeCircle.outlinePaint.strokeWidth = 3f

        // Load the new area once the user stops panning/zooming
        map.addMapListener(DelayedMapListener(object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean { refreshNow.trySend(Unit); return false }
            override fun onZoom(event: ZoomEvent?): Boolean { refreshNow.trySend(Unit); return false }
        }, MAP_SETTLE_MS))

        findViewById<Button>(R.id.myLocationButton).setOnClickListener { centreOnMe() }
        catchButton.setOnClickListener { catchSelected() }
        findViewById<Button>(R.id.closeCardButton).setOnClickListener { hideCard() }

        if (hasLocationPermission()) enableMyLocation()
        else permissionRequest.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION))

        // Poll adsb.lol while the screen is visible; a pan/zoom cuts the wait short
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    // Keep a minimum gap between requests, however often pans/zooms ask for one
                    val sinceLast = SystemClock.elapsedRealtime() - lastRequestAt
                    if (sinceLast < MIN_REQUEST_GAP_MS) delay(MIN_REQUEST_GAP_MS - sinceLast)
                    lastRequestAt = SystemClock.elapsedRealtime()

                    refreshAircraft()

                    if (backoffMs > 0) {
                        // Rate limited: wait it out, and ignore pan/zoom requests made meanwhile
                        delay(backoffMs)
                        while (refreshNow.tryReceive().isSuccess) { /* drain */ }
                    } else {
                        withTimeoutOrNull(POLL_MS) { refreshNow.receive() }
                    }
                }
            }
        }
    }

    override fun onResume() { super.onResume(); map.onResume(); myLocation?.enableMyLocation() }
    override fun onPause() { myLocation?.disableMyLocation(); map.onPause(); super.onPause() }
    override fun onDestroy() { map.onDetach(); super.onDestroy() }

    // ---------------------------------------------------------------- fetching

    private suspend fun refreshAircraft() {
        val centre = map.mapCenter
        val radiusNm = visibleRadiusNm()
        Log.d(TAG, "adsb.lol request: radius=${radiusNm}nm")
        try {
            val resp = AdsbApi.instance.aircraftAround(centre.latitude, centre.longitude, radiusNm)
            val airborne = resp.ac.filter { it.lat != null && it.lon != null && !it.onGround }
            backoffMs = 0
            updateCatchRangeCircle()
            showAircraft(airborne)
        } catch (e: HttpException) {
            if (e.code() == 429) {
                // Honour Retry-After (seconds) if adsb.lol sends it, otherwise double the back-off
                val retryAfterMs = e.response()?.headers()?.get("Retry-After")?.toLongOrNull()?.times(1000)
                backoffMs = retryAfterMs
                    ?: (if (backoffMs == 0L) BACKOFF_START_MS else backoffMs * 2).coerceAtMost(BACKOFF_MAX_MS)
                Log.w(TAG, "adsb.lol rate limited; backing off ${backoffMs / 1000}s")
                showStatus(getString(R.string.adsb_busy, backoffMs / 1000), isError = true)
            } else {
                Log.w(TAG, "adsb.lol HTTP ${e.code()}")
                showStatus(getString(R.string.adsb_error, "HTTP ${e.code()}"), isError = true)
            }
        } catch (e: Exception) {
            // Network down etc. Existing markers stay on the map; try again next poll.
            Log.w(TAG, "adsb.lol request failed", e)
            showStatus(getString(R.string.adsb_error, e.message), isError = true)
        }
    }

    /** Radius that covers the whole visible map, capped at adsb.lol's 250 nm limit. */
    private fun visibleRadiusNm(): Int {
        val box = map.boundingBox
        val centre = map.mapCenter
        // Before the first layout the box is empty; fall back to a sensible default
        if (map.width == 0 || box.latNorth == box.latSouth) return 50
        return Geo.fetchRadiusNm(centre.latitude, centre.longitude, box.latNorth, box.lonEast)
    }

    // ---------------------------------------------------------------- catch range

    /** Distance from the user to the aircraft in km, or null if we don't know where the user is. */
    private fun distanceFromMeKm(ac: Aircraft): Double? {
        val me = myLocation?.myLocation ?: return null
        val lat = ac.lat ?: return null
        val lon = ac.lon ?: return null
        return Geo.distanceKm(me.latitude, me.longitude, lat, lon)
    }

    private fun isInRange(ac: Aircraft): Boolean =
        distanceFromMeKm(ac)?.let { it <= CATCH_RANGE_KM } ?: false

    private fun updateCatchRangeCircle() {
        val me = myLocation?.myLocation ?: return
        catchRangeCircle.points = Polygon.pointsAsCircle(me, CATCH_RANGE_KM * 1000)
        if (!catchRangeShown) {
            // Index 0 = drawn underneath the planes and the location arrow
            map.overlays.add(0, catchRangeCircle)
            catchRangeShown = true
        }
    }

    // ---------------------------------------------------------------- markers

    /** Update existing markers in place, add new ones, drop stale ones. */
    private fun showAircraft(aircraft: List<Aircraft>) {
        val seen = mutableSetOf<String>()
        var inRangeCount = 0
        for (ac in aircraft) {
            seen += ac.hex
            val marker = planeMarkers.getOrPut(ac.hex) {
                Marker(map).apply {
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    isFlat = true // rotate with the map, not the screen
                    // true = consume the tap, so osmdroid's own info window doesn't open
                    setOnMarkerClickListener { _, _ -> select(ac.hex); true }
                    map.overlays.add(this)
                }
            }
            val inRange = isInRange(ac)
            if (inRange) inRangeCount++
            marker.icon = planeIcon(AppData.collection.isCaught(ac.hex))
            marker.alpha = if (inRange) 1f else OUT_OF_RANGE_ALPHA
            marker.relatedObject = ac
            marker.position = GeoPoint(ac.lat!!, ac.lon!!)
            // osmdroid rotates markers counter-clockwise; track is clockwise from north
            marker.rotation = -(ac.track ?: 0.0).toFloat()
            if (selected?.hex == ac.hex) showCard(ac) // keep the open card live
        }
        planeMarkers.keys.filter { it !in seen }.forEach { hex ->
            planeMarkers.remove(hex)?.let { map.overlays.remove(it) }
        }
        map.invalidate()

        val status = if (myLocation?.myLocation != null)
            getString(R.string.aircraft_count_in_range, aircraft.size, inRangeCount)
        else getString(R.string.aircraft_count, aircraft.size)
        showStatus(status, isError = false)
    }

    private fun planeIcon(caught: Boolean) =
        ContextCompat.getDrawable(this, if (caught) R.drawable.ic_plane_caught else R.drawable.ic_plane)

    private fun showStatus(text: String, isError: Boolean) {
        statusText.text = text
        statusText.setTextColor(ContextCompat.getColor(this, if (isError) R.color.status_error else R.color.white))
    }

    // ---------------------------------------------------------------- plane card

    private fun select(hex: String) {
        (planeMarkers[hex]?.relatedObject as? Aircraft)?.let { showCard(it) }
    }

    private fun showCard(ac: Aircraft) {
        selected = ac
        cardTitle.text = ac.callsign ?: ac.hex.uppercase()
        cardType.text = listOfNotNull(ac.t, ac.r).joinToString(" · ").ifEmpty { getString(R.string.unknown_type) }
        cardStats.text = listOfNotNull(
            ac.altBaroFt?.let { "$it ft" },
            ac.gs?.let { "${it.toInt()} kt" },
            ac.track?.let { "heading ${it.toInt()}°" },
        ).joinToString(" · ")

        val distanceKm = distanceFromMeKm(ac)
        cardDistance.text = distanceKm?.let { getString(R.string.distance_away, formatKm(it)) } ?: ""
        cardDistance.visibility = if (distanceKm != null) View.VISIBLE else View.GONE

        // Catch button: already caught > no location > out of range > catchable
        val caught = AppData.collection.isCaught(ac.hex)
        when {
            caught -> setCatchButton(false, getString(R.string.in_collection))
            distanceKm == null -> setCatchButton(false, getString(R.string.waiting_for_location))
            distanceKm > CATCH_RANGE_KM -> setCatchButton(false, getString(R.string.out_of_range, CATCH_RANGE_KM.toInt()))
            else -> setCatchButton(true, getString(R.string.catch_plane))
        }
        planeCard.visibility = View.VISIBLE
    }

    private fun setCatchButton(enabled: Boolean, label: String) {
        catchButton.isEnabled = enabled
        catchButton.text = label
    }

    /** "8.4" under 10 km, "42" above. */
    private fun formatKm(km: Double): String =
        if (km < 10) String.format(Locale.getDefault(), "%.1f", km) else km.toInt().toString()

    private fun hideCard() {
        selected = null
        planeCard.visibility = View.GONE
    }

    private fun catchSelected() {
        val ac = selected ?: return
        // Re-check: the plane (or the user) may have moved since the card was drawn
        if (!isInRange(ac)) { showCard(ac); return }
        val me = myLocation?.myLocation
        val plane = CaughtPlaneModel.fromAircraft(ac, me?.latitude, me?.longitude, System.currentTimeMillis())
            ?: return
        val saved = AppData.collection.create(plane)
        val message = if (saved != null) getString(R.string.caught_toast, saved.displayName)
        else getString(R.string.already_caught_toast, plane.displayName)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        planeMarkers[ac.hex]?.icon = planeIcon(true)
        showCard(ac) // button switches to "In your collection"
        map.invalidate()
    }

    // ---------------------------------------------------------------- location

    private fun enableMyLocation() {
        if (myLocation != null) return
        myLocation = MyLocationNewOverlay(GpsMyLocationProvider(this), map).also { overlay ->
            overlay.enableMyLocation()
            map.overlays.add(overlay)
            overlay.runOnFirstFix {
                runOnUiThread {
                    updateCatchRangeCircle()
                    centreOnMe()
                    refreshNow.trySend(Unit) // recompute in-range planes now that we know where the user is
                }
            }
        }
    }

    private fun centreOnMe() {
        myLocation?.myLocation?.let {
            map.controller.setZoom(10.0)
            map.controller.animateTo(it)
        }
    }

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
}

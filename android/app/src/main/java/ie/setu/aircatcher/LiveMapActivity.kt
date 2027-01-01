package ie.setu.aircatcher

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

/**
 * Live map screen (opened from the menu): an OSM map with live aircraft from adsb.lol drawn on top.
 * Every few seconds it fetches the aircraft around the map centre and moves the markers.
 * Tapping a plane opens a details card with a Catch button that saves it to the collection.
 */
class LiveMapActivity : AppCompatActivity() {

    companion object {
        const val POLL_MS = 5_000L
        const val RADIUS_NM = 50
        val DEFAULT_CENTRE = GeoPoint(53.4264, -6.2499) // Dublin Airport, until we get a fix
    }

    private lateinit var map: MapView
    private lateinit var statusText: TextView
    private lateinit var planeCard: View
    private lateinit var cardTitle: TextView
    private lateinit var cardType: TextView
    private lateinit var cardStats: TextView
    private lateinit var catchButton: Button

    private var myLocation: MyLocationNewOverlay? = null
    private val planeMarkers = mutableMapOf<String, Marker>() // keyed by ICAO hex

    /** The plane whose details card is open, refreshed with each poll. */
    private var selected: Aircraft? = null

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
        catchButton = findViewById(R.id.catchButton)

        // Configure OpenStreetMap
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        // Pinch to zoom; the built-in +/- buttons would sit under the plane details card
        map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        map.controller.setZoom(9.0)
        map.controller.setCenter(DEFAULT_CENTRE)
        map.overlays.add(CopyrightOverlay(this))

        findViewById<Button>(R.id.myLocationButton).setOnClickListener { centreOnMe() }
        catchButton.setOnClickListener { catchSelected() }
        findViewById<Button>(R.id.closeCardButton).setOnClickListener { hideCard() }

        if (hasLocationPermission()) enableMyLocation()
        else permissionRequest.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION))

        // Poll adsb.lol while the screen is visible
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    refreshAircraft()
                    delay(POLL_MS)
                }
            }
        }
    }

    override fun onResume() { super.onResume(); map.onResume(); myLocation?.enableMyLocation() }
    override fun onPause() { myLocation?.disableMyLocation(); map.onPause(); super.onPause() }
    override fun onDestroy() { map.onDetach(); super.onDestroy() }

    private suspend fun refreshAircraft() {
        val centre = map.mapCenter
        try {
            val resp = AdsbApi.instance.aircraftAround(centre.latitude, centre.longitude, RADIUS_NM)
            val airborne = resp.ac.filter { it.lat != null && it.lon != null && !it.onGround }
            showAircraft(airborne)
            showStatus(getString(R.string.aircraft_count, airborne.size, RADIUS_NM), isError = false)
        } catch (e: Exception) {
            showStatus(getString(R.string.adsb_error, e.message), isError = true)
        }
    }

    private fun showStatus(text: String, isError: Boolean) {
        statusText.text = text
        statusText.setTextColor(ContextCompat.getColor(this, if (isError) R.color.status_error else R.color.white))
    }

    /** Update existing markers in place, add new ones, drop stale ones. */
    private fun showAircraft(aircraft: List<Aircraft>) {
        val seen = mutableSetOf<String>()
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
            marker.icon = planeIcon(AppData.collection.isCaught(ac.hex))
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
    }

    private fun planeIcon(caught: Boolean) =
        ContextCompat.getDrawable(this, if (caught) R.drawable.ic_plane_caught else R.drawable.ic_plane)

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
        val caught = AppData.collection.isCaught(ac.hex)
        catchButton.isEnabled = !caught
        catchButton.setText(if (caught) R.string.in_collection else R.string.catch_plane)
        planeCard.visibility = View.VISIBLE
    }

    private fun hideCard() {
        selected = null
        planeCard.visibility = View.GONE
    }

    private fun catchSelected() {
        val ac = selected ?: return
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

    private fun enableMyLocation() {
        if (myLocation != null) return
        myLocation = MyLocationNewOverlay(GpsMyLocationProvider(this), map).also { overlay ->
            overlay.enableMyLocation()
            map.overlays.add(overlay)
            overlay.runOnFirstFix { runOnUiThread { centreOnMe() } }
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

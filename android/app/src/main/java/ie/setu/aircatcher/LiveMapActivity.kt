package ie.setu.aircatcher

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ie.setu.aircatcher.models.CaughtPlaneModel
import ie.setu.aircatcher.ui.AirCatcherTheme
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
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
class LiveMapActivity : ComponentActivity() {

    companion object {
        const val POLL_MS = 5_000L
        const val RADIUS_NM = 50
        val DEFAULT_CENTRE = GeoPoint(53.4264, -6.2499) // Dublin Airport, until we get a fix
    }

    private lateinit var map: MapView
    private var myLocation: MyLocationNewOverlay? = null
    private val planeMarkers = mutableMapOf<String, Marker>() // keyed by ICAO hex

    private var status by mutableStateOf("Loading aircraft...")
    private var isError by mutableStateOf(false)

    /** The plane whose details card is open, refreshed with each poll. */
    private var selected by mutableStateOf<Aircraft?>(null)
    private var selectedCaught by mutableStateOf(false)

    private val permissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            if (results.values.any { it }) enableMyLocation()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // OSM tile servers require an identifying user agent
        Configuration.getInstance().userAgentValue = packageName

        map = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            // Pinch to zoom; the built-in +/- buttons would sit under the plane details card
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(9.0)
            controller.setCenter(DEFAULT_CENTRE)
            overlays.add(CopyrightOverlay(this@LiveMapActivity))
        }

        if (hasLocationPermission()) enableMyLocation()
        else permissionRequest.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION))

        setContent { AirCatcherTheme { Screen() } }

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
            status = "${airborne.size} aircraft within $RADIUS_NM nm"
            isError = false
        } catch (e: Exception) {
            status = "adsb.lol error: ${e.message}"
            isError = true
        }
    }

    /** Update existing markers in place (keeps an open info window), add new ones, drop stale ones. */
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
            if (selected?.hex == ac.hex) selected = ac // keep the open card live
        }
        planeMarkers.keys.filter { it !in seen }.forEach { hex ->
            planeMarkers.remove(hex)?.let { map.overlays.remove(it) }
        }
        map.invalidate()
    }

    private fun planeIcon(caught: Boolean) =
        ContextCompat.getDrawable(this, if (caught) R.drawable.ic_plane_caught else R.drawable.ic_plane)

    private fun select(hex: String) {
        selected = planeMarkers[hex]?.relatedObject as? Aircraft
        selectedCaught = AppData.collection.isCaught(hex)
    }

    private fun catchSelected() {
        val ac = selected ?: return
        val me = myLocation?.myLocation
        val plane = CaughtPlaneModel.fromAircraft(ac, me?.latitude, me?.longitude, System.currentTimeMillis())
            ?: return
        val saved = AppData.collection.create(plane)
        val message = if (saved != null) "Caught ${saved.displayName}!" else "${plane.displayName} is already in your collection"
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        selectedCaught = true
        planeMarkers[ac.hex]?.icon = planeIcon(true)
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

    @Composable
    private fun Screen() {
        Box(Modifier.fillMaxSize()) {
            AndroidView(factory = { map }, modifier = Modifier.fillMaxSize())

            Text(
                status,
                color = if (isError) Color(0xFFFFCDD2) else Color.White,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 8.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .padding(16.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(onClick = ::centreOnMe) { Text("My location") }
                selected?.let { PlaneCard(it, selectedCaught, onCatch = ::catchSelected, onClose = { selected = null }) }
            }
        }
    }

    @Composable
    private fun PlaneCard(ac: Aircraft, caught: Boolean, onCatch: () -> Unit, onClose: () -> Unit) {
        Card(Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(6.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(ac.callsign ?: ac.hex.uppercase(), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text(listOfNotNull(ac.t, ac.r).joinToString(" · ").ifEmpty { "Unknown type" })
                Text(listOfNotNull(
                    ac.altBaroFt?.let { "$it ft" },
                    ac.gs?.let { "${it.toInt()} kt" },
                    ac.track?.let { "heading ${it.toInt()}°" },
                ).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onCatch, enabled = !caught, modifier = Modifier.weight(1f)) {
                        Text(if (caught) "In your collection" else "Catch!")
                    }
                    OutlinedButton(onClick = onClose) { Text("Close") }
                }
            }
        }
    }
}

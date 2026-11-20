package ie.setu.aircatcher

import android.Manifest
import android.annotation.SuppressLint
import android.location.Location
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MainActivity : ComponentActivity() {
    private lateinit var tracker: OrientationTracker
    private var pointing by mutableStateOf<Pointing?>(null)
    private var location by mutableStateOf<Location?>(null)
    private var status by mutableStateOf("Point the top-back of the phone at a plane")
    private var result by mutableStateOf<IdentifyResponse?>(null)

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) refreshLocation() else status = "Location permission is required"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tracker = OrientationTracker(this) { pointing = it }
        permission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        setContent { MaterialTheme { Screen() } }
    }

    override fun onResume() { super.onResume(); tracker.start() }
    override fun onPause() { super.onPause(); tracker.stop() }

    @SuppressLint("MissingPermission")
    private fun refreshLocation() {
        lifecycleScope.launch {
            try {
                val loc = LocationServices.getFusedLocationProviderClient(this@MainActivity)
                    .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
                if (loc != null) {
                    location = loc
                    tracker.setLocation(loc.latitude, loc.longitude, loc.altitude)
                } else status = "No location fix yet"
            } catch (e: Exception) {
                status = "Location error: ${e.message}"
            }
        }
    }

    private fun identify() {
        val loc = location ?: return refreshLocation().also { status = "Waiting for location..." }
        val p = pointing ?: return
        status = "Identifying..."
        lifecycleScope.launch {
            try {
                result = AirCatcherApi.instance.identify(
                    IdentifyRequest(
                        lat = loc.latitude, lon = loc.longitude, alt = loc.altitude,
                        azimuth = p.azimuthTrue, elevation = p.elevation,
                        timestamp = System.currentTimeMillis() / 1000.0,
                        phone_model = "${Build.MANUFACTURER} ${Build.MODEL}",
                    )
                )
                status = if (result?.best == null) "No aircraft in that direction" else "Match found"
            } catch (e: Exception) {
                status = "Request failed: ${e.message}"
            }
        }
    }

    @Composable
    private fun Screen() {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("AirCatcher", style = MaterialTheme.typography.headlineMedium)
            val p = pointing
            Text(if (p == null) "No orientation sensor data" else
                "Azimuth %.1f° (true)   Elevation %.1f°".format(p.azimuthTrue, p.elevation))
            if (p?.lowAccuracy == true) {
                Text("Compass accuracy low: move the phone in a figure-8 to calibrate", color = Color.Red)
            }
            Text(location?.let { "%.5f, %.5f  ±%.0f m".format(it.latitude, it.longitude, it.accuracy) }
                ?: "No location")
            Button(onClick = ::identify, modifier = Modifier.fillMaxWidth()) { Text("Catch!") }
            Text(status)
            result?.best?.let { CandidateCard(it, highlight = true) }
            result?.alternatives?.forEach { CandidateCard(it, highlight = false) }
        }
    }

    @Composable
    private fun CandidateCard(c: Candidate, highlight: Boolean) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(c.callsign ?: c.hex.uppercase(),
                    style = if (highlight) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall)
                Text("${c.airline ?: "Unknown airline"} · ${c.type ?: "?"} · ${c.route ?: "route unknown"}")
                Text("%.1f km away · off by %.1f°".format(c.range_km, c.angular_error))
            }
        }
    }
}

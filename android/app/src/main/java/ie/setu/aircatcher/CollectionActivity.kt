package ie.setu.aircatcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ie.setu.aircatcher.models.CaughtPlaneModel
import ie.setu.aircatcher.ui.AirCatcherTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The user's caught planes, newest first, loaded from AppData.collection. */
class CollectionActivity : ComponentActivity() {

    private var planes by mutableStateOf<List<CaughtPlaneModel>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Blue backgrounds/top bar, so use white status bar icons
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            AirCatcherTheme {
                CollectionScreen(planes, onBack = ::finish, onDelete = { plane ->
                    AppData.collection.delete(plane.id)
                    reload()
                })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        reload() // pick up planes caught on the map since this screen was created
    }

    private fun reload() {
        planes = AppData.collection.findAll()
    }
}

private val caughtAtFormat = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm").withZone(ZoneId.systemDefault())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollectionScreen(planes: List<CaughtPlaneModel>, onBack: () -> Unit, onDelete: (CaughtPlaneModel) -> Unit) {
    var toDelete by remember { mutableStateOf<CaughtPlaneModel?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (planes.isEmpty()) "My Collection" else "My Collection (${planes.size})") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back", color = MaterialTheme.colorScheme.onPrimary) } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (planes.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "No planes caught yet.\nOpen the Live Map to find some!",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(planes, key = { it.id }) { plane -> PlaneCard(plane, onDelete = { toDelete = plane }) }
            }
        }
    }

    toDelete?.let { plane ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Remove ${plane.displayName}?") },
            text = { Text("It will be removed from your collection.") },
            confirmButton = { TextButton(onClick = { onDelete(plane); toDelete = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PlaneCard(plane: CaughtPlaneModel, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(2.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(plane.displayName, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(listOfNotNull(plane.type, plane.registration, plane.airline).joinToString(" · ")
                        .ifEmpty { "Unknown type" })
                }
                TextButton(onClick = onDelete) { Text("Remove") }
            }
            plane.route?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Text(listOfNotNull(
                plane.altitudeFt?.let { "$it ft" },
                plane.groundSpeedKt?.let { "${it.toInt()} kt" },
            ).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            Text("Caught ${caughtAtFormat.format(Instant.ofEpochMilli(plane.caughtAt))}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

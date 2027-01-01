package ie.setu.aircatcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import ie.setu.aircatcher.ui.AirCatcherTheme
import ie.setu.aircatcher.ui.BrandBlue

/** Main menu (launcher activity). Same blue as the splash screen, so the hand-off is seamless. */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen() // must run before super.onCreate
        super.onCreate(savedInstanceState)
        // Blue backgrounds/top bar, so use white status bar icons
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            AirCatcherTheme {
                MenuScreen(
                    onCollection = { startActivity(Intent(this, CollectionActivity::class.java)) },
                    onLiveMap = { startActivity(Intent(this, LiveMapActivity::class.java)) },
                )
            }
        }
    }
}

@Composable
private fun MenuScreen(onCollection: () -> Unit, onLiveMap: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BrandBlue)
            .safeDrawingPadding()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(260.dp),
        )
        Text("AirCatcher", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
        Text("Spot it. Catch it. Collect it.", color = Color.White.copy(alpha = 0.8f))

        Spacer(Modifier.height(48.dp))

        MenuButton("My Collection", onCollection)
        Spacer(Modifier.height(16.dp))
        MenuButton("Live Map", onLiveMap)
    }
}

@Composable
private fun MenuButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = BrandBlue),
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

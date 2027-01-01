package ie.setu.aircatcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton

/** Main menu (launcher activity). */
class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Show the splash screen while the app starts (must be before super.onCreate)
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // Blue background, so use white status bar icons
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContentView(R.layout.activity_main)

        // Keep content clear of the status bar and the navigation buttons (Android 15+ draws edge-to-edge)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainMenu)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(v.paddingLeft, systemBars.top, v.paddingRight, systemBars.bottom)
            insets
        }

        findViewById<MaterialButton>(R.id.collectionButton).setOnClickListener {
            startActivity(Intent(this, CollectionActivity::class.java))
        }

        findViewById<MaterialButton>(R.id.liveMapButton).setOnClickListener {
            startActivity(Intent(this, LiveMapActivity::class.java))
        }
    }
}

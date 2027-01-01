package ie.setu.aircatcher

import android.app.Application

/**
 * Runs before any activity. AppData is initialised here rather than in MainActivity, because
 * after process death Android can restore the app straight into LiveMapActivity or
 * CollectionActivity without MainActivity ever running.
 */
class AirCatcherApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppData.initialize(this)
    }
}

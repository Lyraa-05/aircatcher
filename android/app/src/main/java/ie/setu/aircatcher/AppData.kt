package ie.setu.aircatcher

import android.content.Context
import ie.setu.aircatcher.models.CollectionStore
import java.io.File

/** App-wide data, shared by every activity (same pattern as the Mobile App Development assignment). */
object AppData {

    lateinit var collection: CollectionStore
        private set

    fun initialize(context: Context) {
        if (::collection.isInitialized) return
        collection = CollectionStore(File(context.filesDir, "collection.json"))
    }
}

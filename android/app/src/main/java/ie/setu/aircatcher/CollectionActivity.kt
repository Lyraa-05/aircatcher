package ie.setu.aircatcher

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import ie.setu.aircatcher.models.CaughtPlaneModel

/** The user's caught planes, newest first, loaded from AppData.collection. */
class CollectionActivity : AppCompatActivity() {

    private lateinit var toolbar: MaterialToolbar
    private lateinit var emptyText: TextView
    private lateinit var adapter: CaughtPlaneAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Blue toolbar, so use white status bar icons
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContentView(R.layout.activity_collection)

        toolbar = findViewById(R.id.collectionToolbar)
        emptyText = findViewById(R.id.emptyText)
        val list = findViewById<RecyclerView>(R.id.collectionList)

        // Toolbar runs behind the status bar; the list scrolls clear of the navigation bar
        ViewCompat.setOnApplyWindowInsetsListener(toolbar) { v, insets ->
            v.setPadding(0, insets.getInsets(WindowInsetsCompat.Type.systemBars()).top, 0, 0)
            insets
        }
        val listPadding = list.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(list) { v, insets ->
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight,
                listPadding + insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom)
            insets
        }

        toolbar.setNavigationOnClickListener { finish() }

        adapter = CaughtPlaneAdapter(onRemove = ::confirmRemove)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        // Pick up planes caught on the map since this screen was created
        reload()
    }

    private fun reload() {
        val planes = AppData.collection.findAll()
        adapter.setPlanes(planes)
        emptyText.visibility = if (planes.isEmpty()) View.VISIBLE else View.GONE
        toolbar.title = if (planes.isEmpty()) getString(R.string.my_collection)
        else getString(R.string.my_collection_count, planes.size)
    }

    private fun confirmRemove(plane: CaughtPlaneModel) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.remove_title, plane.displayName))
            .setMessage(R.string.remove_message)
            .setPositiveButton(R.string.remove) { _, _ ->
                AppData.collection.delete(plane.id)
                reload()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}

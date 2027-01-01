package ie.setu.aircatcher

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import ie.setu.aircatcher.models.CaughtPlaneModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** RecyclerView adapter for the My Collection list (one item_caught_plane card per plane). */
class CaughtPlaneAdapter(
    private val onRemove: (CaughtPlaneModel) -> Unit,
) : RecyclerView.Adapter<CaughtPlaneAdapter.PlaneHolder>() {

    private var planes: List<CaughtPlaneModel> = emptyList()

    private val caughtAtFormat =
        DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm").withZone(ZoneId.systemDefault())

    // The whole list is reloaded from the store each time, so a full refresh is simplest
    @SuppressLint("NotifyDataSetChanged")
    fun setPlanes(newPlanes: List<CaughtPlaneModel>) {
        planes = newPlanes
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PlaneHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_caught_plane, parent, false)
        return PlaneHolder(view)
    }

    override fun onBindViewHolder(holder: PlaneHolder, position: Int) {
        val plane = planes[position]
        val context = holder.itemView.context

        holder.name.text = plane.displayName
        holder.details.text = listOfNotNull(plane.type, plane.registration, plane.airline)
            .joinToString(" · ")
            .ifEmpty { context.getString(R.string.unknown_type) }

        holder.route.text = plane.route
        holder.route.visibility = if (plane.route != null) View.VISIBLE else View.GONE

        holder.stats.text = listOfNotNull(
            plane.altitudeFt?.let { "$it ft" },
            plane.groundSpeedKt?.let { "${it.toInt()} kt" },
        ).joinToString(" · ")

        holder.caughtAt.text = context.getString(
            R.string.caught_at, caughtAtFormat.format(Instant.ofEpochMilli(plane.caughtAt))
        )

        holder.remove.setOnClickListener { onRemove(plane) }
    }

    override fun getItemCount(): Int = planes.size

    class PlaneHolder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.planeName)
        val details: TextView = view.findViewById(R.id.planeDetails)
        val route: TextView = view.findViewById(R.id.planeRoute)
        val stats: TextView = view.findViewById(R.id.planeStats)
        val caughtAt: TextView = view.findViewById(R.id.planeCaughtAt)
        val remove: Button = view.findViewById(R.id.removeButton)
    }
}

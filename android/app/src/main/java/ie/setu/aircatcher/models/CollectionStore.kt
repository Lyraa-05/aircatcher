package ie.setu.aircatcher.models

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * The user's collection, kept in memory and saved to a JSON file after every change
 * (same approach as CarmeetStore in the Mobile App Development assignment).
 *
 * One card per aircraft: catching a plane that is already in the collection is rejected.
 */
class CollectionStore(private val file: File) {
    private val planes = ArrayList<CaughtPlaneModel>()
    private val lastId = AtomicLong(0L)

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true // older/newer app versions can still read the file
    }

    init {
        load()
    }

    private fun load() {
        if (!file.exists()) return
        val loaded = try {
            json.decodeFromString<List<CaughtPlaneModel>>(file.readText())
        } catch (e: SerializationException) {
            // Keep the unreadable file for inspection instead of overwriting it on the next save
            file.renameTo(File(file.path + ".corrupt"))
            emptyList()
        } catch (e: IllegalArgumentException) {
            file.renameTo(File(file.path + ".corrupt"))
            emptyList()
        }
        planes.clear()
        planes.addAll(loaded)
        lastId.set(planes.maxOfOrNull { it.id } ?: 0L)
    }

    private fun save() {
        file.parentFile?.mkdirs()
        // Write to a temp file then rename, so a crash mid-write can't leave a half-written collection
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.encodeToString(planes.toList()))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    /** Newest catch first. */
    fun findAll(): List<CaughtPlaneModel> = planes.sortedByDescending { it.caughtAt }

    fun findById(id: Long): CaughtPlaneModel? = planes.find { it.id == id }

    fun isCaught(hex: String): Boolean = planes.any { it.hex.equals(hex, ignoreCase = true) }

    /** Adds the plane and returns it with its new id, or null if that aircraft is already collected. */
    fun create(plane: CaughtPlaneModel): CaughtPlaneModel? {
        plane.validate()
        if (isCaught(plane.hex)) return null
        val saved = plane.copy(id = lastId.incrementAndGet())
        planes.add(saved)
        save()
        return saved
    }

    fun delete(id: Long): Boolean {
        val found = findById(id) ?: return false
        planes.remove(found)
        save()
        return true
    }
}

package ie.setu.aircatcher.models

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CollectionStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun file() = File(tmp.root, "collection.json")

    private fun plane(hex: String, caughtAt: Long = 1_000L) =
        CaughtPlaneModel(hex = hex, callsign = "RYR1", type = "B738", lat = 53.4, lon = -6.2, caughtAt = caughtAt)

    @Test
    fun createAssignsIncreasingIds() {
        val store = CollectionStore(file())
        assertEquals(1L, store.create(plane("aaa111"))!!.id)
        assertEquals(2L, store.create(plane("bbb222"))!!.id)
    }

    @Test
    fun sameAircraftIsOnlyCaughtOnce() {
        val store = CollectionStore(file())
        assertNotNull(store.create(plane("aaa111")))
        assertNull(store.create(plane("AAA111")))
        assertEquals(1, store.findAll().size)
        assertTrue(store.isCaught("aaa111"))
    }

    @Test
    fun collectionSurvivesReload() {
        CollectionStore(file()).apply {
            create(plane("aaa111"))
            create(plane("bbb222"))
        }
        val reloaded = CollectionStore(file())
        assertEquals(setOf("aaa111", "bbb222"), reloaded.findAll().map { it.hex }.toSet())
        // ids keep counting from the highest stored id
        assertEquals(3L, reloaded.create(plane("ccc333"))!!.id)
    }

    @Test
    fun deletedPlaneStaysDeletedAfterReload() {
        val store = CollectionStore(file())
        val a = store.create(plane("aaa111"))!!
        store.create(plane("bbb222"))
        assertTrue(store.delete(a.id))
        assertFalse(store.delete(a.id))
        assertEquals(listOf("bbb222"), CollectionStore(file()).findAll().map { it.hex })
    }

    @Test
    fun findAllIsNewestFirst() {
        val store = CollectionStore(file())
        store.create(plane("old", caughtAt = 1_000L))
        store.create(plane("new", caughtAt = 5_000L))
        assertEquals(listOf("new", "old"), store.findAll().map { it.hex })
    }

    @Test
    fun corruptFileIsSetAsideNotLost() {
        file().writeText("{ not json")
        val store = CollectionStore(file())
        assertTrue(store.findAll().isEmpty())
        assertTrue(File(file().path + ".corrupt").exists())
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidPlaneIsRejected() {
        CollectionStore(file()).create(plane("aaa111").copy(lat = 123.0))
    }
}

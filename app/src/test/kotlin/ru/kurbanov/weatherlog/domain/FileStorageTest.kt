package ru.kurbanov.weatherlog.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileStorageTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun storage(name: String = "observations.json") = FileStorage(File(tmp.root, name))

    private fun obs(uid: String, text: String = "text $uid") =
        WeatherObservation(text, Intensity.NORMAL, uid = uid)

    @Test
    fun `add appends and replaces by uid`() {
        val s = storage()
        s.add(obs("1"))
        s.add(obs("2"))
        s.add(obs("1", "changed"))
        assertEquals(listOf("changed", "text 2"), s.items.map { it.text })
    }

    @Test
    fun `items is a snapshot and cannot change the storage`() {
        val s = storage()
        s.add(obs("1"))
        val snapshot = s.items
        s.add(obs("2"))
        assertEquals(1, snapshot.size)
        assertEquals(2, s.items.size)
    }

    @Test
    fun `insert puts item at index and clamps out of range`() {
        val s = storage()
        s.add(obs("1"))
        s.add(obs("3"))
        s.insert(obs("2"), 1)
        s.insert(obs("9"), 100)
        assertEquals(listOf("1", "2", "3", "9"), s.items.map { it.uid })
    }

    @Test
    fun `clear empties the storage`() {
        val s = storage()
        s.add(obs("1"))
        s.clear()
        assertTrue(s.items.isEmpty())
    }

    @Test
    fun `remove by missing uid does nothing`() {
        val s = storage()
        s.add(obs("1"))
        assertFalse(s.remove("nope"))
        assertTrue(s.remove("1"))
        assertTrue(s.items.isEmpty())
    }

    @Test
    fun `load from missing file gives empty list`() {
        val s = storage()
        s.load()
        assertTrue(s.items.isEmpty())
    }

    @Test
    fun `save then load restores items`() {
        val a = storage()
        a.add(obs("1"))
        a.add(obs("2").copy(isVerified = true, intensity = Intensity.MILD))
        a.save()

        val b = storage()
        b.load()
        assertEquals(a.items, b.items)
    }

    @Test
    fun `load skips broken records and keeps the rest`() {
        val file = File(tmp.root, "mixed.json")
        file.writeText("""[{"text":"ok","uid":"1"}, {"uid":"no text"}, 42, {"text":"ok2","uid":"2"}]""")
        val s = FileStorage(file)
        s.load()
        assertEquals(listOf("1", "2"), s.items.map { it.uid })
    }

    @Test
    fun `load of garbage file does not crash`() {
        val file = File(tmp.root, "garbage.json")
        file.writeText("not json at all")
        val s = FileStorage(file)
        s.load()
        assertTrue(s.items.isEmpty())
    }
}

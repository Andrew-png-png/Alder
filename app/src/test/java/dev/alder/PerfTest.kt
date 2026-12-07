package dev.alder

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfTest {
    @Test
    fun keepsTheLastTwelveSamplesNewestLast() {
        val prefs = InMemoryPrefs()
        for (i in 1..15) Perf.note(prefs, "P$i", "first row", i * 100L)

        val entries = Perf.read(prefs)

        assertEquals(12, entries.size)
        assertEquals("P4", entries.first().page) // P1..P3 fell out of the ring
        assertEquals("P15", entries.last().page)
        assertEquals(1500L, entries.last().ms)
    }

    @Test
    fun summaryAndDetailsShowTheLatestFirst() {
        val prefs = InMemoryPrefs()
        Perf.note(prefs, "Home", "first row", 430)
        Perf.note(prefs, "Home", "Continue", 310)

        assertEquals("Home · Continue 310 ms", Perf.summary(Perf.read(prefs)))
        val details = Perf.details(Perf.read(prefs), "")
        assertTrue(details, details.startsWith("Home · Continue: 310 ms"))
        assertTrue(details, details.contains("Home · first row: 430 ms"))
    }

    @Test
    fun noSamplesFallBackToTheEmptyText() {
        assertEquals("", Perf.summary(Perf.read(InMemoryPrefs())))
        assertEquals("nothing yet", Perf.details(Perf.read(InMemoryPrefs()), "nothing yet"))
    }

    private class InMemoryPrefs : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = key in data
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val updates = linkedMapOf<String, Any?>()
            private var cleared = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) updates[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) updates[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) updates[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) updates[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) updates[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) updates[key] = value }
            override fun remove(key: String?) = apply { if (key != null) updates[key] = null }
            override fun clear() = apply { cleared = true; updates.clear() }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (cleared) data.clear()
                updates.forEach { (k, v) -> if (v == null) data.remove(k) else data[k] = v }
            }
        }
    }
}

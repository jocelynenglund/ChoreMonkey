package se.itsybit.choremonkey.home.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsStoreTest {
    /** The phone's preferences as a map. As on a phone, reading a value as another type throws. */
    private class FakePrefs : SharedPreferences {
        val values = mutableMapOf<String, Any?>()
        override fun getString(key: String, default: String?) = values[key]?.let { it as String } ?: default
        override fun getLong(key: String, default: Long) = values[key]?.let { it as Long } ?: default
        override fun getBoolean(key: String, default: Boolean) = values[key]?.let { it as Boolean } ?: default
        override fun getInt(key: String, default: Int) = values[key]?.let { it as Int } ?: default
        override fun getFloat(key: String, default: Float) = values[key]?.let { it as Float } ?: default
        override fun getStringSet(key: String, default: MutableSet<String>?) = default
        override fun getAll() = values
        override fun contains(key: String) = key in values
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(key: String, value: String?) = apply { values[key] = value }
            override fun putLong(key: String, value: Long) = apply { values[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { values[key] = value }
            override fun putInt(key: String, value: Int) = apply { values[key] = value }
            override fun putFloat(key: String, value: Float) = apply { values[key] = value }
            override fun putStringSet(key: String, value: MutableSet<String>?) = apply { values[key] = value }
            override fun remove(key: String) = apply { values.remove(key) }
            override fun clear() = apply { values.clear() }
            override fun commit() = true
            override fun apply() = Unit
        }
    }

    private val prefs = FakePrefs()

    @Test fun `the Family widget's redraw clock leaves the family's name alone`() {
        val store = PrefsStore(prefs)
        store.family = "the-treehouse"
        assertTrue(store.timeFor("family", 1000))
        assertEquals("the-treehouse", store.family)
    }

    @Test fun `a redraw before any family is known does not stand in for the name`() {
        val store = PrefsStore(prefs)
        store.timeFor("family", 1000)
        assertNull(store.family)
        store.family = "the-treehouse"
        assertEquals("the-treehouse", store.family)
    }

    @Test fun `a time that 1_2 left where the name goes reads as no name`() {
        prefs.values["family"] = 1_798_552_758_868L
        val store = PrefsStore(prefs)
        assertNull(store.family)
        store.family = "the-treehouse"
        assertEquals("the-treehouse", store.family)
    }

    @Test fun `updating from 1_2 keeps a name it saved as text, next to its old clock`() {
        prefs.values["family"] = "the-treehouse"
        prefs.values["periodic"] = 1_798_552_758_756L
        val store = PrefsStore(prefs)
        assertTrue(store.timeFor("family", 1000))
        assertTrue(store.timeFor("periodic", 1000))
        assertEquals("the-treehouse", store.family)
    }
}

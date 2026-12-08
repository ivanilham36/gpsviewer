package com.amy.gpsviewer

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

data class Trip(val name: String, val distM: Double, val durS: Double, val at: Long)

/** Penyimpanan lokal sederhana (SharedPreferences + JSON): pengaturan, tempat favorit, riwayat. */
object AppStore {
    private lateinit var sp: SharedPreferences

    val forwardNotif = MutableStateFlow(true)
    val whitelist = MutableStateFlow<Set<String>>(emptySet())
    val espDark = MutableStateFlow(true)
    val haptic = MutableStateFlow(true)
    val defaultProfile = MutableStateFlow(Profile.Driving)
    val favorites = MutableStateFlow<List<Place>>(emptyList())
    val history = MutableStateFlow<List<Trip>>(emptyList())
    val wifiSsid = MutableStateFlow("")
    val wifiPass = MutableStateFlow("")
    val mapIntervalMs = MutableStateFlow(1000)
    val jpegQuality = MutableStateFlow(75)

    fun init(context: Context) {
        if (::sp.isInitialized) return
        sp = context.applicationContext.getSharedPreferences("gpsviewer", Context.MODE_PRIVATE)
        forwardNotif.value = sp.getBoolean("fwd", true)
        whitelist.value = (sp.getStringSet("wl", emptySet()) ?: emptySet()).toSet()
        espDark.value = sp.getBoolean("espDark", true)
        haptic.value = sp.getBoolean("haptic", true)
        defaultProfile.value = Profile.values().firstOrNull { it.name == sp.getString("profile", "") } ?: Profile.Driving
        wifiSsid.value = sp.getString("wssid", "") ?: ""
        wifiPass.value = sp.getString("wpass", "") ?: ""
        mapIntervalMs.value = sp.getInt("mapMs", 1000)
        jpegQuality.value = sp.getInt("jq", 75)
        favorites.value = try {
            val a = JSONArray(sp.getString("favs", "[]"))
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                Place(o.getString("n"), o.getDouble("la"), o.getDouble("lo"))
            }
        } catch (_: Exception) {
            emptyList()
        }
        history.value = try {
            val a = JSONArray(sp.getString("hist", "[]"))
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                Trip(o.getString("n"), o.getDouble("d"), o.getDouble("s"), o.getLong("t"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun setForward(v: Boolean) {
        forwardNotif.value = v
        sp.edit().putBoolean("fwd", v).apply()
    }

    fun toggleApp(pkg: String) {
        val s = whitelist.value.toMutableSet()
        if (!s.add(pkg)) s.remove(pkg)
        whitelist.value = s
        sp.edit().putStringSet("wl", HashSet(s)).apply()
    }

    fun setEspDark(v: Boolean) {
        espDark.value = v
        sp.edit().putBoolean("espDark", v).apply()
    }

    fun setHaptic(v: Boolean) {
        haptic.value = v
        sp.edit().putBoolean("haptic", v).apply()
    }

    fun setDefaultProfile(p: Profile) {
        defaultProfile.value = p
        sp.edit().putString("profile", p.name).apply()
    }

    fun setWifi(ssid: String, pass: String) {
        wifiSsid.value = ssid
        wifiPass.value = pass
        sp.edit().putString("wssid", ssid).putString("wpass", pass).apply()
    }

    fun setMapInterval(ms: Int) {
        mapIntervalMs.value = ms
        sp.edit().putInt("mapMs", ms).apply()
    }

    fun setJpegQuality(q: Int) {
        jpegQuality.value = q
        sp.edit().putInt("jq", q).apply()
    }

    fun toggleFavorite(p: Place) {
        val cur = favorites.value
        val same = cur.firstOrNull { abs(it.lat - p.lat) < 1e-5 && abs(it.lon - p.lon) < 1e-5 }
        favorites.value = if (same != null) cur - same else listOf(p) + cur
        saveFavs()
    }

    fun removeFavorite(p: Place) {
        favorites.value = favorites.value - p
        saveFavs()
    }

    private fun saveFavs() {
        val a = JSONArray()
        favorites.value.forEach { a.put(JSONObject().put("n", it.name).put("la", it.lat).put("lo", it.lon)) }
        sp.edit().putString("favs", a.toString()).apply()
    }

    fun addTrip(t: Trip) {
        history.value = (listOf(t) + history.value).take(100)
        saveHist()
    }

    fun clearHistory() {
        history.value = emptyList()
        saveHist()
    }

    private fun saveHist() {
        val a = JSONArray()
        history.value.forEach {
            a.put(JSONObject().put("n", it.name).put("d", it.distM).put("s", it.durS).put("t", it.at))
        }
        sp.edit().putString("hist", a.toString()).apply()
    }
}

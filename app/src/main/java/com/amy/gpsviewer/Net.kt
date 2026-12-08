package com.amy.gpsviewer

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLon(val lat: Double, val lon: Double)
data class Place(val name: String, val lat: Double, val lon: Double)
data class Step(val type: String, val modifier: String, val name: String, val lat: Double, val lon: Double)
data class RouteResult(
    val points: List<LatLon>,
    val steps: List<Step>,
    val distanceM: Double,
    val durationS: Double,
)

enum class Profile(val label: String, val service: String, val segments: List<String>) {
    Driving("Driving", "routed-car", listOf("driving")),
    Walking("Walking", "routed-foot", listOf("driving", "foot")),
    Cycling("Cycling", "routed-bike", listOf("driving", "bike")),
}

fun haversine(a: LatLon, b: LatLon): Double {
    val r = 6371000.0
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * atan2(sqrt(h), sqrt(1 - h))
}

object Net {
    private const val UA = "GPSViewer/0.1 (college project)"

    fun get(url: String, timeoutMs: Int = 10000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "id,en")
        try {
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    // ---------- pencarian tempat ----------
    fun search(q: String, near: LatLon?): List<Place> {
        val enc = URLEncoder.encode(q, "UTF-8")
        try {
            val bias = if (near != null) "&lat=${near.lat}&lon=${near.lon}" else ""
            val arr = JSONObject(get("https://photon.komoot.io/api/?q=$enc&limit=8$bias")).getJSONArray("features")
            val all = ArrayList<Pair<Place, Boolean>>()
            for (i in 0 until arr.length()) {
                val f = arr.getJSONObject(i)
                val pr = f.getJSONObject("properties")
                val c = f.getJSONObject("geometry").getJSONArray("coordinates")
                val name = listOf("name", "street", "district", "city", "state")
                    .mapNotNull { k -> pr.optString(k, "").takeIf { it.isNotBlank() && it != "null" } }
                    .distinct().joinToString(", ")
                all.add(Place(name.ifBlank { q }, c.getDouble(1), c.getDouble(0)) to (pr.optString("countrycode") == "ID"))
            }
            val id = all.filter { it.second }
            val out = (if (id.isNotEmpty()) id else all).map { it.first }.take(6)
            if (out.isNotEmpty()) return out
        } catch (_: Exception) {
        }
        val arr = JSONArray(get("https://nominatim.openstreetmap.org/search?format=jsonv2&q=$enc&limit=6&countrycodes=id"))
        val out = ArrayList<Place>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Place(o.optString("display_name", q), o.getString("lat").toDouble(), o.getString("lon").toDouble()))
        }
        return out
    }

    // ---------- link / koordinat ----------
    private val coordPatterns = listOf(
        Regex("""@(-?\d+\.\d+),(-?\d+\.\d+)"""),
        Regex("""!3d(-?\d+\.\d+)!4d(-?\d+\.\d+)"""),
        Regex("""[?&](?:q|query|ll|destination|daddr)=(-?\d+\.\d+)(?:,|%2C)\s*(-?\d+\.\d+)"""),
        Regex("""^\s*(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)\s*$"""),
    )

    fun parseCoords(text: String): LatLon? {
        for (re in coordPatterns) {
            val m = re.find(text) ?: continue
            val lat = m.groupValues[1].toDoubleOrNull() ?: continue
            val lon = m.groupValues[2].toDoubleOrNull() ?: continue
            if (lat in -90.0..90.0 && lon in -180.0..180.0) return LatLon(lat, lon)
        }
        return null
    }

    fun resolveLink(input: String): Place? {
        val text = input.trim()
        parseCoords(text)?.let { return Place("Titik di peta", it.lat, it.lon) }
        if (!text.startsWith("http", ignoreCase = true)) return null

        val c = URL(text).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = true
        c.connectTimeout = 10000
        c.readTimeout = 10000
        c.setRequestProperty("User-Agent", UA)
        var fin = text
        var body = ""
        try {
            c.connect()
            fin = c.url.toString()
            parseCoords(fin)?.let { return Place("Titik dari link", it.lat, it.lon) }
            body = try {
                c.inputStream.bufferedReader().use { r ->
                    val buf = CharArray(200_000)
                    val n = r.read(buf)
                    if (n > 0) String(buf, 0, n) else ""
                }
            } catch (_: Exception) {
                ""
            }
        } finally {
            c.disconnect()
        }
        parseCoords(body)?.let { return Place("Titik dari link", it.lat, it.lon) }
        val m = Regex("/place/([^/@?]+)").find(fin)
        if (m != null) {
            val name = URLDecoder.decode(m.groupValues[1].replace('+', ' '), "UTF-8")
            return search(name, null).firstOrNull()
        }
        return null
    }

    // ---------- rute ----------
    fun route(profile: Profile, from: LatLon, to: LatLon): RouteResult {
        var last: Exception? = null
        for (seg in profile.segments) {
            try {
                val url = "https://routing.openstreetmap.de/${profile.service}/route/v1/$seg/" +
                    "${from.lon},${from.lat};${to.lon},${to.lat}?overview=full&geometries=geojson&steps=true"
                val j = JSONObject(get(url, 20000))
                if (j.optString("code") != "Ok") throw IOException(j.optString("message", j.optString("code")))
                val r = j.getJSONArray("routes").getJSONObject(0)
                val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
                val pts = ArrayList<LatLon>(coords.length())
                for (i in 0 until coords.length()) {
                    val c = coords.getJSONArray(i)
                    pts.add(LatLon(c.getDouble(1), c.getDouble(0)))
                }
                val steps = ArrayList<Step>()
                val legs = r.getJSONArray("legs")
                for (li in 0 until legs.length()) {
                    val ss = legs.getJSONObject(li).getJSONArray("steps")
                    for (si in 0 until ss.length()) {
                        val s = ss.getJSONObject(si)
                        val mv = s.getJSONObject("maneuver")
                        val loc = mv.getJSONArray("location")
                        steps.add(
                            Step(
                                mv.optString("type", ""),
                                mv.optString("modifier", ""),
                                s.optString("name", ""),
                                loc.getDouble(1),
                                loc.getDouble(0),
                            )
                        )
                    }
                }
                if (pts.size < 2 || steps.isEmpty()) throw IOException("rute kosong")
                return RouteResult(pts, steps, r.getDouble("distance"), r.getDouble("duration"))
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("rute gagal")
    }
}

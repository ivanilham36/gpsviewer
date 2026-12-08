package com.amy.gpsviewer

import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.content.Intent
import androidx.core.content.ContextCompat
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt

data class NavState(
    val dir: String,            // KIRI | KANAN | LURUS | TIBA
    val instruction: String,
    val distToTurn: Int,        // meter
    val remainM: Double,
    val etaMin: Int,
    val arrived: Boolean,
    val offRoute: Boolean,
    val stepNo: Int = 0,
)

fun dirOf(s: Step): String = when {
    s.type == "arrive" -> "TIBA"
    s.modifier.contains("left") -> "KIRI"
    s.modifier.contains("right") -> "KANAN"
    else -> "LURUS"
}

fun instructionOf(s: Step): String {
    val side = when (s.modifier) {
        "left" -> "kiri"
        "right" -> "kanan"
        "slight left" -> "serong kiri"
        "slight right" -> "serong kanan"
        "sharp left" -> "tajam ke kiri"
        "sharp right" -> "tajam ke kanan"
        else -> ""
    }
    val road = if (s.name.isNotBlank()) " ke ${s.name}" else ""
    return when {
        s.type == "arrive" -> "Tiba di tujuan"
        s.type == "depart" -> "Mulai perjalanan"
        s.modifier == "uturn" -> "Putar balik$road"
        s.type == "roundabout" || s.type == "rotary" || s.type == "roundabout turn" -> "Masuk bundaran$road"
        side.isEmpty() -> "Lurus$road"
        else -> "Belok $side$road"
    }
}

/** Melacak posisi di sepanjang rute dan menghitung belokan berikutnya. */
class NavSession(private val route: RouteResult) {
    private val pts = route.points
    private val cum = DoubleArray(pts.size)
    private val stepIdx = IntArray(route.steps.size)
    private var cur = 0
    private var step = 0
    private var off = 0

    init {
        for (i in 1 until pts.size) cum[i] = cum[i - 1] + haversine(pts[i - 1], pts[i])
        var from = 0
        route.steps.forEachIndexed { i, s ->
            val p = LatLon(s.lat, s.lon)
            var best = from
            var bd = Double.MAX_VALUE
            for (k in from until pts.size) {
                val d = haversine(pts[k], p)
                if (d < bd) {
                    bd = d
                    best = k
                }
            }
            stepIdx[i] = best
            from = best
        }
        step = if (route.steps.size > 1) 1 else 0
    }

    /** Arah hadap (derajat dari utara) berdasarkan ruas rute di depan posisi sekarang. */
    fun bearing(): Float {
        var k = cur + 1
        while (k < pts.size - 1 && cum[k] - cum[cur] < 25) k++
        if (k >= pts.size || k == cur) return 0f
        val a = pts[cur]
        val b = pts[k]
        val la1 = Math.toRadians(a.lat)
        val la2 = Math.toRadians(b.lat)
        val dl = Math.toRadians(b.lon - a.lon)
        val y = sin(dl) * cos(la2)
        val x = cos(la1) * sin(la2) - sin(la1) * cos(la2) * cos(dl)
        return ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
    }

    fun update(p: LatLon): NavState {
        val end = minOf(pts.size - 1, cur + 150)
        var best = cur
        var bd = Double.MAX_VALUE
        for (k in cur..end) {
            val d = haversine(pts[k], p)
            if (d < bd) {
                bd = d
                best = k
            }
        }
        if (bd > 60) off++ else {
            off = 0
            cur = best
        }
        while (step < route.steps.size - 1 && cum[stepIdx[step]] - cum[cur] < 12) step++
        val s = route.steps[step]
        val toTurn = (cum[stepIdx[step]] - cum[cur]).coerceAtLeast(0.0)
        val remain = (cum[pts.size - 1] - cum[cur]).coerceAtLeast(0.0)
        val arrived = (step == route.steps.size - 1 && toTurn < 20) || remain < 15
        val avg = if (route.durationS > 0) route.distanceM / route.durationS else 8.0
        val eta = ceil(remain / avg / 60.0).toInt()
        return NavState(dirOf(s), instructionOf(s), toTurn.roundToInt(), remain, eta, arrived, off >= 3, step)
    }
}

/** Pusat state aplikasi: pencarian, rute, GPS, navigasi, dan kirim data ke ESP lewat BLE. */
class NavController(context: Context, private val ble: BleClient) {
    private val ctx = context.applicationContext
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    val query = MutableStateFlow("")
    val results = MutableStateFlow<List<Place>>(emptyList())
    val dest = MutableStateFlow<Place?>(null)
    val profile = MutableStateFlow(AppStore.defaultProfile.value)
    val route = MutableStateFlow<RouteResult?>(null)
    val myPos = MutableStateFlow<LatLon?>(null)
    val status = MutableStateFlow("")
    val busy = MutableStateFlow(false)
    val nav = MutableStateFlow<NavState?>(null)
    val speedKmh = MutableStateFlow(0)
    val mapStatus = MutableStateFlow("")

    private val renderer = MapRenderer(ctx)
    private var frameJob: Job? = null
    @Volatile private var lastGpsBearing = 0f

    @Volatile private var session: NavSession? = null
    private var tracking = false
    private var wantRoute = false
    private var lastSend = 0L
    private var lastInfo = 0L
    private var lastReroute = 0L
    private var lastVibStep = -1
    private var arrivedLogged = false
    private var startedAt = 0L

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) = onLoc(l)
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    // ---------- GPS ----------
    fun startLocation() {
        if (tracking) return
        try {
            var any = false
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
                any = true
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, listener, Looper.getMainLooper())
                any = true
            }
            tracking = any
            if (!any) status.value = "GPS HP mati. Nyalakan Lokasi."
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { p ->
                try {
                    lm.getLastKnownLocation(p)?.let { if (myPos.value == null) onLoc(it) }
                } catch (_: Exception) {
                }
            }
        } catch (_: SecurityException) {
            status.value = "Izin lokasi belum diberikan"
        }
    }

    private fun onLoc(l: Location) {
        val s = session
        if (s != null && l.provider == LocationManager.NETWORK_PROVIDER) return   // saat navigasi pakai GPS saja
        val p = LatLon(l.latitude, l.longitude)
        myPos.value = p
        if (l.hasSpeed()) speedKmh.value = (l.speed * 3.6f).roundToInt()
        if (l.hasBearing() && l.hasSpeed() && l.speed > 2f) lastGpsBearing = l.bearing
        if (wantRoute && dest.value != null) {
            wantRoute = false
            status.value = ""
            fetchRoute(p)
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastInfo > 20000) sendInfo()
        if (s == null) return
        val st = s.update(p)
        nav.value = st
        if (AppStore.haptic.value && !st.arrived && st.distToTurn <= 100 && st.stepNo != lastVibStep) {
            lastVibStep = st.stepNo
            vibrate()
        }
        if (st.arrived && !arrivedLogged) {
            arrivedLogged = true
            AppStore.addTrip(
                Trip(
                    dest.value?.name ?: "Tujuan",
                    route.value?.distanceM ?: 0.0,
                    (SystemClock.elapsedRealtime() - startedAt) / 1000.0,
                    System.currentTimeMillis(),
                )
            )
        }
        if (st.offRoute && now - lastReroute > 15000) {
            lastReroute = now
            status.value = "Keluar jalur, menghitung ulang..."
            fetchRoute(p)
        }
        if (now - lastSend >= 1000 || st.arrived) {
            lastSend = now
            sendNav(st)
        }
    }

    // ---------- pencarian & rute ----------
    fun submit(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        query.value = t
        busy.value = true
        status.value = ""
        results.value = emptyList()
        io.launch {
            try {
                if (t.startsWith("http", ignoreCase = true) || Net.parseCoords(t) != null) {
                    val p = Net.resolveLink(t) ?: throw IOException("link tidak dikenali")
                    select(p)
                } else {
                    val r = Net.search(t, myPos.value)
                    results.value = r
                    if (r.isEmpty()) status.value = "Tempat tidak ditemukan"
                }
            } catch (e: Exception) {
                status.value = "Gagal: ${e.message}"
            } finally {
                busy.value = false
            }
        }
    }

    fun select(p: Place) {
        results.value = emptyList()
        dest.value = p
        route.value = null
        val here = myPos.value
        if (here == null) {
            wantRoute = true
            status.value = "Menunggu sinyal GPS..."
        } else {
            fetchRoute(here)
        }
    }

    fun setProfile(p: Profile) {
        profile.value = p
        val here = myPos.value
        if (dest.value != null && here != null) fetchRoute(here)
    }

    fun clearDest() {
        stopNav()
        dest.value = null
        route.value = null
        status.value = ""
    }

    private fun fetchRoute(from: LatLon) {
        val d = dest.value ?: return
        busy.value = true
        io.launch {
            try {
                val r = Net.route(profile.value, from, LatLon(d.lat, d.lon))
                route.value = r
                status.value = ""
                if (session != null) session = NavSession(r)
            } catch (e: Exception) {
                status.value = "Rute gagal: ${e.message}"
            } finally {
                busy.value = false
            }
        }
    }

    // ---------- navigasi ----------
    fun startNav() {
        val r = route.value ?: return
        val s = NavSession(r)
        session = s
        lastSend = 0
        lastVibStep = -1
        arrivedLogged = false
        startedAt = SystemClock.elapsedRealtime()
        try {
            ContextCompat.startForegroundService(
                ctx,
                Intent(ctx, NavService::class.java).putExtra("dest", dest.value?.name ?: ""),
            )
        } catch (_: Exception) {
        }
        val here = myPos.value
        val st = if (here != null) s.update(here)
        else NavState("LURUS", "Mulai perjalanan", 0, r.distanceM, ceil(r.durationS / 60.0).toInt(), false, false)
        nav.value = st
        sendInfo()
        sendNav(st)
        startFrames()
    }

    /** Kirim peta JPEG ke ESP lewat WiFi secara berkala selama navigasi. */
    private fun startFrames() {
        frameJob?.cancel()
        frameJob = io.launch {
            while (isActive && session != null) {
                val t0 = SystemClock.elapsedRealtime()
                sendFrame()
                val wait = AppStore.mapIntervalMs.value - (SystemClock.elapsedRealtime() - t0)
                delay(wait.coerceAtLeast(150))
            }
        }
    }

    private fun sendFrame() {
        val ip = ble.espIp.value
        if (ip.isEmpty()) {
            mapStatus.value = "WiFi ESP belum tersambung, peta tidak dikirim"
            return
        }
        val here = myPos.value
        if (here == null) {
            mapStatus.value = "Menunggu GPS untuk peta"
            return
        }
        try {
            val bearing = session?.bearing() ?: lastGpsBearing
            val jpg = renderer.render(here, bearing, route.value, dest.value, 240, 180, AppStore.jpegQuality.value)
            if (jpg.size > 39000) {
                val small = renderer.render(here, bearing, route.value, dest.value, 240, 180, 50)
                postJpeg("http://$ip/map", small)
                mapStatus.value = "Peta terkirim (${small.size / 1024} KB)"
            } else {
                postJpeg("http://$ip/map", jpg)
                mapStatus.value = "Peta terkirim (${jpg.size / 1024} KB)"
            }
        } catch (e: Exception) {
            mapStatus.value = "Peta gagal terkirim: ${e.message ?: "tidak ada jawaban"}"
        }
    }

    /** Dipakai tombol "Kirim peta tes" di layar Perangkat. */
    fun sendTestFrame() {
        io.launch {
            if (myPos.value == null) {
                mapStatus.value = "Menunggu GPS. Buka menu Peta sebentar dulu."
                return@launch
            }
            sendFrame()
        }
    }

    fun stopNav() {
        if (session == null && nav.value == null) return
        frameJob?.cancel()
        frameJob = null
        mapStatus.value = ""
        session = null
        nav.value = null
        ctx.stopService(Intent(ctx, NavService::class.java))
        ble.send(Proto.STOP)
    }

    private fun sendNav(st: NavState) {
        val d = dest.value?.name?.take(22) ?: "Tujuan"
        val line = if (st.arrived) Proto.nav("TIBA", 0, d, speedKmh.value)
        else Proto.nav(st.dir, st.distToTurn.coerceAtLeast(1), d, speedKmh.value, st.remainM / 1000.0, st.etaMin)
        ble.send(line)
    }

    private fun vibrate() {
        try {
            ctx.getSystemService(Vibrator::class.java)
                ?.vibrate(VibrationEffect.createOneShot(300, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
        }
    }

    private fun sendInfo() {
        lastInfo = SystemClock.elapsedRealtime()
        ble.send(Proto.info(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), phoneBattery(ctx)))
    }

    fun destroy() {
        frameJob?.cancel()
        ctx.stopService(Intent(ctx, NavService::class.java))
        try {
            lm.removeUpdates(listener)
        } catch (_: Exception) {
        }
        tracking = false
    }
}

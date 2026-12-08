package com.amy.gpsviewer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.graphics.Color as AColor
import android.graphics.drawable.GradientDrawable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import kotlin.math.abs

private class MapRefs {
    var line: Polyline? = null
    var shownRoute: RouteResult? = null
    var destMarker: Marker? = null
    var shownDest: Place? = null
    var me: Marker? = null
    var centered = false
}

fun fmtDist(m: Double): String =
    if (m >= 1000) "%.1f km".format(java.util.Locale.US, m / 1000.0) else "${m.toInt()} m"

fun fmtDur(s: Double): String {
    val min = Math.ceil(s / 60.0).toInt()
    return if (min >= 60) "${min / 60} j ${min % 60} mnt" else "$min mnt"
}

@Composable
fun MapScreen(nc: NavController, espConnected: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val clip = LocalClipboardManager.current

    val dest by nc.dest.collectAsState()
    val route by nc.route.collectAsState()
    val pos by nc.myPos.collectAsState()
    val nav by nc.nav.collectAsState()
    val results by nc.results.collectAsState()
    val status by nc.status.collectAsState()
    val mapStatus by nc.mapStatus.collectAsState()
    val busy by nc.busy.collectAsState()
    val profile by nc.profile.collectAsState()
    val speed by nc.speedKmh.collectAsState()
    val favs by AppStore.favorites.collectAsState()
    var q by remember { mutableStateOf(nc.query.value) }
    val navState = nav
    val navigating = navState != null

    val gpsPrompt = rememberGpsPrompt { nc.startLocation() }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        gpsPrompt()
    }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val need = ArrayList<String>()
        if (!granted) {
            need.add(Manifest.permission.ACCESS_FINE_LOCATION)
            need.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (granted) gpsPrompt()
        if (need.isNotEmpty()) locLauncher.launch(need.toTypedArray())
    }
    DisposableEffect(navigating) {
        view.keepScreenOn = navigating
        onDispose { view.keepScreenOn = false }
    }

    val refs = remember { MapRefs() }
    val dot = remember {
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFF2F6BFF.toInt())
            setSize(44, 44)
            setStroke(8, AColor.WHITE)
        }
    }
    val mapView = remember {
        Configuration.getInstance().apply {
            userAgentValue = ctx.packageName
            osmdroidBasePath = File(ctx.filesDir, "osmdroid")
            osmdroidTileCache = File(ctx.filesDir, "osmdroid/tiles")
        }
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(15.0)
            controller.setCenter(GeoPoint(-6.2, 106.8))
        }
    }
    DisposableEffect(Unit) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
            update = { mv ->
                if (refs.shownRoute !== route) {
                    refs.line?.let { mv.overlays.remove(it) }
                    refs.line = null
                    val r = route
                    if (r != null) {
                        val gp = r.points.map { GeoPoint(it.lat, it.lon) }
                        val pl = Polyline()
                        pl.setPoints(gp)
                        pl.outlinePaint.color = 0xFF7B61F2.toInt()
                        pl.outlinePaint.strokeWidth = 16f
                        mv.overlays.add(0, pl)
                        refs.line = pl
                        if (nav == null) {
                            val bb = BoundingBox.fromGeoPoints(gp)
                            mv.post { mv.zoomToBoundingBox(bb, true, 160) }
                        }
                    }
                    refs.shownRoute = r
                }
                if (refs.shownDest !== dest) {
                    refs.destMarker?.let { mv.overlays.remove(it) }
                    refs.destMarker = null
                    val d = dest
                    if (d != null) {
                        val m = Marker(mv)
                        m.position = GeoPoint(d.lat, d.lon)
                        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        m.title = d.name
                        mv.overlays.add(m)
                        refs.destMarker = m
                        if (route == null) mv.controller.animateTo(m.position)
                    }
                    refs.shownDest = d
                }
                val p = pos
                if (p != null) {
                    val gp = GeoPoint(p.lat, p.lon)
                    var m = refs.me
                    if (m == null) {
                        m = Marker(mv)
                        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        m.icon = dot
                        m.setOnMarkerClickListener { _, _ -> true }
                        mv.overlays.add(m)
                        refs.me = m
                    }
                    m.position = gp
                    if (!refs.centered) {
                        refs.centered = true
                        if (dest == null) {
                            mv.controller.setZoom(16.0)
                            mv.controller.setCenter(gp)
                        }
                    }
                    if (nav != null) {
                        if (mv.zoomLevelDouble < 17.5) mv.controller.setZoom(18.0)
                        mv.controller.animateTo(gp)
                    }
                }
                mv.invalidate()
            },
        )

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            if (navState == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NeoIconButton(Icons.Filled.ArrowBack, onClick = onBack)
                    Spacer(Modifier.width(8.dp))
                    NeoSearchField(
                        value = q,
                        onChange = { q = it },
                        placeholder = "Cari tempat / link Google Maps",
                        leading = Icons.Filled.Search,
                        onPaste = { clip.getText()?.text?.let { q = it } },
                        onSubmit = { nc.submit(q) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (results.isNotEmpty()) {
                    NeoSurface(Modifier.fillMaxWidth().padding(top = 8.dp), radius = 14.dp, shadow = 4.dp) {
                        Column {
                            results.forEach { pl ->
                                Text(
                                    pl.name,
                                    color = NeoColors.Ink,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            q = pl.name
                                            nc.select(pl)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                }
                if (busy || status.isNotEmpty()) {
                    NeoSurface(Modifier.padding(top = 8.dp), color = NeoColors.Yellow, radius = 12.dp, shadow = 3.dp) {
                        Text(
                            if (busy && status.isEmpty()) "Memproses..." else status,
                            color = NeoColors.Ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            } else {
                NeoSurface(Modifier.fillMaxWidth(), color = NeoColors.Green) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (navState.dir == "TIBA") Icons.Filled.Flag else Icons.Filled.ArrowUpward,
                            null,
                            tint = NeoColors.Ink,
                            modifier = Modifier
                                .size(56.dp)
                                .rotate(
                                    when (navState.dir) {
                                        "KIRI" -> -90f
                                        "KANAN" -> 90f
                                        else -> 0f
                                    }
                                ),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                if (navState.arrived) "Tiba!" else fmtDist(navState.distToTurn.toDouble()),
                                color = NeoColors.Ink, fontSize = 34.sp, fontWeight = FontWeight.Black,
                            )
                            Text(
                                navState.instruction,
                                color = NeoColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (mapStatus.isNotEmpty() && navState != null) {
                    NeoSurface(Modifier.padding(top = 8.dp), color = NeoColors.Sand, radius = 12.dp, shadow = 3.dp) {
                        Text(
                            mapStatus, color = NeoColors.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                if (status.isNotEmpty()) {
                    NeoSurface(Modifier.padding(top = 8.dp), color = NeoColors.Yellow, radius = 12.dp, shadow = 3.dp) {
                        Text(
                            status, color = NeoColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            val d = dest
            if (d != null) {
                val saved = favs.any { abs(it.lat - d.lat) < 1e-5 && abs(it.lon - d.lon) < 1e-5 }
                NeoSurface(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            d.name, color = NeoColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(10.dp))
                        if (navState == null) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Profile.values().forEach { p ->
                                    NeoButton(
                                        p.label,
                                        if (p == profile) NeoColors.Yellow else NeoColors.Paper,
                                        Modifier.weight(1f),
                                    ) { nc.setProfile(p) }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            val r = route
                            Text(
                                if (r != null) "${fmtDist(r.distanceM)}  |  ${fmtDur(r.durationS)}"
                                else if (busy) "Menghitung rute..." else "Rute belum tersedia",
                                color = NeoColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.Black,
                            )
                            if (!espConnected) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "ESP belum terhubung (navigasi tetap jalan di HP)",
                                    color = NeoColors.Muted, fontSize = 12.sp,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                NeoButton("Batal", NeoColors.Paper, Modifier.weight(1f)) { nc.clearDest(); q = "" }
                                NeoButton(
                                    if (saved) "Tersimpan" else "Simpan",
                                    if (saved) NeoColors.Sand else NeoColors.Paper,
                                    Modifier.weight(1f),
                                ) { AppStore.toggleFavorite(d) }
                            }
                            Spacer(Modifier.height(6.dp))
                            NeoButton(
                                "Mulai Navigasi",
                                if (r != null) NeoColors.Green else NeoColors.Gray,
                                Modifier.fillMaxWidth(),
                            ) { if (r != null) nc.startNav() }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("${speed}", color = NeoColors.Ink, fontSize = 26.sp, fontWeight = FontWeight.Black)
                                    Text("km/jam", color = NeoColors.Muted, fontSize = 12.sp)
                                }
                                Column {
                                    Text(fmtDist(navState.remainM), color = NeoColors.Ink, fontSize = 26.sp, fontWeight = FontWeight.Black)
                                    Text("sisa", color = NeoColors.Muted, fontSize = 12.sp)
                                }
                                Column {
                                    Text("${navState.etaMin} mnt", color = NeoColors.Ink, fontSize = 26.sp, fontWeight = FontWeight.Black)
                                    Text("waktu", color = NeoColors.Muted, fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            NeoButton("Stop navigasi", NeoColors.Pink, Modifier.fillMaxWidth()) { nc.stopNav() }
                        }
                    }
                }
            }
        }
    }
}

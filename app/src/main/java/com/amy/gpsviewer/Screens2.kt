package com.amy.gpsviewer

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NeoSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    NeoSurface(
        Modifier.width(68.dp).height(40.dp),
        color = if (checked) NeoColors.Green else NeoColors.Paper,
        radius = 20.dp,
        shadow = 4.dp,
        onClick = { onChange(!checked) },
    ) {
        Box(
            Modifier
                .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(5.dp)
                .size(22.dp)
                .background(NeoColors.Ink, CircleShape)
        )
    }
}

@Composable
fun SectionTitle(text: String) {
    Spacer(Modifier.height(16.dp))
    Text(text, color = NeoColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
    Spacer(Modifier.height(10.dp))
}

@Composable
fun SettingRow(title: String, sub: String?, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = NeoColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (sub != null) Text(sub, color = NeoColors.Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.width(10.dp))
        trailing()
    }
}

private fun toastNotConnected(ctx: Context) =
    Toast.makeText(ctx, "Belum terhubung ke ESP", Toast.LENGTH_SHORT).show()

private fun listenerEnabled(ctx: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

@Suppress("DEPRECATION")
private fun loadApps(ctx: Context): List<Pair<String, String>> {
    val pm = ctx.packageManager
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(i, 0)
        .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
        .distinctBy { it.second }
        .filter { it.second != ctx.packageName }
        .sortedBy { it.first.lowercase() }
}

// ---------------------------------------------------------------- Notifikasi
@Composable
fun NotifScreen(ble: BleClient, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val fwd by AppStore.forwardNotif.collectAsState()
    val wl by AppStore.whitelist.collectAsState()
    var picking by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(listenerEnabled(ctx)) }
    LaunchedEffect(Unit) {
        while (true) {
            enabled = listenerEnabled(ctx)
            delay(1000)
        }
    }
    BackHandler(enabled = picking) { picking = false }

    if (picking) {
        val apps = remember { loadApps(ctx) }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            TopBar("Pilih aplikasi", onBack = { picking = false })
            Spacer(Modifier.height(6.dp))
            Text(
                "Notifikasi dari aplikasi yang dicentang akan tampil di layar ESP.",
                color = NeoColors.Muted, fontSize = 13.sp,
            )
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.weight(1f)) {
                items(apps, key = { it.second }) { (label, pkg) ->
                    SettingRow(label, null) {
                        NeoSwitch(pkg in wl) { AppStore.toggleApp(pkg) }
                    }
                }
            }
        }
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        TopBar("Notifikasi", onBack)
        Spacer(Modifier.height(20.dp))

        NeoSurface(Modifier.fillMaxWidth(), color = if (enabled) NeoColors.Green else NeoColors.Pink) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    if (enabled) "Akses notifikasi aktif" else "Akses notifikasi belum aktif",
                    color = NeoColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
                )
                if (!enabled) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Aktifkan akses untuk GPS Viewer. Jika tombolnya abu-abu (apk di luar Play Store), buka Info Aplikasi, tekan titik tiga di kanan atas, lalu pilih \"Izinkan setelan terbatas\".",
                        color = NeoColors.Ink, fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    NeoButton("Buka pengaturan akses", NeoColors.Yellow, Modifier.fillMaxWidth()) {
                        ctx.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }
        }

        SectionTitle("Pengaturan")
        SettingRow("Teruskan ke ESP", "Tampilkan notifikasi HP di layar ESP") {
            NeoSwitch(fwd) {
                AppStore.setForward(it)
                ble.send(Proto.cfg("notif", if (it) "1" else "0"))
            }
        }
        NeoButton(
            "Pilih aplikasi (${wl.size} dipilih)", NeoColors.Sand, Modifier.fillMaxWidth(),
        ) { picking = true }

        SectionTitle("Coba")
        NeoButton("Kirim notifikasi tes", NeoColors.Pink, Modifier.fillMaxWidth()) {
            if (!ble.send(Proto.notif("GPS Viewer", "Notifikasi tes dari HP"))) toastNotConnected(ctx)
        }
    }
}

// ---------------------------------------------------------------- Tempat
@Composable
fun PlacesScreen(nc: NavController, onBack: () -> Unit, openMap: () -> Unit) {
    val favs by AppStore.favorites.collectAsState()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        TopBar("Tempat", onBack)
        Spacer(Modifier.height(20.dp))
        if (favs.isEmpty()) {
            NeoSurface(Modifier.fillMaxWidth(), color = NeoColors.Sand) {
                Text(
                    "Belum ada tempat tersimpan. Cari tujuan di Peta, lalu tekan Simpan.",
                    color = NeoColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        favs.forEach { p ->
            NeoSurface(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                onClick = {
                    nc.query.value = p.name
                    nc.select(p)
                    openMap()
                },
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Place, null, tint = NeoColors.Pink, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        p.name, color = NeoColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Hapus", color = NeoColors.Pink, fontSize = 14.sp, fontWeight = FontWeight.Black,
                        modifier = Modifier.clickable { AppStore.removeFavorite(p) }.padding(6.dp),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Riwayat
@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val hist by AppStore.history.collectAsState()
    val fmt = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale("id", "ID")) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        TopBar("Riwayat", onBack)
        Spacer(Modifier.height(20.dp))
        if (hist.isEmpty()) {
            NeoSurface(Modifier.fillMaxWidth(), color = NeoColors.Lime) {
                Text(
                    "Belum ada perjalanan. Riwayat tercatat saat lu sampai di tujuan.",
                    color = NeoColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            hist.forEach { t ->
                NeoSurface(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            t.name, color = NeoColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${fmtDist(t.distM)}  |  ${fmtDur(t.durS)}",
                            color = NeoColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        )
                        Text(fmt.format(Date(t.at)), color = NeoColors.Muted, fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            NeoButton("Hapus semua riwayat", NeoColors.Pink, Modifier.fillMaxWidth()) { AppStore.clearHistory() }
        }
    }
}

// ---------------------------------------------------------------- Pengaturan
@Composable
fun SettingsScreen(ble: BleClient, nc: NavController, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val dark by AppStore.espDark.collectAsState()
    val haptic by AppStore.haptic.collectAsState()
    val defProfile by AppStore.defaultProfile.collectAsState()
    val interval by AppStore.mapIntervalMs.collectAsState()
    val quality by AppStore.jpegQuality.collectAsState()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        TopBar("Pengaturan", onBack)

        SectionTitle("Layar ESP")
        Text("Tema layar", color = NeoColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NeoButton("Gelap", if (dark) NeoColors.Yellow else NeoColors.Paper, Modifier.weight(1f)) {
                AppStore.setEspDark(true)
                ble.send(Proto.cfg("theme", "dark"))
            }
            NeoButton("Terang", if (!dark) NeoColors.Yellow else NeoColors.Paper, Modifier.weight(1f)) {
                AppStore.setEspDark(false)
                ble.send(Proto.cfg("theme", "light"))
            }
        }
        Spacer(Modifier.height(8.dp))
        NeoButton("Mulai ulang ESP", NeoColors.Pink, Modifier.fillMaxWidth()) {
            if (!ble.send(Proto.RESTART)) toastNotConnected(ctx)
        }

        SectionTitle("Peta di layar ESP")
        Text("Seberapa sering peta dikirim", color = NeoColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("0,5 dtk" to 500, "1 dtk" to 1000, "2 dtk" to 2000).forEach { (label, ms) ->
                NeoButton(label, if (interval == ms) NeoColors.Yellow else NeoColors.Paper, Modifier.weight(1f)) {
                    AppStore.setMapInterval(ms)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Kualitas gambar", color = NeoColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Rendah" to 60, "Sedang" to 75, "Tinggi" to 90).forEach { (label, q) ->
                NeoButton(label, if (quality == q) NeoColors.Yellow else NeoColors.Paper, Modifier.weight(1f)) {
                    AppStore.setJpegQuality(q)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Kualitas tinggi = gambar lebih tajam tapi lebih lambat sampai ke ESP.",
            color = NeoColors.Muted, fontSize = 12.sp,
        )

        SectionTitle("Navigasi")
        SettingRow("Getar mendekati belokan", "HP bergetar saat belokan tinggal ±100 m") {
            NeoSwitch(haptic) { AppStore.setHaptic(it) }
        }
        Text("Jenis rute bawaan", color = NeoColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Profile.values().forEach { p ->
                NeoButton(
                    p.label, if (p == defProfile) NeoColors.Yellow else NeoColors.Paper, Modifier.weight(1f),
                ) {
                    AppStore.setDefaultProfile(p)
                    nc.profile.value = p
                }
            }
        }

        SectionTitle("Tentang")
        NeoSurface(Modifier.fillMaxWidth(), color = NeoColors.Sand) {
            Column(Modifier.padding(16.dp)) {
                Text("GPS Viewer v0.2", color = NeoColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Proyek mata kuliah Internet of Things: sistem navigasi sepeda motor yang menampilkan petunjuk arah pada layar ESP32. Aplikasi ini berperan sebagai pengendali di sisi ponsel.",
                    color = NeoColors.Ink, fontSize = 13.sp,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

package com.amy.gpsviewer

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class Screen(val title: String) {
    Home("Beranda"),
    Device("Perangkat"),
    Map("Peta"),
    Notif("Notifikasi"),
    Places("Tempat"),
    History("Riwayat"),
    Settings("Pengaturan"),
}

fun blePermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 31)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

@Composable
fun TopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        NeoIconButton(Icons.Filled.ArrowBack, onClick = onBack)
        Spacer(Modifier.width(14.dp))
        Text(title, color = NeoColors.Ink, fontSize = 28.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
fun HomeScreen(
    link: LinkState,
    deviceName: String,
    mapSub: String,
    subs: Map<Screen, String>,
    go: (Screen) -> Unit,
    onSubmit: (String) -> Unit,
) {
    val clip = LocalClipboardManager.current
    var dest by remember { mutableStateOf("") }
    val connected = link == LinkState.CONNECTED

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            NeoIconButton(Icons.Filled.Settings) { go(Screen.Settings) }
            Row {
                NeoIconButton(
                    if (connected) Icons.Filled.BluetoothConnected else Icons.Filled.Bluetooth,
                    color = if (connected) NeoColors.Green else NeoColors.Paper,
                ) { go(Screen.Device) }
                Spacer(Modifier.width(8.dp))
                NeoIconButton(Icons.Filled.Search) { go(Screen.Map) }
            }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            "Jalan sekarang.\nTiba tanpa ribet.",
            color = NeoColors.Ink,
            fontSize = 38.sp,
            lineHeight = 41.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-1).sp,
        )
        Spacer(Modifier.height(18.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            NeoSearchField(
                value = dest,
                onChange = { dest = it },
                placeholder = "Cari tempat / link Google Maps",
                leading = Icons.Filled.Place,
                onPaste = { clip.getText()?.text?.let { dest = it } },
                modifier = Modifier.weight(1f),
                onSubmit = { if (dest.isBlank()) go(Screen.Map) else onSubmit(dest) },
            )
            Spacer(Modifier.width(8.dp))
            NeoIconButton(Icons.Filled.Add, color = NeoColors.Yellow) {
                if (dest.isBlank()) go(Screen.Map) else onSubmit(dest)
            }
        }

        Spacer(Modifier.height(18.dp))
        Text("Menu", color = NeoColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(10.dp))

        val cards = listOf(
            Triple(Screen.Map, mapSub, NeoColors.Green to Icons.Filled.Map),
            Triple(
                Screen.Device,
                if (connected) deviceName else "Belum terhubung",
                NeoColors.Purple to Icons.Filled.Bluetooth,
            ),
            Triple(Screen.Notif, subs[Screen.Notif] ?: "", NeoColors.Pink to Icons.Filled.Notifications),
            Triple(Screen.Places, subs[Screen.Places] ?: "", NeoColors.Sand to Icons.Filled.Place),
            Triple(Screen.History, subs[Screen.History] ?: "", NeoColors.Lime to Icons.Filled.History),
            Triple(Screen.Settings, subs[Screen.Settings] ?: "", NeoColors.Gray to Icons.Filled.Settings),
        )
        cards.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                row.forEach { (screen, sub, style) ->
                    FolderCard(
                        title = screen.title,
                        sub = sub,
                        color = style.first,
                        icon = style.second,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                        badge = if (screen == Screen.Device && !connected) "BLE" else null,
                    ) { go(screen) }
                }
            }
        }
    }
}

private class TestPacket(val label: String, val color: Color, val line: () -> String)

fun phoneBattery(ctx: Context): Int {
    val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
}

@Composable
fun DeviceScreen(ble: BleClient, nc: NavController, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val link by ble.state.collectAsState()
    val name by ble.deviceName.collectAsState()
    val log by ble.log.collectAsState()
    val connected = link == LinkState.CONNECTED
    val espIp by ble.espIp.collectAsState()
    val wifiMsg by ble.wifiMsg.collectAsState()
    val mapStatus by nc.mapStatus.collectAsState()
    var ssid by remember { mutableStateOf(AppStore.wifiSsid.value) }
    var pass by remember { mutableStateOf(AppStore.wifiPass.value) }

    var showHotspot by remember { mutableStateOf(false) }

    val btEnable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) ble.startScan()
        else Toast.makeText(ctx, "Bluetooth perlu dinyalakan", Toast.LENGTH_SHORT).show()
    }

    fun startOrEnable() {
        val ad = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (ad != null && !ad.isEnabled) btEnable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        else ble.startScan()
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) startOrEnable()
        else Toast.makeText(ctx, "Izin Bluetooth diperlukan", Toast.LENGTH_SHORT).show()
    }

    fun connect() {
        val need = blePermissions()
        if (need.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }) {
            startOrEnable()
        } else {
            launcher.launch(need)
        }
    }

    fun send(line: String) {
        if (!ble.send(line)) Toast.makeText(ctx, "Belum terhubung ke ESP", Toast.LENGTH_SHORT).show()
    }

    val tests = listOf(
        TestPacket("Info jam+baterai", NeoColors.Sand) {
            Proto.info(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), phoneBattery(ctx))
        },
        TestPacket("Belok kanan 120 m", NeoColors.Green) { Proto.nav("KANAN", 120, "Kampus ASA", 35, 3.2, 9) },
        TestPacket("Belok kiri 80 m", NeoColors.Lime) { Proto.nav("KIRI", 80, "Kampus ASA", 28, 3.1, 8) },
        TestPacket("Tiba", NeoColors.Yellow) { Proto.nav("TIBA", 0, "Kampus ASA", 0) },
        TestPacket("Notif WhatsApp", NeoColors.Pink) { Proto.notif("WhatsApp", "Bang posisi dimana ya?") },
        TestPacket("Stop navigasi", NeoColors.Gray) { Proto.STOP },
    )

    if (showHotspot) {
        NeoDialog(
            title = "Hotspot sudah menyala?",
            text = "ESP menyambung ke hotspot HP. Hotspot harus menyala dulu, dan Android tidak mengizinkan aplikasi menyalakannya sendiri. Ketuk tombol di bawah untuk membuka pengaturan hotspot.",
            confirm = "Buka pengaturan hotspot",
            onConfirm = { openHotspotSettings(ctx) },
            dismiss = "Sudah menyala, kirim ke ESP",
            onDismiss = {
                showHotspot = false
                AppStore.setWifi(ssid.trim(), pass)
                send(Proto.wifi(ssid.trim(), pass))
            },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        TopBar("Perangkat", onBack)
        Spacer(Modifier.height(20.dp))

        NeoSurface(Modifier.fillMaxWidth(), color = if (connected) NeoColors.Green else NeoColors.Paper) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(16.dp)
                        .background(if (connected) Color.White else NeoColors.Pink, CircleShape)
                        .border(3.dp, NeoColors.Ink, CircleShape)
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        when (link) {
                            LinkState.IDLE -> "Belum terhubung"
                            LinkState.SCANNING -> "Mencari GPS Viewer..."
                            LinkState.CONNECTING -> "Menyambung..."
                            LinkState.CONNECTED -> "Terhubung"
                        },
                        color = NeoColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        if (name.isEmpty()) "BLE  |  Nordic UART" else "$name  |  BLE",
                        color = NeoColors.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        if (connected || link == LinkState.CONNECTING || link == LinkState.SCANNING) {
            NeoButton("Putuskan", NeoColors.Pink, Modifier.fillMaxWidth()) { ble.disconnect() }
        } else {
            NeoButton("Cari & sambungkan", NeoColors.Yellow, Modifier.fillMaxWidth(), Icons.Filled.Bluetooth) { connect() }
        }

        Spacer(Modifier.height(18.dp))
        Text("WiFi untuk peta", color = NeoColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Nyalakan hotspot HP (2,4 GHz), lalu isi nama & sandinya di sini. ESP akan menyambung ke hotspot itu dan menerima gambar peta dari HP.",
            color = NeoColors.Muted, fontSize = 13.sp,
        )
        Spacer(Modifier.height(10.dp))
        NeoField(ssid, { ssid = it }, "Nama WiFi / hotspot", Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        NeoField(pass, { pass = it }, "Sandi WiFi", Modifier.fillMaxWidth(), password = true)
        Spacer(Modifier.height(8.dp))
        NeoButton("Kirim WiFi ke ESP", NeoColors.Purple, Modifier.fillMaxWidth()) {
            if (ssid.isBlank()) {
                Toast.makeText(ctx, "Isi nama WiFi dulu", Toast.LENGTH_SHORT).show()
            } else {
                showHotspot = true
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            NeoButton("Cek status", NeoColors.Sand, Modifier.weight(1f)) { send(Proto.WIFI_ASK) }
            Spacer(Modifier.width(6.dp))
            NeoButton("Kirim peta tes", NeoColors.Green, Modifier.weight(1f)) {
                if (espIp.isEmpty()) {
                    Toast.makeText(ctx, "WiFi ESP belum tersambung. Nyalakan hotspot lalu kirim WiFi ke ESP dulu.", Toast.LENGTH_LONG).show()
                } else {
                    nc.sendTestFrame()
                    Toast.makeText(ctx, "Mengirim peta tes...", Toast.LENGTH_SHORT).show()
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        NeoSurface(Modifier.fillMaxWidth(), color = if (espIp.isNotEmpty()) NeoColors.Green else NeoColors.Paper, radius = 14.dp, shadow = 4.dp) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    if (espIp.isNotEmpty()) "WiFi ESP: $espIp" else "WiFi ESP: belum tersambung",
                    color = NeoColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                )
                if (wifiMsg.isNotEmpty()) Text(wifiMsg, color = NeoColors.Ink, fontSize = 12.sp)
                if (mapStatus.isNotEmpty()) Text(mapStatus, color = NeoColors.Ink, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(18.dp))
        Text("Tes kirim ke layar", color = NeoColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(10.dp))
        tests.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                row.forEachIndexed { i, t ->
                    if (i > 0) Spacer(Modifier.width(6.dp))
                    NeoButton(t.label, t.color, Modifier.weight(1f)) { send(t.line()) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("Catatan", color = NeoColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(10.dp))
        NeoSurface(Modifier.fillMaxWidth(), radius = 14.dp, shadow = 4.dp) {
            Column(Modifier.padding(12.dp)) {
                if (log.isEmpty()) {
                    Text("Belum ada aktivitas", color = NeoColors.Muted, fontSize = 13.sp)
                } else {
                    log.take(10).forEach {
                        Text(it, color = NeoColors.Ink, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

@Composable
fun PlaceholderScreen(title: String, note: String, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        TopBar(title, onBack)
        Spacer(Modifier.height(24.dp))
        NeoSurface(Modifier.fillMaxWidth(), color = NeoColors.Yellow) {
            Column(Modifier.padding(18.dp)) {
                Text("Segera hadir", color = NeoColors.Ink, fontSize = 22.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(6.dp))
                Text(note, color = NeoColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

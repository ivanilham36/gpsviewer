package com.amy.gpsviewer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    private lateinit var ble: BleClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ble = BleClient(applicationContext)
        setContent { GpsViewerApp(ble) }
    }

    override fun onDestroy() {
        if (isFinishing) ble.disconnect()
        super.onDestroy()
    }
}

@Composable
fun GpsViewerApp(ble: BleClient) {
    var screen by remember { mutableStateOf(Screen.Home) }
    val link by ble.state.collectAsState()
    val name by ble.deviceName.collectAsState()
    val home = { screen = Screen.Home }

    BackHandler(enabled = screen != Screen.Home) { home() }

    Box(Modifier.fillMaxSize().background(NeoColors.Paper)) {
        when (screen) {
            Screen.Home -> HomeScreen(link, name) { screen = it }
            Screen.Device -> DeviceScreen(ble, home)
            Screen.Map -> PlaceholderScreen("Peta", "Pencarian tujuan, rute, dan kirim peta JPEG ke ESP (milestone 2).", home)
            Screen.Notif -> PlaceholderScreen("Notifikasi", "Teruskan notifikasi HP ke layar ESP dengan whitelist aplikasi (milestone 3).", home)
            Screen.Places -> PlaceholderScreen("Tempat", "Simpan tempat favorit untuk navigasi cepat.", home)
            Screen.History -> PlaceholderScreen("Riwayat", "Riwayat perjalanan.", home)
            Screen.Settings -> PlaceholderScreen("Pengaturan", "Tema, orientasi layar ESP, interval peta, kualitas gambar, restart ESP.", home)
        }
    }
}

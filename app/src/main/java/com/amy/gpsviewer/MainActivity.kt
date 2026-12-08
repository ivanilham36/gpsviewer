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
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    private lateinit var ble: BleClient
    private lateinit var nc: NavController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppStore.init(applicationContext)
        ble = BleClient(applicationContext)
        AppHolder.ble = ble
        nc = NavController(applicationContext, ble)
        setContent { GpsViewerApp(ble, nc) }
    }

    override fun onDestroy() {
        if (isFinishing) {
            nc.destroy()
            ble.disconnect()
        }
        super.onDestroy()
    }
}

@Composable
fun GpsViewerApp(ble: BleClient, nc: NavController) {
    var screen by remember { mutableStateOf(Screen.Home) }
    val link by ble.state.collectAsState()
    val name by ble.deviceName.collectAsState()
    val dest by nc.dest.collectAsState()
    val favs by AppStore.favorites.collectAsState()
    val hist by AppStore.history.collectAsState()
    val wl by AppStore.whitelist.collectAsState()
    val fwd by AppStore.forwardNotif.collectAsState()
    val subs = mapOf(
        Screen.Notif to (if (fwd) "${wl.size} aplikasi" else "Dimatikan"),
        Screen.Places to "${favs.size} tempat",
        Screen.History to "${hist.size} perjalanan",
        Screen.Settings to "ESP32 & tema",
    )
    LaunchedEffect(link) {
        if (link == LinkState.CONNECTED) {
            delay(1200)
            ble.send(Proto.cfg("theme", if (AppStore.espDark.value) "dark" else "light"))
            ble.send(Proto.cfg("notif", if (AppStore.forwardNotif.value) "1" else "0"))
            ble.send(Proto.WIFI_ASK)
        }
    }
    val home = { screen = Screen.Home }

    BackHandler(enabled = screen != Screen.Home) { home() }

    Box(Modifier.fillMaxSize().background(NeoColors.Paper)) {
        when (screen) {
            Screen.Home -> HomeScreen(
                link, name,
                mapSub = dest?.name?.take(22) ?: "Belum ada rute",
                subs = subs,
                go = { screen = it },
                onSubmit = { t ->
                    nc.submit(t)
                    screen = Screen.Map
                },
            )
            Screen.Device -> DeviceScreen(ble, nc, home)
            Screen.Map -> MapScreen(nc, link == LinkState.CONNECTED, home)
            Screen.Notif -> NotifScreen(ble, home)
            Screen.Places -> PlacesScreen(nc, home) { screen = Screen.Map }
            Screen.History -> HistoryScreen(home)
            Screen.Settings -> SettingsScreen(ble, nc, home)
        }
    }
}

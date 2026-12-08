package com.amy.gpsviewer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority

private fun openLocationSettings(ctx: Context) {
    try {
        ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

/** Buka halaman pengaturan hotspot (Android tidak mengizinkan aplikasi menyalakan hotspot sendiri). */
fun openHotspotSettings(ctx: Context) {
    try {
        val i = Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    } catch (_: Exception) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}

/**
 * Mengembalikan fungsi yang memeriksa GPS. Kalau GPS mati, muncul dialog sistem
 * "Nyalakan lokasi?" (cukup ketuk Ya). Kalau layanan Google tidak ada, buka pengaturan lokasi.
 */
@Composable
fun rememberGpsPrompt(onReady: () -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) onReady()
    }
    return {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            onReady()
        } else {
            try {
                val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L).build()
                val sr = LocationSettingsRequest.Builder().addLocationRequest(req).setAlwaysShow(true).build()
                LocationServices.getSettingsClient(ctx).checkLocationSettings(sr)
                    .addOnSuccessListener { onReady() }
                    .addOnFailureListener { e ->
                        if (e is ResolvableApiException) {
                            try {
                                launcher.launch(IntentSenderRequest.Builder(e.resolution).build())
                            } catch (_: Exception) {
                                openLocationSettings(ctx)
                            }
                        } else {
                            openLocationSettings(ctx)
                        }
                    }
            } catch (_: Throwable) {
                openLocationSettings(ctx)
            }
        }
    }
}

/** Dialog konfirmasi bergaya neo-brutal. */
@Composable
fun NeoDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    dismiss: String,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        NeoSurface(Modifier.fillMaxWidth(), color = NeoColors.Paper) {
            Column(Modifier.padding(18.dp)) {
                Text(title, color = NeoColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(8.dp))
                Text(text, color = NeoColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(14.dp))
                NeoButton(confirm, NeoColors.Yellow, Modifier.fillMaxWidth()) { onConfirm() }
                Spacer(Modifier.height(6.dp))
                NeoButton(dismiss, NeoColors.Paper, Modifier.fillMaxWidth()) { onDismiss() }
            }
        }
    }
}

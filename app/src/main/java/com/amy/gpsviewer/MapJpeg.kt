package com.amy.gpsviewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** Kirim satu frame JPEG ke ESP: POST http://<ip>/map */
fun postJpeg(url: String, bytes: ByteArray) {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 2500
        c.readTimeout = 2500
        c.setRequestProperty("Content-Type", "image/jpeg")
        c.setRequestProperty("Connection", "close")
        c.setFixedLengthStreamingMode(bytes.size)
        c.outputStream.use { it.write(bytes) }
        if (c.responseCode !in 200..299) throw IOException("ESP membalas HTTP ${c.responseCode}")
    } finally {
        c.disconnect()
    }
}

/**
 * Merender peta kecil (tile OSM + rute + posisi) menjadi JPEG untuk layar ESP.
 * Tile diunduh di latar belakang dan disimpan di cache disk supaya bisa dipakai lagi saat sinyal lemah.
 */
class MapRenderer(ctx: Context) {
    private val dir = File(ctx.cacheDir, "jpgtiles").apply { mkdirs() }
    private val mem = LruCache<String, Bitmap>(80)
    private val inflight = ConcurrentHashMap.newKeySet<String>()
    private val pool = Executors.newFixedThreadPool(4)

    private val zoom = 17
    private val scale = 1.35f
    private val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val missPaint = Paint().apply { color = 0xFFDAD7D0.toInt() }
    private val casing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 12f
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF6A4DE8.toInt(); style = Paint.Style.STROKE; strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun wx(lon: Double) = (lon + 180.0) / 360.0 * 256.0 * (1 shl zoom)
    private fun wy(lat: Double): Double {
        val r = Math.toRadians(lat)
        return (1.0 - ln(tan(r) + 1.0 / cos(r)) / PI) / 2.0 * 256.0 * (1 shl zoom)
    }

    private fun tile(x: Int, y: Int): Bitmap? {
        val n = 1 shl zoom
        if (y < 0 || y >= n) return null
        val xx = ((x % n) + n) % n
        val key = "${zoom}_${xx}_$y"
        mem.get(key)?.let { return it }
        val f = File(dir, "$key.png")
        if (f.exists()) {
            BitmapFactory.decodeFile(f.path)?.let {
                mem.put(key, it)
                return it
            }
        }
        if (inflight.add(key)) {
            pool.execute {
                try {
                    val c = URL("https://tile.openstreetmap.org/$zoom/$xx/$y.png").openConnection() as HttpURLConnection
                    c.connectTimeout = 4000
                    c.readTimeout = 4000
                    c.setRequestProperty("User-Agent", "GPSViewer/0.2 (college project)")
                    try {
                        if (c.responseCode == 200) {
                            val data = c.inputStream.use { it.readBytes() }
                            f.writeBytes(data)
                            BitmapFactory.decodeByteArray(data, 0, data.size)?.let { mem.put(key, it) }
                        }
                    } finally {
                        c.disconnect()
                    }
                } catch (_: Exception) {
                } finally {
                    inflight.remove(key)
                }
            }
        }
        return null
    }

    fun render(
        center: LatLon,
        bearing: Float,
        route: RouteResult?,
        dest: Place?,
        w: Int,
        h: Int,
        quality: Int,
    ): ByteArray {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFFEDEBE6.toInt())
        val cx = wx(center.lon)
        val cy = wy(center.lat)
        val px = w / 2f
        val py = h * 0.62f

        c.save()
        c.translate(px, py)
        c.rotate(-bearing)
        c.scale(scale, scale)

        val reach = 150.0
        val x0 = floor((cx - reach) / 256.0).toInt()
        val x1 = floor((cx + reach) / 256.0).toInt()
        val y0 = floor((cy - reach) / 256.0).toInt()
        val y1 = floor((cy + reach) / 256.0).toInt()
        for (tx in x0..x1) {
            for (ty in y0..y1) {
                val dx = (tx * 256.0 - cx).toFloat()
                val dy = (ty * 256.0 - cy).toFloat()
                val t = tile(tx, ty)
                if (t != null) c.drawBitmap(t, dx, dy, tilePaint)
                else c.drawRect(dx, dy, dx + 256f, dy + 256f, missPaint)
            }
        }

        if (route != null) {
            val path = Path()
            var started = false
            for (p in route.points) {
                val x = (wx(p.lon) - cx).toFloat()
                val y = (wy(p.lat) - cy).toFloat()
                if (abs(x) > 400f || abs(y) > 400f) {
                    started = false
                    continue
                }
                if (!started) {
                    path.moveTo(x, y)
                    started = true
                } else {
                    path.lineTo(x, y)
                }
            }
            c.drawPath(path, casing)
            c.drawPath(path, line)
        }
        if (dest != null) {
            val x = (wx(dest.lon) - cx).toFloat()
            val y = (wy(dest.lat) - cy).toFloat()
            if (abs(x) < 400f && abs(y) < 400f) {
                fill.color = 0xFFFFFFFF.toInt()
                c.drawCircle(x, y, 10f, fill)
                fill.color = 0xFFE5334F.toInt()
                c.drawCircle(x, y, 7f, fill)
            }
        }
        c.restore()

        // panah posisi kita (selalu menghadap ke atas)
        val arrow = Path().apply {
            moveTo(px, py - 15f)
            lineTo(px + 11f, py + 11f)
            lineTo(px, py + 5f)
            lineTo(px - 11f, py + 11f)
            close()
        }
        fill.color = 0xFFFFFFFF.toInt()
        fill.style = Paint.Style.STROKE
        fill.strokeWidth = 5f
        c.drawPath(arrow, fill)
        fill.style = Paint.Style.FILL
        fill.color = 0xFF2F6BFF.toInt()
        c.drawPath(arrow, fill)

        val out = ByteArrayOutputStream(16 * 1024)
        bmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(30, 95), out)
        bmp.recycle()
        return out.toByteArray()
    }
}

package com.netero.elo.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class RouteResult(val line: List<GeoPoint>, val meters: Double, val seconds: Double)

/** Rotas pelo servidor de rotas do OpenStreetMap (carro ou a pé). */
object Routing {
    private const val USER_AGENT = "Elo/1.0 (Android; github.com/Netero-mac/Elo)"

    suspend fun route(
        fromLat: Double, fromLng: Double, toLat: Double, toLng: Double, onFoot: Boolean
    ): RouteResult? = withContext(Dispatchers.IO) {
        val profile = if (onFoot) "routed-foot" else "routed-car"
        val url = String.format(
            Locale.US,
            "https://routing.openstreetmap.de/%s/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson",
            profile, fromLng, fromLat, toLng, toLat
        )
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            if (conn.responseCode != 200) return@withContext null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            if (json.optString("code") != "Ok") return@withContext null
            val routes = json.optJSONArray("routes") ?: return@withContext null
            if (routes.length() == 0) return@withContext null
            val r = routes.getJSONObject(0)
            val arr = r.getJSONObject("geometry").getJSONArray("coordinates")
            val line = (0 until arr.length()).map { i ->
                val c = arr.getJSONArray(i)
                GeoPoint(c.getDouble(1), c.getDouble(0))
            }
            RouteResult(line, r.optDouble("distance", 0.0), r.optDouble("duration", 0.0))
        } finally {
            conn.disconnect()
        }
    }

    fun duration(seconds: Double): String {
        val min = (seconds / 60).toInt().coerceAtLeast(1)
        return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
    }
}

/** Abre outros apps de mapa (Google Maps, Waze...). */
object ExternalMaps {
    private fun coords(lat: Double, lng: Double) = String.format(Locale.US, "%.6f,%.6f", lat, lng)

    private fun open(ctx: Context, uri: Uri, fallback: Uri? = null) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            if (fallback != null) {
                try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                }
            }
        }
    }

    /** Navegação passo a passo no Google Maps (ou no navegador, se não tiver o app). */
    fun navigate(ctx: Context, lat: Double, lng: Double, onFoot: Boolean = false) {
        val mode = if (onFoot) "walking" else "driving"
        open(ctx, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${coords(lat, lng)}&travelmode=$mode"))
    }

    /** Mostra um ponto no Google Maps (com o nome, se tiver). */
    fun show(ctx: Context, lat: Double, lng: Double, label: String) {
        val query = Uri.encode(if (label.isBlank()) coords(lat, lng) else "$label ${coords(lat, lng)}")
        open(
            ctx,
            Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(coords(lat, lng))}"),
            Uri.parse("geo:${coords(lat, lng)}?q=$query")
        )
    }

    /** Pesquisa no Google Maps (ele usa a localização do celular para achar perto). */
    fun search(ctx: Context, text: String) {
        open(ctx, Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(text)}"))
    }
}

package com.netero.elo.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class GeoResult(val title: String, val subtitle: String, val lat: Double, val lng: Double)

/** Busca de endereços pelo Nominatim (OpenStreetMap). Só busca quando a pessoa toca em buscar. */
object Geocode {
    private const val USER_AGENT = "Elo/1.0 (Android; github.com/Netero-mac/Elo)"

    /** [west, north, east, south] da área que está na tela, para priorizar resultados perto. */
    suspend fun search(query: String, viewbox: DoubleArray?, bounded: Boolean = false): List<GeoResult> =
        withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        var url = "https://nominatim.openstreetmap.org/search?q=$q&format=jsonv2&limit=10" +
            "&countrycodes=br&accept-language=pt-BR"
        if (viewbox != null && viewbox.size == 4) {
            url += String.format(
                Locale.US, "&viewbox=%.5f,%.5f,%.5f,%.5f",
                viewbox[0], viewbox[1], viewbox[2], viewbox[3]
            )
            if (bounded) url += "&bounded=1"
        }
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            if (conn.responseCode != 200) error("A busca de endereços não respondeu. Tente de novo.")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val parts = o.optString("display_name").split(",").map { it.trim() }.filter { it.isNotEmpty() }
                GeoResult(
                    title = parts.take(2).joinToString(", ").ifEmpty { query },
                    subtitle = parts.drop(2).take(2).joinToString(", "),
                    lat = o.optString("lat").toDoubleOrNull() ?: 0.0,
                    lng = o.optString("lon").toDoubleOrNull() ?: 0.0
                )
            }.filter { it.lat != 0.0 || it.lng != 0.0 }
        } finally {
            conn.disconnect()
        }
    }
}

package com.netero.elo.util

import com.netero.elo.data.HistoryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Ajusta o trajeto às ruas usando o serviço "match" do OSRM (OpenStreetMap, grátis).
 * Se o serviço falhar, devolve a linha original.
 */
object RoadSnap {
    private const val MAX_POINTS = 90
    private const val USER_AGENT = "Elo/1.0 (Android; github.com/Netero-mac/Elo)"
    private val cache = mutableMapOf<String, List<List<GeoPoint>>>()

    /** Tira pontos imprecisos e o "tremido" do GPS parado. */
    fun clean(points: List<HistoryPoint>): List<HistoryPoint> {
        val out = mutableListOf<HistoryPoint>()
        for (p in points.sortedBy { it.t }) {
            if (p.acc > 50.0) continue
            val last = out.lastOrNull()
            if (last != null) {
                val d = Geo.distance(last.lat, last.lng, p.lat, p.lng)
                if (d < 12f && p.t - last.t < 10 * 60_000L) continue
            }
            out += p
        }
        return out
    }

    /** Separa em viagens quando há um buraco grande (celular desligado, sem sinal...). */
    fun splitTrips(points: List<HistoryPoint>): List<List<HistoryPoint>> {
        val trips = mutableListOf<MutableList<HistoryPoint>>()
        for (p in points) {
            val current = trips.lastOrNull()
            val last = current?.lastOrNull()
            val gap = last != null &&
                p.t - last.t > 15 * 60_000L &&
                Geo.distance(last.lat, last.lng, p.lat, p.lng) > 300f
            if (current == null || gap) trips += mutableListOf(p) else current += p
        }
        return trips
    }

    fun rawLines(points: List<HistoryPoint>): List<List<GeoPoint>> =
        splitTrips(points).map { trip -> trip.map { GeoPoint(it.lat, it.lng) } }

    suspend fun snap(points: List<HistoryPoint>): List<List<GeoPoint>> = withContext(Dispatchers.IO) {
        val key = "${points.size}:${points.firstOrNull()?.t}:${points.lastOrNull()?.t}"
        cache[key]?.let { return@withContext it }

        val lines = mutableListOf<List<GeoPoint>>()
        var firstRequest = true
        for (trip in splitTrips(points)) {
            if (trip.size < 2) {
                lines += trip.map { GeoPoint(it.lat, it.lng) }
                continue
            }
            var start = 0
            while (start < trip.size - 1) {
                val end = minOf(start + MAX_POINTS, trip.size)
                val chunk = trip.subList(start, end)
                if (!firstRequest) delay(1100) // o servidor gratuito pede no máximo 1 pedido por segundo
                firstRequest = false
                val matched = try {
                    match(chunk)
                } catch (_: Exception) {
                    null
                }
                if (matched.isNullOrEmpty()) lines += chunk.map { GeoPoint(it.lat, it.lng) }
                else lines += matched
                start = end - 1
            }
        }
        cache[key] = lines
        lines
    }

    private fun match(chunk: List<HistoryPoint>): List<List<GeoPoint>>? {
        val coords = chunk.joinToString(";") {
            String.format(Locale.US, "%.6f,%.6f", it.lng, it.lat)
        }
        var lastSecond = 0L
        val timestamps = chunk.joinToString(";") {
            var s = it.t / 1000
            if (s <= lastSecond) s = lastSecond + 1
            lastSecond = s
            s.toString()
        }
        val radiuses = chunk.joinToString(";") {
            val r = if (it.acc <= 0.0) 25.0 else it.acc.coerceIn(10.0, 50.0)
            r.toInt().toString()
        }
        val url = "https://router.project-osrm.org/match/v1/driving/$coords" +
            "?overview=full&geometries=geojson&gaps=split&tidy=true" +
            "&timestamps=$timestamps&radiuses=$radiuses"

        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            if (conn.responseCode != 200) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            if (json.optString("code") != "Ok") return null
            val matchings = json.optJSONArray("matchings") ?: return null
            val out = mutableListOf<List<GeoPoint>>()
            var bestConfidence = 0.0
            for (i in 0 until matchings.length()) {
                val m = matchings.getJSONObject(i)
                bestConfidence = maxOf(bestConfidence, m.optDouble("confidence", 0.0))
                val arr = m.getJSONObject("geometry").getJSONArray("coordinates")
                val line = (0 until arr.length()).map { j ->
                    val c = arr.getJSONArray(j)
                    GeoPoint(c.getDouble(1), c.getDouble(0))
                }
                if (line.size >= 2) out += line
            }
            // Se o serviço não teve confiança nenhuma, melhor mostrar o trajeto original
            if (out.isEmpty() || bestConfidence < 0.05) return null
            return out
        } finally {
            conn.disconnect()
        }
    }
}

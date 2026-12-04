package com.netero.elo.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** Categorias do guia de lugares (filtros do OpenStreetMap). */
enum class PoiCategory(val label: String, val filter: String, val googleQuery: String) {
    PHARMACY("Farmácia", "[\"amenity\"=\"pharmacy\"]", "farmácia"),
    MARKET("Mercado", "[\"shop\"~\"^(supermarket|convenience|greengrocer)$\"]", "mercado"),
    FOOD("Restaurante", "[\"amenity\"~\"^(restaurant|fast_food)$\"]", "restaurante"),
    BAKERY("Padaria", "[\"shop\"=\"bakery\"]", "padaria"),
    CAFE("Café e sorvete", "[\"amenity\"~\"^(cafe|ice_cream)$\"]", "café"),
    FUEL("Posto", "[\"amenity\"=\"fuel\"]", "posto de gasolina"),
    HEALTH("Saúde", "[\"amenity\"~\"^(hospital|clinic|doctors|dentist)$\"]", "hospital"),
    BANK("Banco e caixa", "[\"amenity\"~\"^(bank|atm)$\"]", "caixa eletrônico"),
    SCHOOL("Escola", "[\"amenity\"~\"^(school|university|college)$\"]", "escola")
}

data class Poi(
    val name: String,
    val lat: Double,
    val lng: Double,
    val detail: String,
    val distance: Double
)

/** Procura lugares perto de um ponto usando o OpenStreetMap (Overpass e Nominatim). */
object PlaceSearch {
    private const val USER_AGENT = "Elo/1.0 (Android; github.com/Netero-mac/Elo)"

    suspend fun byCategory(cat: PoiCategory, lat: Double, lng: Double): List<Poi> {
        val near = overpass(cat, lat, lng, 3000)
        return if (near.size >= 3) near else overpass(cat, lat, lng, 10000)
    }

    private suspend fun overpass(cat: PoiCategory, lat: Double, lng: Double, radius: Int): List<Poi> =
        withContext(Dispatchers.IO) {
            val around = String.format(Locale.US, "(around:%d,%.6f,%.6f)", radius, lat, lng)
            val query = "[out:json][timeout:20];(nwr${cat.filter}$around;);out center 80;"
            val url = "https://overpass-api.de/api/interpreter?data=" + URLEncoder.encode(query, "UTF-8")
            val body = get(url)
            val elements = JSONObject(body).optJSONArray("elements") ?: return@withContext emptyList()
            val out = mutableListOf<Poi>()
            for (i in 0 until elements.length()) {
                val e = elements.getJSONObject(i)
                val center = e.optJSONObject("center")
                val pLat = if (e.has("lat")) e.optDouble("lat") else center?.optDouble("lat") ?: continue
                val pLng = if (e.has("lon")) e.optDouble("lon") else center?.optDouble("lon") ?: continue
                val tags = e.optJSONObject("tags") ?: JSONObject()
                val name = tags.optString("name").ifBlank { cat.label }
                val street = tags.optString("addr:street")
                val number = tags.optString("addr:housenumber")
                val address = listOf(street, number).filter { it.isNotBlank() }.joinToString(", ")
                val d = Geo.distance(lat, lng, pLat, pLng).toDouble()
                val detail = listOf(Fmt.distance(d), address).filter { it.isNotBlank() }.joinToString(" · ")
                out += Poi(name, pLat, pLng, detail, d)
            }
            // com nome primeiro, depois os mais perto
            out.sortedWith(compareBy<Poi>({ it.name == cat.label }, { it.distance })).take(40)
        }

    /** Busca livre ("pizzaria", "shopping", nome de um lugar), priorizando a região. */
    suspend fun byText(text: String, lat: Double, lng: Double): List<Poi> {
        val box = doubleArrayOf(lng - 0.15, lat + 0.15, lng + 0.15, lat - 0.15)
        val near = Geocode.search(text, box, bounded = true)
        val results = if (near.isNotEmpty()) near else Geocode.search(text, box, bounded = false)
        return results.map {
            val d = Geo.distance(lat, lng, it.lat, it.lng).toDouble()
            Poi(it.title, it.lat, it.lng, listOf(Fmt.distance(d), it.subtitle).filter { s -> s.isNotBlank() }.joinToString(" · "), d)
        }.sortedBy { it.distance }
    }

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 25_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            if (conn.responseCode != 200) error("A busca de lugares está ocupada. Tente de novo em instantes.")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

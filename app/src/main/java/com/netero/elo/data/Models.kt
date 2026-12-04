package com.netero.elo.data

import com.google.firebase.firestore.DocumentSnapshot

data class Circle(
    val id: String,
    val name: String,
    val code: String,
    val ownerId: String,
    val memberIds: List<String>
)

data class Member(
    val uid: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val accuracy: Double,
    val speed: Double,
    val battery: Int,
    val charging: Boolean,
    val status: String,
    val sharing: Boolean,
    val updatedAt: Long,
    val placeName: String,
    val photoV: Long = 0L
) {
    val hasLocation: Boolean get() = updatedAt > 0L && !(lat == 0.0 && lng == 0.0)
}

data class Place(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val radius: Double
)

data class CircleEvent(
    val id: String,
    val type: String,
    val uid: String,
    val name: String,
    val placeName: String,
    val lat: Double,
    val lng: Double,
    val createdAt: Long
) {
    companion object {
        const val ARRIVE = "ARRIVE"
        const val LEAVE = "LEAVE"
        const val SOS = "SOS"
    }

    fun text(): String = when (type) {
        ARRIVE -> "$name chegou em $placeName"
        LEAVE -> "$name saiu de $placeName"
        SOS -> "$name enviou um alerta de SOS"
        else -> name
    }
}

/** Um ponto do trajeto. acc = precisão do GPS em metros (0 = desconhecida). */
data class HistoryPoint(val lat: Double, val lng: Double, val t: Long, val acc: Double = 0.0)

// Conversões manuais (mais seguras que toObject com Kotlin)

private fun DocumentSnapshot.num(field: String): Double =
    (get(field) as? Number)?.toDouble() ?: 0.0

private fun DocumentSnapshot.long(field: String): Long =
    (get(field) as? Number)?.toLong() ?: 0L

fun DocumentSnapshot.toCircle(): Circle = Circle(
    id = id,
    name = getString("name") ?: "Círculo",
    code = getString("code") ?: "",
    ownerId = getString("ownerId") ?: "",
    memberIds = (get("memberIds") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
)

fun DocumentSnapshot.toMember(): Member = Member(
    uid = id,
    name = getString("name") ?: "Membro",
    lat = num("lat"),
    lng = num("lng"),
    accuracy = num("accuracy"),
    speed = num("speed"),
    battery = (get("battery") as? Number)?.toInt() ?: -1,
    charging = getBoolean("charging") ?: false,
    status = getString("status") ?: "",
    sharing = getBoolean("sharing") ?: true,
    updatedAt = long("updatedAt"),
    placeName = getString("placeName") ?: "",
    photoV = long("photoV")
)

fun DocumentSnapshot.toPlace(): Place = Place(
    id = id,
    name = getString("name") ?: "Lugar",
    lat = num("lat"),
    lng = num("lng"),
    radius = num("radius").takeIf { it > 0 } ?: 150.0
)

fun DocumentSnapshot.toEvent(): CircleEvent = CircleEvent(
    id = id,
    type = getString("type") ?: "",
    uid = getString("uid") ?: "",
    name = getString("name") ?: "Alguém",
    placeName = getString("placeName") ?: "",
    lat = num("lat"),
    lng = num("lng"),
    createdAt = long("createdAt")
)

/**
 * O histórico é gravado em lotes: cada documento tem uma lista "pts" com vários pontos.
 * Documentos antigos (um ponto só, com lat/lng) continuam funcionando.
 */
fun DocumentSnapshot.toHistoryPoints(): List<HistoryPoint> {
    val pts = get("pts") as? List<*>
    if (pts != null) {
        return pts.mapNotNull { item ->
            val m = item as? Map<*, *> ?: return@mapNotNull null
            val la = (m["la"] as? Number)?.toDouble() ?: return@mapNotNull null
            val lo = (m["lo"] as? Number)?.toDouble() ?: return@mapNotNull null
            HistoryPoint(
                lat = la,
                lng = lo,
                t = (m["t"] as? Number)?.toLong() ?: 0L,
                acc = (m["a"] as? Number)?.toDouble() ?: 0.0
            )
        }
    }
    return listOf(HistoryPoint(num("lat"), num("lng"), long("t"), num("acc")))
}

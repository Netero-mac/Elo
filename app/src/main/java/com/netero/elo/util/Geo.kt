package com.netero.elo.util

import android.content.Context
import android.location.Location
import android.os.BatteryManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Geo {
    fun distance(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
        val out = FloatArray(1)
        Location.distanceBetween(lat1, lng1, lat2, lng2, out)
        return out[0]
    }

    /** Status a partir da velocidade (m/s). */
    fun statusFor(loc: Location): String {
        val speed = if (loc.hasSpeed()) loc.speed else 0f
        return when {
            speed < 0.7f -> "Parado"
            speed < 2.8f -> "Andando"
            speed < 7f -> "Em movimento"
            else -> "Dirigindo"
        }
    }

    fun battery(ctx: Context): Pair<Int, Boolean> {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return (if (pct in 0..100) pct else -1) to bm.isCharging
    }
}

object Fmt {
    private val dayTime = SimpleDateFormat("dd/MM 'às' HH:mm", Locale("pt", "BR"))
    private val time = SimpleDateFormat("HH:mm", Locale("pt", "BR"))

    fun ago(ms: Long, now: Long = System.currentTimeMillis()): String {
        if (ms <= 0L) return "sem localização ainda"
        val diff = (now - ms).coerceAtLeast(0L)
        val min = diff / 60_000
        return when {
            min < 1 -> "agora"
            min < 60 -> "há $min min"
            min < 24 * 60 -> "há ${min / 60} h"
            else -> dayTime.format(Date(ms))
        }
    }

    fun time(ms: Long): String = time.format(Date(ms))

    fun distance(meters: Double): String =
        if (meters < 1000) "${meters.toInt()} m"
        else String.format(Locale("pt", "BR"), "%.1f km", meters / 1000)
}

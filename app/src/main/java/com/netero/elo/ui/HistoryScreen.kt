@file:OptIn(ExperimentalMaterial3Api::class)

package com.netero.elo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.netero.elo.data.HistoryPoint
import com.netero.elo.data.Repo
import com.netero.elo.util.Fmt
import com.netero.elo.util.Geo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun dayStart(offset: Int): Long {
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    c.add(Calendar.DAY_OF_YEAR, -offset)
    return c.timeInMillis
}

private fun dayRange(offset: Int): Pair<Long, Long> {
    val start = dayStart(offset)
    val end = Calendar.getInstance().apply {
        timeInMillis = start
        add(Calendar.DAY_OF_YEAR, 1)
    }.timeInMillis
    return start to end
}

private fun dayLabel(offset: Int): String = when (offset) {
    0 -> "Hoje"
    1 -> "Ontem"
    else -> SimpleDateFormat("EEE dd/MM", Locale("pt", "BR"))
        .format(Date(dayStart(offset)))
        .replaceFirstChar { it.uppercase() }
}

private fun totalDistance(points: List<HistoryPoint>): Double =
    points.zipWithNext { a, b -> Geo.distance(a.lat, a.lng, b.lat, b.lng).toDouble() }.sum()

@Composable
fun HistoryScreen(uid: String, name: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val map = rememberMapView()
    var dayOffset by rememberSaveable { mutableStateOf(0) }
    var points by remember { mutableStateOf<List<HistoryPoint>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uid, dayOffset) {
        points = null
        error = null
        val (from, to) = dayRange(dayOffset)
        points = try {
            Repo.history(uid, from, to)
        } catch (e: Exception) {
            error = Repo.friendlyError(e)
            emptyList()
        }
    }
    LaunchedEffect(points) {
        val p = points
        if (p != null) MapDraw.drawTrack(ctx, map, p, name)
    }

    val pts = points
    val summary = when {
        pts == null -> "Carregando…"
        pts.isEmpty() -> "Nenhum trajeto registrado nesse dia."
        else -> "${Fmt.distance(totalDistance(pts))} percorridos · " +
            "das ${Fmt.time(pts.first().t)} às ${Fmt.time(pts.last().t)}"
    }

    Scaffold(topBar = { BackTopBar("Trajeto de $name", onBack) }) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items((0..6).toList()) { d ->
                    FilterChip(
                        selected = dayOffset == d,
                        onClick = { dayOffset = d },
                        label = { Text(dayLabel(d)) }
                    )
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                MapBox(map, Modifier.fillMaxSize())
                if (pts == null) LoadingBox()
            }
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(summary, style = MaterialTheme.typography.bodyLarge)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text(
                        "O histórico guarda os últimos 7 dias.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

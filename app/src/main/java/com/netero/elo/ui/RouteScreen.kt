@file:OptIn(ExperimentalMaterial3Api::class)

package com.netero.elo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.netero.elo.util.ExternalMaps
import com.netero.elo.util.Fmt
import com.netero.elo.util.RouteResult
import com.netero.elo.util.Routing
import org.osmdroid.util.GeoPoint

/** Rota de onde você está até uma pessoa ou lugar. */
@Composable
fun RouteScreen(name: String, destLat: Double, destLng: Double, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val map = rememberMapView()
    val vivid = MapStyles.vivid(AppSettings.mapType, LocalDarkTheme.current)

    var onFoot by rememberSaveable { mutableStateOf(false) }
    var from by remember { mutableStateOf<GeoPoint?>(null) }
    var route by remember { mutableStateOf<RouteResult?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(onFoot) {
        loading = true
        error = null
        val here = currentLocation(ctx)
        if (here == null) {
            error = "Não consegui pegar sua localização agora."
            loading = false
            return@LaunchedEffect
        }
        from = GeoPoint(here.latitude, here.longitude)
        route = try {
            Routing.route(here.latitude, here.longitude, destLat, destLng, onFoot)
        } catch (_: Exception) {
            null
        }
        if (route == null) error = "Não deu para calcular a rota. Você ainda pode abrir no Google Maps."
        loading = false
    }

    LaunchedEffect(route, from, vivid) {
        MapDraw.drawRoute(ctx, map, route?.line ?: emptyList(), from, GeoPoint(destLat, destLng), name, vivid)
    }

    Scaffold(topBar = { BackTopBar("Rota até $name", onBack) }) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                MapBox(map, Modifier.fillMaxSize())
                MapCredits(Modifier.align(Alignment.BottomStart))
                MapTypeButton(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                )
                if (loading) LoadingBox()
            }
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !onFoot, onClick = { onFoot = false }, label = { Text("De carro") })
                        FilterChip(selected = onFoot, onClick = { onFoot = true }, label = { Text("A pé") })
                    }
                    val r = route
                    when {
                        loading -> Text("Calculando…", style = MaterialTheme.typography.bodyLarge)
                        r != null -> Text(
                            "${Routing.duration(r.seconds)} · ${Fmt.distance(r.meters)}",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Button(
                        onClick = { ExternalMaps.navigate(ctx, destLat, destLng, onFoot) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Icon(Icons.Filled.Navigation, contentDescription = null)
                        Text("  Navegar no Google Maps")
                    }
                    Text(
                        "A rota no Elo é para ter uma ideia do caminho. Para ir guiado, use o Google Maps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

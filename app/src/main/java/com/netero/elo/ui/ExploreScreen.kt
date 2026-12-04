@file:OptIn(ExperimentalMaterial3Api::class)

package com.netero.elo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocation
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netero.elo.data.Repo
import com.netero.elo.util.ExternalMaps
import com.netero.elo.util.PlaceSearch
import com.netero.elo.util.Poi
import com.netero.elo.util.PoiCategory
import kotlinx.coroutines.launch
import org.osmdroid.util.GeoPoint

/**
 * Guia de lugares perto de você: categorias (farmácia, mercado...) ou busca livre.
 * Cada resultado pode virar rota, abrir no Google Maps ou ser salvo como lugar do círculo.
 */
@Composable
fun ExploreScreen(
    onBack: () -> Unit,
    onRoute: (String, Double, Double) -> Unit,
    onSavePlace: (String, Double, Double) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val map = rememberMapView()
    val vivid = MapStyles.vivid(AppSettings.mapType, LocalDarkTheme.current)

    var query by rememberSaveable { mutableStateOf("") }
    var category by remember { mutableStateOf<PoiCategory?>(null) }
    var center by remember { mutableStateOf<GeoPoint?>(null) }
    var results by remember { mutableStateOf<List<Poi>>(emptyList()) }
    var selected by remember { mutableStateOf<Poi?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searched by remember { mutableStateOf(false) }

    // Começa centrado em você
    LaunchedEffect(Unit) {
        val here = currentLocation(ctx)
        if (here != null) {
            center = GeoPoint(here.latitude, here.longitude)
            MapDraw.focus(map, here.latitude, here.longitude, 15.0)
        }
    }

    LaunchedEffect(results, selected, vivid) {
        MapDraw.drawPois(ctx, map, results, selected, center, vivid)
    }

    fun searchCenter(): GeoPoint {
        val c = map.mapCenter
        return if (map.width > 0) GeoPoint(c.latitude, c.longitude) else center ?: GeoPoint(c.latitude, c.longitude)
    }

    fun doSearch(block: suspend (GeoPoint) -> List<Poi>) {
        focusManager.clearFocus()
        loading = true
        error = null
        selected = null
        scope.launch {
            try {
                val c = searchCenter()
                results = block(c)
                searched = true
                if (results.isNotEmpty()) {
                    MapDraw.fit(map, results.take(15).map { GeoPoint(it.lat, it.lng) } + c)
                }
            } catch (e: Exception) {
                error = Repo.friendlyError(e)
            } finally {
                loading = false
            }
        }
    }

    fun searchText() {
        val q = query.trim()
        if (q.length < 3) return
        category = null
        doSearch { c -> PlaceSearch.byText(q, c.latitude, c.longitude) }
    }

    fun searchCategory(cat: PoiCategory) {
        category = cat
        doSearch { c -> PlaceSearch.byCategory(cat, c.latitude, c.longitude) }
    }

    Scaffold(topBar = { BackTopBar("Explorar lugares", onBack) }) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Pizzaria, shopping, nome do lugar…") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Limpar")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { searchText() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(PoiCategory.entries.toList()) { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { searchCategory(cat) },
                        label = { Text(cat.label) }
                    )
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(250.dp)
            ) {
                MapBox(map, Modifier.fillMaxSize())
                MapCredits(Modifier.align(Alignment.BottomStart))
                MapTypeButton(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                )
                if (loading) LoadingBox()
            }

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
            }

            LazyColumn(Modifier.weight(1f)) {
                if (!searched && !loading) {
                    item {
                        Text(
                            "Escolha uma categoria ou digite o que procura. A busca é perto do centro do mapa.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                if (searched && results.isEmpty() && !loading) {
                    item {
                        Text(
                            "Nada encontrado no mapa aberto (OpenStreetMap) por aqui.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                items(results) { poi ->
                    PoiRow(
                        poi = poi,
                        selected = poi == selected,
                        onClick = {
                            selected = poi
                            MapDraw.focus(map, poi.lat, poi.lng, 17.0)
                        },
                        onRoute = { onRoute(poi.name, poi.lat, poi.lng) },
                        onOpenMaps = { ExternalMaps.show(ctx, poi.lat, poi.lng, poi.name) },
                        onSave = { onSavePlace(poi.name, poi.lat, poi.lng) }
                    )
                    HorizontalDivider()
                }
                if (searched || category != null) {
                    item {
                        TextButton(
                            onClick = {
                                val text = category?.googleQuery ?: query.trim()
                                if (text.isNotEmpty()) ExternalMaps.search(ctx, text)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp)
                        ) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Ver mais resultados no Google Maps")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PoiRow(
    poi: Poi,
    selected: Boolean,
    onClick: () -> Unit,
    onRoute: () -> Unit,
    onOpenMaps: () -> Unit,
    onSave: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                poi.name,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                poi.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onRoute) {
            Icon(Icons.Filled.Directions, contentDescription = "Rota", tint = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = onOpenMaps) {
            Icon(Icons.Filled.OpenInNew, contentDescription = "Abrir no Google Maps")
        }
        IconButton(onClick = onSave) {
            Icon(Icons.Filled.AddLocation, contentDescription = "Salvar como lugar")
        }
    }
}

@file:OptIn(ExperimentalMaterial3Api::class)

package com.netero.elo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netero.elo.data.Circle
import com.netero.elo.data.Place
import com.netero.elo.data.Repo
import com.netero.elo.util.GeoResult
import com.netero.elo.util.Geocode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.MapEventsOverlay

@Composable
fun PlacesScreen(
    circle: Circle,
    places: List<Place>,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Place) -> Unit
) {
    val scope = rememberCoroutineScope()
    var toDelete by remember { mutableStateOf<Place?>(null) }

    Scaffold(
        topBar = { BackTopBar("Lugares · ${circle.name}", onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text("Novo lugar") },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                onClick = onAdd
            )
        }
    ) { inner ->
        if (places.isEmpty()) {
            EmptyState(
                "Nenhum lugar ainda",
                "Cadastre Casa, Trabalho, Faculdade… e o círculo recebe um aviso quando alguém chega ou sai.",
                Modifier
                    .fillMaxSize()
                    .padding(inner)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                items(places, key = { it.id }) { p ->
                    ListItem(
                        headlineContent = { Text(p.name) },
                        supportingContent = { Text("Área de ${p.radius.toInt()} m · toque para editar") },
                        leadingContent = {
                            Icon(Icons.Filled.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        trailingContent = {
                            IconButton(onClick = { toDelete = p }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Apagar ${p.name}")
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { onEdit(p) }
                    )
                }
            }
        }
    }

    toDelete?.let { p ->
        ConfirmDialog(
            title = "Apagar ${p.name}?",
            text = "Ninguém do círculo vai mais receber avisos de chegada e saída desse lugar.",
            confirmLabel = "Apagar",
            onDismiss = { toDelete = null },
            onConfirm = {
                toDelete = null
                scope.launch {
                    try {
                        Repo.deletePlace(circle.id, p.id)
                    } catch (_: Exception) {
                    }
                }
            }
        )
    }
}

/**
 * Criar ou editar um lugar. O ponto exato é o centro da mira: arraste o mapa,
 * toque num ponto para ir até ele ou busque o endereço.
 */
@Composable
fun PlaceEditorScreen(
    circle: Circle,
    existing: Place?,
    startLat: Double,
    startLng: Double,
    startName: String,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val map = rememberMapView()
    val preview = remember(map) { MapDraw.previewCircle(map) }

    var name by rememberSaveable { mutableStateOf(existing?.name ?: startName) }
    var radius by rememberSaveable { mutableStateOf(existing?.radius ?: 100.0) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val currentRadius by rememberUpdatedState(radius)

    var query by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<GeoResult>>(emptyList()) }

    // Círculo laranja acompanha o centro; tocar no mapa leva a mira até o ponto tocado
    DisposableEffect(map) {
        map.overlays.add(preview)
        val taps = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                if (p != null) map.controller.animateTo(p)
                return true
            }

            override fun longPressHelper(p: GeoPoint?): Boolean = false
        })
        map.overlays.add(taps)
        val listener = object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                MapDraw.updatePreview(map, preview, currentRadius)
                return false
            }

            override fun onZoom(event: ZoomEvent?): Boolean {
                MapDraw.updatePreview(map, preview, currentRadius)
                return false
            }
        }
        map.addMapListener(listener)
        onDispose {
            map.removeMapListener(listener)
            map.overlays.remove(taps)
        }
    }
    LaunchedEffect(radius) { MapDraw.updatePreview(map, preview, radius) }
    LaunchedEffect(Unit) {
        when {
            existing != null -> MapDraw.focus(map, existing.lat, existing.lng, 18.5)
            startLat != 0.0 || startLng != 0.0 -> MapDraw.focus(map, startLat, startLng, 18.5)
            else -> currentLocation(ctx)?.let { MapDraw.focus(map, it.latitude, it.longitude, 18.0) }
        }
        delay(900)
        MapDraw.updatePreview(map, preview, currentRadius)
    }

    fun search() {
        val q = query.trim()
        if (q.length < 3) return
        focusManager.clearFocus()
        searching = true
        error = null
        scope.launch {
            try {
                val box = map.boundingBox
                results = Geocode.search(q, doubleArrayOf(box.lonWest, box.latNorth, box.lonEast, box.latSouth))
                if (results.isEmpty()) error = "Nenhum endereço encontrado. Tente com o nome da cidade."
            } catch (e: Exception) {
                error = Repo.friendlyError(e)
            } finally {
                searching = false
            }
        }
    }

    fun save() {
        val n = name.trim()
        if (n.isEmpty()) {
            error = "Dê um nome ao lugar."
            return
        }
        val center = map.mapCenter
        error = null
        saving = true
        scope.launch {
            try {
                if (existing != null) {
                    Repo.updatePlace(circle.id, existing.id, n, center.latitude, center.longitude, radius)
                } else {
                    Repo.addPlace(circle.id, n, center.latitude, center.longitude, radius)
                }
                onBack()
            } catch (e: Exception) {
                error = Repo.friendlyError(e)
            } finally {
                saving = false
            }
        }
    }

    Scaffold(
        topBar = { BackTopBar(if (existing != null) "Editar lugar" else "Novo lugar · ${circle.name}", onBack) }
    ) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .imePadding()
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                MapBox(map, Modifier.fillMaxSize())
                MapCredits(Modifier.align(Alignment.BottomStart))

                // Mira: o ponto do meio é exatamente onde o lugar fica
                Icon(
                    Icons.Filled.LocationOn,
                    contentDescription = null,
                    tint = Coral,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = (-22).dp)
                        .size(40.dp)
                )
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(10.dp)
                        .background(Coral, CircleShape)
                        .border(2.dp, Color.White, CircleShape)
                )

                // Busca de endereço
                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        shadowElevation = 3.dp,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Buscar endereço ou lugar") },
                            singleLine = true,
                            leadingIcon = {
                                if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Filled.Search, contentDescription = null)
                            },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = ""; results = emptyList() }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Limpar")
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { search() }),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (results.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            shadowElevation = 3.dp,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            LazyColumn(Modifier.heightIn(max = 240.dp)) {
                                items(results) { r ->
                                    ListItem(
                                        headlineContent = { Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        supportingContent = {
                                            if (r.subtitle.isNotBlank()) Text(r.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                        modifier = Modifier.clickable {
                                            results = emptyList()
                                            MapDraw.focus(map, r.lat, r.lng, 18.5)
                                        }
                                    )
                                    HorizontalDivider()
                                }
                            }
                        }
                    }
                }

                Column(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MapTypeButton()
                    SmallFloatingActionButton(
                        onClick = {
                            scope.launch {
                                val here = currentLocation(ctx)
                                if (here != null) MapDraw.focus(map, here.latitude, here.longitude, 18.5)
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        Icon(Icons.Filled.MyLocation, contentDescription = "Minha localização")
                    }
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Arraste o mapa ou toque num ponto. Use o satélite para acertar a casa.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(30) },
                    label = { Text("Nome (ex.: Casa, Faculdade)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Tamanho da área", style = MaterialTheme.typography.labelLarge)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf(50.0, 100.0, 150.0, 250.0, 500.0).forEach { r ->
                        FilterChip(
                            selected = radius == r,
                            onClick = { radius = r },
                            label = { Text("${r.toInt()} m") }
                        )
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = { save() },
                    enabled = !saving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) { Text(if (saving) "Salvando…" else if (existing != null) "Salvar alterações" else "Salvar lugar") }
            }
        }
    }
}

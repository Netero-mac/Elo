@file:OptIn(ExperimentalMaterial3Api::class)

package com.netero.elo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.netero.elo.data.Circle
import com.netero.elo.data.Place
import com.netero.elo.data.Repo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent

@Composable
fun PlacesScreen(circle: Circle, places: List<Place>, onBack: () -> Unit, onAdd: () -> Unit) {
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
                        supportingContent = { Text("Área de ${p.radius.toInt()} m ao redor") },
                        leadingContent = {
                            Icon(Icons.Filled.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        trailingContent = {
                            IconButton(onClick = { toDelete = p }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Apagar ${p.name}")
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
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

@Composable
fun AddPlaceScreen(circle: Circle, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val map = rememberMapView()
    val preview = remember(map) { MapDraw.previewCircle(map) }

    var name by rememberSaveable { mutableStateOf("") }
    var radius by rememberSaveable { mutableStateOf(150.0) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val currentRadius by rememberUpdatedState(radius)

    // Círculo laranja que acompanha o centro do mapa
    DisposableEffect(map) {
        map.overlays.add(preview)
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
        onDispose { map.removeMapListener(listener) }
    }
    LaunchedEffect(radius) { MapDraw.updatePreview(map, preview, radius) }
    LaunchedEffect(Unit) {
        val here = currentLocation(ctx)
        if (here != null) {
            MapDraw.focus(map, here.latitude, here.longitude, 17.0)
            delay(900)
            MapDraw.updatePreview(map, preview, currentRadius)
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
                Repo.addPlace(circle.id, n, center.latitude, center.longitude, radius)
                onBack()
            } catch (e: Exception) {
                error = Repo.friendlyError(e)
            } finally {
                saving = false
            }
        }
    }

    Scaffold(topBar = { BackTopBar("Novo lugar · ${circle.name}", onBack) }) { inner ->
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
                Icon(
                    Icons.Filled.LocationOn,
                    contentDescription = null,
                    tint = Coral,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = (-20).dp)
                        .size(40.dp)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(12.dp)
                ) {
                    Text(
                        "Arraste o mapa até o pino ficar no lugar",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            val here = currentLocation(ctx)
                            if (here != null) MapDraw.focus(map, here.latitude, here.longitude, 17.0)
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                ) {
                    Icon(Icons.Filled.MyLocation, contentDescription = "Minha localização")
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(30) },
                    label = { Text("Nome (ex.: Casa, Faculdade)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Tamanho da área", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(100.0, 150.0, 250.0, 500.0).forEach { r ->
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
                ) { Text(if (saving) "Salvando…" else "Salvar lugar") }
            }
        }
    }
}

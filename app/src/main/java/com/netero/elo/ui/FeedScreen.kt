@file:OptIn(ExperimentalMaterial3Api::class)

package com.netero.elo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.netero.elo.data.Circle
import com.netero.elo.data.CircleEvent
import com.netero.elo.data.Repo
import com.netero.elo.data.toEvent
import com.netero.elo.util.Fmt

/** Lista de chegadas, saídas e SOS do círculo. */
@Composable
fun FeedScreen(circle: Circle, onBack: () -> Unit, onOpen: (FocusTarget) -> Unit) {
    val events = rememberLive(circle.id, { Repo.eventsQuery(circle.id) }) { it.toEvent() }

    Scaffold(topBar = { BackTopBar("Atividade · ${circle.name}", onBack) }) { inner ->
        val mod = Modifier
            .fillMaxSize()
            .padding(inner)
        when (events) {
            Load.Loading -> LoadingBox(mod)
            is Load.Fail -> EmptyState("Não deu para carregar", events.message, mod)
            is Load.Ok -> {
                if (events.data.isEmpty()) {
                    EmptyState(
                        "Nada por aqui ainda",
                        "Chegadas, saídas e alertas de SOS do círculo aparecem aqui.",
                        mod
                    )
                } else {
                    LazyColumn(mod) {
                        items(events.data, key = { it.id }) { ev ->
                            EventRow(ev) { onOpen(FocusTarget(ev.uid, ev.lat, ev.lng)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventRow(ev: CircleEvent, onClick: () -> Unit) {
    val (icon, tint) = when (ev.type) {
        CircleEvent.SOS -> Icons.Filled.Warning to SosRed
        CircleEvent.ARRIVE -> Icons.Filled.LocationOn to Teal
        else -> Icons.Filled.LocationOff to Coral
    }
    ListItem(
        headlineContent = {
            Text(
                ev.text(),
                fontWeight = if (ev.type == CircleEvent.SOS) FontWeight.Bold else FontWeight.Normal
            )
        },
        supportingContent = { Text(Fmt.ago(ev.createdAt)) },
        leadingContent = { Icon(icon, contentDescription = null, tint = tint) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick)
    )
}

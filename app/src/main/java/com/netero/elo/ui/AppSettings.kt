package com.netero.elo.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netero.elo.util.Prefs

enum class ThemeMode(val label: String) {
    SYSTEM("Automático"),
    LIGHT("Claro"),
    DARK("Escuro")
}

enum class MapType(val label: String) {
    STANDARD("Padrão"),
    SATELLITE("Satélite")
}

/** Ajustes do app que as telas observam (tema e tipo de mapa). */
object AppSettings {
    var theme by mutableStateOf(ThemeMode.SYSTEM)
        private set
    var mapType by mutableStateOf(MapType.STANDARD)
        private set

    fun load(ctx: Context) {
        theme = ThemeMode.entries.firstOrNull { it.name == Prefs.theme(ctx) } ?: ThemeMode.SYSTEM
        mapType = MapType.entries.firstOrNull { it.name == Prefs.mapType(ctx) } ?: MapType.STANDARD
    }

    fun updateTheme(ctx: Context, value: ThemeMode) {
        theme = value
        Prefs.setTheme(ctx, value.name)
    }

    fun updateMapType(ctx: Context, value: MapType) {
        mapType = value
        Prefs.setMapType(ctx, value.name)
    }

    fun toggleMapType(ctx: Context) {
        updateMapType(ctx, if (mapType == MapType.STANDARD) MapType.SATELLITE else MapType.STANDARD)
    }
}

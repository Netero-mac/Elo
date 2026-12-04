package com.netero.elo.ui

import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Satellite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.TilesOverlay

/**
 * Fontes de mapa:
 *  - Padrão claro: OpenStreetMap
 *  - Padrão escuro: CARTO Dark Matter (dados do OpenStreetMap)
 *  - Satélite: Esri World Imagery, com nomes de ruas e lugares por cima
 */
object MapStyles {

    /** Esri usa a ordem z/y/x na URL. */
    private class EsriSource(name: String, path: String, maxZoom: Int) : OnlineTileSourceBase(
        name, 0, maxZoom, 256, "",
        arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/$path/MapServer/tile/"),
        "© Esri"
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String =
            baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" +
                MapTileIndex.getY(pMapTileIndex) + "/" + MapTileIndex.getX(pMapTileIndex)
    }

    private val satellite: ITileSource = EsriSource("EsriImagery", "World_Imagery", 19)
    private val roads: ITileSource = EsriSource("EsriRoads", "Reference/World_Transportation", 19)
    private val places: ITileSource = EsriSource("EsriPlaces", "Reference/World_Boundaries_and_Places", 19)

    private val dark: ITileSource = XYTileSource(
        "CartoDark", 0, 20, 256, ".png",
        arrayOf(
            "https://a.basemaps.cartocdn.com/dark_all/",
            "https://b.basemaps.cartocdn.com/dark_all/",
            "https://c.basemaps.cartocdn.com/dark_all/"
        ),
        "© OpenStreetMap © CARTO"
    )

    private fun labels(ctx: Context, source: ITileSource): TilesOverlay {
        val provider = MapTileProviderBasic(ctx.applicationContext, source)
        return TilesOverlay(provider, ctx.applicationContext).apply {
            setLoadingBackgroundColor(android.graphics.Color.TRANSPARENT)
            setLoadingLineColor(android.graphics.Color.TRANSPARENT)
        }
    }

    fun apply(ctx: Context, map: MapView, type: MapType, darkTheme: Boolean) {
        // tira as camadas de nomes antigas
        val old = map.overlays.filterIsInstance<TilesOverlay>()
        old.forEach { it.onDetach(map) }
        map.overlays.removeAll(old)

        when (type) {
            MapType.STANDARD -> map.setTileSource(if (darkTheme) dark else TileSourceFactory.MAPNIK)
            MapType.SATELLITE -> {
                map.setTileSource(satellite)
                map.overlays.add(0, labels(ctx, places))
                map.overlays.add(0, labels(ctx, roads))
            }
        }
        val tiles = map.overlayManager.tilesOverlay
        if (darkTheme || type == MapType.SATELLITE) {
            tiles.setLoadingBackgroundColor(0xFF1B201E.toInt())
            tiles.setLoadingLineColor(0xFF2C3230.toInt())
        } else {
            tiles.setLoadingBackgroundColor(0xFFF2EFE9.toInt())
            tiles.setLoadingLineColor(0xFFE4DED5.toInt())
        }
        map.invalidate()
    }

    /** Cores mais claras/fortes para aparecer sobre mapa escuro ou satélite. */
    fun vivid(type: MapType, darkTheme: Boolean): Boolean = darkTheme || type == MapType.SATELLITE

    fun credits(type: MapType, darkTheme: Boolean): String = when {
        type == MapType.SATELLITE -> "Imagens © Esri · © OpenStreetMap"
        darkTheme -> "© OpenStreetMap © CARTO"
        else -> "© OpenStreetMap"
    }
}

/** Créditos do mapa (pedidos pelo OpenStreetMap, CARTO e Esri). */
@Composable
fun MapCredits(modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
        shape = RoundedCornerShape(6.dp),
        modifier = modifier.padding(6.dp)
    ) {
        Text(
            MapStyles.credits(AppSettings.mapType, LocalDarkTheme.current),
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/** Botão que alterna entre mapa padrão e satélite. */
@Composable
fun MapTypeButton(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val satellite = AppSettings.mapType == MapType.SATELLITE
    SmallFloatingActionButton(
        onClick = { AppSettings.toggleMapType(ctx) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier
    ) {
        Icon(
            if (satellite) Icons.Filled.Map else Icons.Filled.Satellite,
            contentDescription = if (satellite) "Ver mapa padrão" else "Ver satélite"
        )
    }
}

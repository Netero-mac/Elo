package com.netero.elo.ui

import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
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
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.TilesOverlay

/**
 * Fontes de mapa:
 *  - Padrão: OpenStreetMap (no modo escuro, com filtro de cores noturno)
 *  - Satélite: Esri World Imagery, com nomes de ruas e lugares por cima
 */
object MapStyles {

    /** Esri usa a ordem z/y/x na URL. */
    private class EsriSource(name: String, path: String, maxZoom: Int, private val query: String = "") :
        OnlineTileSourceBase(
            name, 0, maxZoom, 256, "",
            arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/$path/MapServer/tile/"),
            "© Esri"
        ) {
        override fun getTileURLString(pMapTileIndex: Long): String =
            baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" +
                MapTileIndex.getY(pMapTileIndex) + "/" + MapTileIndex.getX(pMapTileIndex) + query
    }

    // blankTile=false: onde não há foto nesse zoom, a Esri responde "não existe" em vez da imagem
    // "Map data not yet available"; aí o mapa amplia a foto do zoom de cima.
    // (nome novo para não reaproveitar do cache as imagens "not available" já baixadas)
    private val satellite: ITileSource = EsriSource("EsriImagery2", "World_Imagery", 19, "?blankTile=false")
    private val roads: ITileSource = EsriSource("EsriRoads", "Reference/World_Transportation", 19)
    private val places: ITileSource = EsriSource("EsriPlaces", "Reference/World_Boundaries_and_Places", 19)

    /**
     * Mapa escuro sem precisar de chave: o próprio OpenStreetMap com as cores invertidas
     * e o matiz girado 180° (a água continua azulada e o verde continua verde), um pouco mais apagado.
     */
    private val nightFilter: ColorMatrixColorFilter by lazy {
        val invert = ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val hue180 = ColorMatrix(
            floatArrayOf(
                -0.574f, 1.430f, 0.144f, 0f, 0f,
                0.426f, 0.430f, 0.144f, 0f, 0f,
                0.426f, 1.430f, -0.856f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val soften = ColorMatrix().apply { setSaturation(0.7f) }
        val dim = ColorMatrix(
            floatArrayOf(
                0.88f, 0f, 0f, 0f, 10f,
                0f, 0.90f, 0f, 0f, 12f,
                0f, 0f, 0.94f, 0f, 14f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        invert.postConcat(hue180)
        invert.postConcat(soften)
        invert.postConcat(dim)
        ColorMatrixColorFilter(invert)
    }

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

        val tiles = map.overlayManager.tilesOverlay
        when (type) {
            MapType.STANDARD -> {
                map.setTileSource(TileSourceFactory.MAPNIK)
                tiles.setColorFilter(if (darkTheme) nightFilter else null)
                // no modo escuro o filtro também inverte o fundo de "carregando"
                tiles.setLoadingBackgroundColor(0xFFF2EFE9.toInt())
                tiles.setLoadingLineColor(0xFFE4DED5.toInt())
            }
            MapType.SATELLITE -> {
                map.setTileSource(satellite)
                tiles.setColorFilter(null)
                tiles.setLoadingBackgroundColor(0xFF1B201E.toInt())
                tiles.setLoadingLineColor(0xFF2C3230.toInt())
                map.overlays.add(0, labels(ctx, places))
                map.overlays.add(0, labels(ctx, roads))
            }
        }
        map.invalidate()
    }

    /** Cores mais claras/fortes para aparecer sobre mapa escuro ou satélite. */
    fun vivid(type: MapType, darkTheme: Boolean): Boolean = darkTheme || type == MapType.SATELLITE

    fun credits(type: MapType, darkTheme: Boolean): String = when {
        type == MapType.SATELLITE -> "Imagens © Esri · © OpenStreetMap"
        else -> "© OpenStreetMap"
    }
}

/** Créditos do mapa (pedidos pelo OpenStreetMap e pela Esri). */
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

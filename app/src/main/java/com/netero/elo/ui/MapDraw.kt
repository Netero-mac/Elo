package com.netero.elo.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.location.Location
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.netero.elo.data.HistoryPoint
import com.netero.elo.data.Member
import com.netero.elo.data.Place
import com.netero.elo.util.Fmt
import com.netero.elo.util.Perms
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline

/** Cria um MapView (OpenStreetMap) que acompanha o ciclo de vida da tela. */
@Composable
fun rememberMapView(): MapView {
    val ctx = LocalContext.current
    val map = remember {
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            setTilesScaledToDpi(true)
            setMinZoomLevel(3.0)
            controller.setZoom(4.5)
            controller.setCenter(GeoPoint(-15.78, -47.93)) // Brasil, até achar alguém
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, map) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            map.onDetach()
        }
    }
    return map
}

@Composable
fun MapBox(map: MapView, modifier: Modifier = Modifier) {
    AndroidView(factory = { map }, modifier = modifier)
}

/** Pega a localização atual do aparelho (ou a última conhecida). */
@SuppressLint("MissingPermission")
suspend fun currentLocation(ctx: Context): Location? {
    if (!Perms.hasLocation(ctx)) return null
    val fused = LocationServices.getFusedLocationProviderClient(ctx)
    return try {
        withTimeoutOrNull(8_000L) {
            fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
        } ?: fused.lastLocation.await()
    } catch (e: Exception) {
        null
    }
}

object MapDraw {
    private val palette = intArrayOf(
        0xFF1F5F5B.toInt(), 0xFFE86A4A.toInt(), 0xFF3C6E9E.toInt(),
        0xFF8A5A9E.toInt(), 0xFFB5892E.toInt(), 0xFF4E8A4A.toInt()
    )

    fun colorFor(uid: String): Int = palette[(uid.hashCode() and 0x7fffffff) % palette.size]

    private fun dp(ctx: Context, v: Float) = v * ctx.resources.displayMetrics.density

    /** Bolinha com a inicial da pessoa, usada como marcador no mapa. */
    fun avatar(ctx: Context, name: String, color: Int, faded: Boolean): Drawable {
        val size = dp(ctx, 46f).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val c = size / 2f
        p.color = 0x33000000
        canvas.drawCircle(c, c + dp(ctx, 1.5f), c - dp(ctx, 1f), p)
        p.color = android.graphics.Color.WHITE
        canvas.drawCircle(c, c, c - dp(ctx, 2f), p)
        p.color = color
        p.alpha = if (faded) 110 else 255
        canvas.drawCircle(c, c, c - dp(ctx, 5f), p)
        p.alpha = 255
        p.color = android.graphics.Color.WHITE
        p.textSize = dp(ctx, 18f)
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText(initialOf(name), c, c - (p.descent() + p.ascent()) / 2f, p)
        return BitmapDrawable(ctx.resources, bmp)
    }

    private fun dot(ctx: Context, color: Int): Drawable {
        val size = dp(ctx, 18f).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val c = size / 2f
        p.color = android.graphics.Color.WHITE
        canvas.drawCircle(c, c, c, p)
        p.color = color
        canvas.drawCircle(c, c, c - dp(ctx, 3f), p)
        return BitmapDrawable(ctx.resources, bmp)
    }

    private fun placeOverlay(map: MapView, place: Place): Polygon =
        Polygon(map).apply {
            setPoints(Polygon.pointsAsCircle(GeoPoint(place.lat, place.lng), place.radius))
            fillPaint.color = 0x2A1F5F5B
            outlinePaint.color = 0xCC1F5F5B.toInt()
            outlinePaint.strokeWidth = dp(map.context, 2f)
            title = place.name
        }

    /** Desenha os lugares e as pessoas do círculo. */
    fun drawCircle(ctx: Context, map: MapView, members: List<Member>, places: List<Place>) {
        map.overlays.clear()
        places.forEach { map.overlays.add(placeOverlay(map, it)) }
        members.filter { it.hasLocation }.forEach { m ->
            map.overlays.add(
                Marker(map).apply {
                    position = GeoPoint(m.lat, m.lng)
                    icon = avatar(ctx, m.name, colorFor(m.uid), isStale(m))
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    title = m.name
                    snippet = memberLine(m)
                }
            )
        }
        map.invalidate()
    }

    /** Desenha o trajeto de um dia. */
    fun drawTrack(ctx: Context, map: MapView, points: List<HistoryPoint>, name: String) {
        map.overlays.clear()
        if (points.isNotEmpty()) {
            val geo = points.map { GeoPoint(it.lat, it.lng) }
            if (geo.size > 1) {
                map.overlays.add(
                    Polyline(map).apply {
                        setPoints(geo)
                        outlinePaint.color = 0xFF1F5F5B.toInt()
                        outlinePaint.strokeWidth = dp(ctx, 4f)
                        outlinePaint.strokeCap = Paint.Cap.ROUND
                        outlinePaint.strokeJoin = Paint.Join.ROUND
                        title = "Trajeto de $name"
                    }
                )
            }
            map.overlays.add(
                Marker(map).apply {
                    position = geo.first()
                    icon = dot(ctx, 0xFF1F5F5B.toInt())
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    title = "Início · ${Fmt.time(points.first().t)}"
                }
            )
            if (geo.size > 1) {
                map.overlays.add(
                    Marker(map).apply {
                        position = geo.last()
                        icon = dot(ctx, 0xFFE86A4A.toInt())
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        title = "Último ponto · ${Fmt.time(points.last().t)}"
                    }
                )
            }
            fit(map, geo)
        }
        map.invalidate()
    }

    /** Círculo de prévia usado na tela de novo lugar. */
    fun previewCircle(map: MapView): Polygon =
        Polygon(map).apply {
            fillPaint.color = 0x33E86A4A
            outlinePaint.color = 0xFFE86A4A.toInt()
            outlinePaint.strokeWidth = dp(map.context, 2f)
            title = "Área do lugar"
        }

    fun updatePreview(map: MapView, preview: Polygon, radius: Double) {
        val center = map.mapCenter
        preview.setPoints(Polygon.pointsAsCircle(GeoPoint(center.latitude, center.longitude), radius))
        map.invalidate()
    }

    /** Enquadra todos os pontos na tela. */
    fun fit(map: MapView, points: List<GeoPoint>) {
        if (points.isEmpty()) return
        val doFit: () -> Unit = {
            if (points.size == 1) {
                map.controller.setZoom(16.0)
                map.controller.setCenter(points[0])
            } else {
                val box = BoundingBox.fromGeoPoints(points)
                if (box.latitudeSpan < 0.002 && box.longitudeSpan < 0.002) {
                    map.controller.setZoom(16.5)
                    map.controller.setCenter(box.centerWithDateLine)
                } else {
                    map.zoomToBoundingBox(box, false, dp(map.context, 64f).toInt())
                    if (map.zoomLevelDouble > 17.0) map.controller.setZoom(17.0)
                }
            }
        }
        if (map.width > 0 && map.height > 0) doFit()
        else map.addOnFirstLayoutListener { _, _, _, _, _ -> doFit() }
    }

    fun focus(map: MapView, lat: Double, lng: Double, zoom: Double = 16.5) {
        val target = GeoPoint(lat, lng)
        val go: () -> Unit = {
            map.controller.setZoom(zoom)
            map.controller.animateTo(target)
        }
        if (map.width > 0 && map.height > 0) go()
        else map.addOnFirstLayoutListener { _, _, _, _, _ -> go() }
    }
}

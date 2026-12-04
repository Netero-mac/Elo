package com.netero.elo.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.location.Location
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.netero.elo.util.Poi
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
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
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            setTilesScaledToDpi(true)
            setMinZoomLevel(3.0)
            controller.setZoom(4.5)
            controller.setCenter(GeoPoint(-15.78, -47.93)) // Brasil, até achar alguém
        }
    }
    val dark = LocalDarkTheme.current
    val type = AppSettings.mapType
    LaunchedEffect(map, type, dark) { MapStyles.apply(ctx, map, type, dark) }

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
    fun avatar(ctx: Context, name: String, color: Int, faded: Boolean, photo: Bitmap? = null): Drawable {
        val size = dp(ctx, 46f).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val c = size / 2f
        p.color = 0x33000000
        canvas.drawCircle(c, c + dp(ctx, 1.5f), c - dp(ctx, 1f), p)
        p.color = android.graphics.Color.WHITE
        canvas.drawCircle(c, c, c - dp(ctx, 2f), p)
        val r = c - dp(ctx, 5f)
        if (photo != null) {
            canvas.save()
            canvas.clipPath(Path().apply { addCircle(c, c, r, Path.Direction.CW) })
            p.alpha = if (faded) 130 else 255
            canvas.drawBitmap(photo, null, RectF(c - r, c - r, c + r, c + r), p)
            canvas.restore()
            p.alpha = 255
        } else {
            p.color = color
            p.alpha = if (faded) 110 else 255
            canvas.drawCircle(c, c, r, p)
            p.alpha = 255
            p.color = android.graphics.Color.WHITE
            p.textSize = dp(ctx, 18f)
            p.textAlign = Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText(initialOf(name), c, c - (p.descent() + p.ascent()) / 2f, p)
        }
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

    private fun placeOverlay(map: MapView, place: Place, vivid: Boolean): Polygon =
        Polygon(map).apply {
            setPoints(Polygon.pointsAsCircle(GeoPoint(place.lat, place.lng), place.radius))
            fillPaint.color = if (vivid) 0x337FCBC2 else 0x2A1F5F5B
            outlinePaint.color = if (vivid) 0xEE7FCBC2.toInt() else 0xCC1F5F5B.toInt()
            outlinePaint.strokeWidth = dp(map.context, 2f)
            title = place.name
        }

    /** Remove só marcadores/lugares/trajetos (mantém as camadas do mapa e toques). */
    private fun clearDrawings(map: MapView) {
        val ours = map.overlays.filter { it is Marker || it is Polygon || it is Polyline }
        map.overlays.removeAll(ours)
    }

    /** Desenha os lugares e as pessoas do círculo. */
    fun drawCircle(
        ctx: Context,
        map: MapView,
        members: List<Member>,
        places: List<Place>,
        photos: Map<String, Bitmap>,
        vivid: Boolean,
        onMemberClick: (String) -> Unit
    ) {
        clearDrawings(map)
        places.forEach { map.overlays.add(placeOverlay(map, it, vivid)) }
        members.filter { it.hasLocation }.forEach { m ->
            map.overlays.add(
                Marker(map).apply {
                    position = GeoPoint(m.lat, m.lng)
                    icon = avatar(ctx, m.name, colorFor(m.uid), isStale(m), photos[m.uid])
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    title = m.name
                    snippet = memberLine(m)
                    setOnMarkerClickListener { _, _ ->
                        onMemberClick(m.uid)
                        true
                    }
                }
            )
        }
        map.invalidate()
    }

    /** Desenha o trajeto de um dia (cada viagem é uma linha). */
    fun drawTrack(
        ctx: Context,
        map: MapView,
        lines: List<List<GeoPoint>>,
        start: HistoryPoint?,
        end: HistoryPoint?,
        name: String,
        vivid: Boolean,
        fitToTrack: Boolean
    ) {
        clearDrawings(map)
        val lineColor = if (vivid) 0xFFFFC857.toInt() else 0xFF1F5F5B.toInt()
        for (line in lines) {
            if (line.size < 2) continue
            // contorno escuro por baixo, para a linha aparecer em qualquer fundo
            map.overlays.add(
                Polyline(map).apply {
                    setPoints(line)
                    outlinePaint.color = 0x66000000
                    outlinePaint.strokeWidth = dp(ctx, 7f)
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                    title = "Trajeto de $name"
                }
            )
            map.overlays.add(
                Polyline(map).apply {
                    setPoints(line)
                    outlinePaint.color = lineColor
                    outlinePaint.strokeWidth = dp(ctx, 4.5f)
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                    title = "Trajeto de $name"
                }
            )
        }
        if (start != null) {
            map.overlays.add(
                Marker(map).apply {
                    position = GeoPoint(start.lat, start.lng)
                    icon = dot(ctx, 0xFF1F5F5B.toInt())
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    title = "Início · ${Fmt.time(start.t)}"
                }
            )
        }
        if (end != null && end != start) {
            map.overlays.add(
                Marker(map).apply {
                    position = GeoPoint(end.lat, end.lng)
                    icon = dot(ctx, 0xFFE86A4A.toInt())
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    title = "Último ponto · ${Fmt.time(end.t)}"
                }
            )
        }
        if (fitToTrack) {
            val all = lines.flatten()
            if (all.isNotEmpty()) fit(map, all)
        }
        map.invalidate()
    }

    /** Pino colorido (destino da rota, resultados de busca). */
    private fun pin(ctx: Context, color: Int, big: Boolean): Drawable {
        val w = dp(ctx, if (big) 30f else 22f).toInt()
        val h = (w * 1.3f).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = w / 2f
        val path = Path().apply {
            addCircle(r, r, r - 1f, Path.Direction.CW)
            moveTo(r * 0.35f, r * 1.55f)
            lineTo(r, h.toFloat())
            lineTo(r * 1.65f, r * 1.55f)
            close()
        }
        p.color = color
        canvas.drawPath(path, p)
        p.color = android.graphics.Color.WHITE
        canvas.drawCircle(r, r, r * 0.38f, p)
        return BitmapDrawable(ctx.resources, bmp)
    }

    /** Rota: linha do caminho, você (ponto) e o destino (pino). */
    fun drawRoute(
        ctx: Context,
        map: MapView,
        line: List<GeoPoint>,
        from: GeoPoint?,
        to: GeoPoint,
        name: String,
        vivid: Boolean
    ) {
        clearDrawings(map)
        if (line.size >= 2) {
            map.overlays.add(
                Polyline(map).apply {
                    setPoints(line)
                    outlinePaint.color = 0x66000000
                    outlinePaint.strokeWidth = dp(ctx, 8f)
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                    title = "Rota até $name"
                }
            )
            map.overlays.add(
                Polyline(map).apply {
                    setPoints(line)
                    outlinePaint.color = if (vivid) 0xFF6FB8FF.toInt() else 0xFF2D6CDF.toInt()
                    outlinePaint.strokeWidth = dp(ctx, 5f)
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                    title = "Rota até $name"
                }
            )
        }
        if (from != null) {
            map.overlays.add(
                Marker(map).apply {
                    position = from
                    icon = dot(ctx, 0xFF2D6CDF.toInt())
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    title = "Você"
                }
            )
        }
        map.overlays.add(
            Marker(map).apply {
                position = to
                icon = pin(ctx, 0xFFE86A4A.toInt(), big = true)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = name
            }
        )
        val all = if (line.size >= 2) line else listOfNotNull(from, to)
        fit(map, all)
        map.invalidate()
    }

    /** Resultados do guia de lugares. */
    fun drawPois(
        ctx: Context,
        map: MapView,
        pois: List<Poi>,
        selected: Poi?,
        me: GeoPoint?,
        vivid: Boolean
    ) {
        clearDrawings(map)
        if (me != null) {
            map.overlays.add(
                Marker(map).apply {
                    position = me
                    icon = dot(ctx, 0xFF2D6CDF.toInt())
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    title = "Você"
                }
            )
        }
        val normal = if (vivid) 0xFF7FCBC2.toInt() else 0xFF1F5F5B.toInt()
        // o selecionado vai por último para ficar por cima
        for (poi in pois.sortedBy { it == selected }) {
            val isSelected = poi == selected
            map.overlays.add(
                Marker(map).apply {
                    position = GeoPoint(poi.lat, poi.lng)
                    icon = pin(ctx, if (isSelected) 0xFFE86A4A.toInt() else normal, big = isSelected)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    title = poi.name
                    snippet = poi.detail
                }
            )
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

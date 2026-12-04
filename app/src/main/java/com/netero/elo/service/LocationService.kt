package com.netero.elo.service

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.ListenerRegistration
import com.netero.elo.data.CircleEvent
import com.netero.elo.data.HistoryPoint
import com.netero.elo.data.Place
import com.netero.elo.data.Repo
import com.netero.elo.data.toCircle
import com.netero.elo.data.toEvent
import com.netero.elo.data.toPlace
import com.netero.elo.util.Geo
import com.netero.elo.util.Notifications
import com.netero.elo.util.Perms
import com.netero.elo.util.Prefs

/**
 * Serviço em primeiro plano (com aviso fixo na barra de notificações):
 *  - envia sua localização, bateria e status para os círculos;
 *  - detecta chegada/saída dos lugares cadastrados;
 *  - grava o histórico de trajetos;
 *  - escuta os eventos dos círculos e mostra notificações (SOS, chegadas, saídas).
 *
 * Quando o compartilhamento está pausado, para de enviar a localização,
 * mas continua recebendo os alertas.
 */
class LocationService : Service() {

    companion object {
        private const val ACTION_REFRESH = "com.netero.elo.REFRESH"

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, LocationService::class.java))
        }

        /** Reaplica o estado (ex.: depois de pausar/retomar o compartilhamento). */
        fun refresh(ctx: Context) {
            ContextCompat.startForegroundService(
                ctx, Intent(ctx, LocationService::class.java).setAction(ACTION_REFRESH)
            )
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, LocationService::class.java))
        }
    }

    private lateinit var fused: FusedLocationProviderClient
    private val startedAt = System.currentTimeMillis()

    private var circleIds: List<String> = emptyList()
    private val circleNames = mutableMapOf<String, String>()
    private val placesByCircle = mutableMapOf<String, List<Place>>()
    private val insidePlace = mutableMapOf<String, Boolean>()
    private val notified = mutableSetOf<String>()

    private var circlesReg: ListenerRegistration? = null
    private val circleRegs = mutableListOf<ListenerRegistration>()

    private var updating = false
    private var lastWrite: Location? = null
    private var lastWriteAt = 0L
    private var lastStatus = ""
    private var lastPlaces: Map<String, String> = emptyMap()
    private var lastHistory: Location? = null
    private var lastHistoryAt = 0L
    private val historyBuffer = mutableListOf<HistoryPoint>()

    // Modo rápido (em movimento): pontos a cada ~5-10 s para o trajeto seguir as ruas.
    // Modo lento (parado): a cada ~1 min, para poupar bateria.
    private var fastMode = false
    private var lastFix: Location? = null
    private var lastMovingAt = 0L

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { onLocation(it) }
        }
    }

    private val authListener = FirebaseAuth.AuthStateListener { auth ->
        if (auth.currentUser == null) stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        fused = LocationServices.getFusedLocationProviderClient(this)
        Repo.auth.addAuthStateListener(authListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!goForeground() || Repo.uid == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (circlesReg == null) {
            watchCircles()
            Repo.cleanupOldHistory()
        }
        applySharing()
        return START_STICKY
    }

    override fun onDestroy() {
        flushHistory()
        if (updating) fused.removeLocationUpdates(callback)
        updating = false
        circlesReg?.remove()
        circlesReg = null
        circleRegs.forEach { it.remove() }
        circleRegs.clear()
        Repo.auth.removeAuthStateListener(authListener)
        super.onDestroy()
    }

    // ---------------- Notificação fixa ----------------

    private fun notificationText(): String {
        val names = circleIds.mapNotNull { circleNames[it] }.joinToString(", ")
        return when {
            !Prefs.isSharing(this) -> "Compartilhamento pausado · você ainda recebe alertas"
            names.isBlank() -> "Compartilhando sua localização"
            else -> "Compartilhando sua localização com $names"
        }
    }

    private fun goForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(
            this,
            Notifications.SERVICE_ID,
            Notifications.serviceNotification(this, notificationText()),
            type
        )
        true
    } catch (e: Exception) {
        false
    }

    @SuppressLint("MissingPermission")
    private fun updateNotification() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(Notifications.SERVICE_ID, Notifications.serviceNotification(this, notificationText()))
        } catch (_: Exception) {
        }
    }

    // ---------------- Círculos, lugares e eventos ----------------

    private fun watchCircles() {
        val me = Repo.uid ?: return
        circlesReg = Repo.circlesQuery(me).addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val circles = snap.documents.map { it.toCircle() }
            circles.forEach { circleNames[it.id] = it.name }
            val ids = circles.map { it.id }
            if (ids.toSet() != circleIds.toSet()) {
                circleIds = ids
                rewireCircleListeners()
                // força um envio logo na próxima localização (ex.: entrou num círculo novo)
                lastWrite = null
                lastWriteAt = 0L
            }
            updateNotification()
        }
    }

    private fun rewireCircleListeners() {
        circleRegs.forEach { it.remove() }
        circleRegs.clear()
        placesByCircle.keys.retainAll(circleIds.toSet())

        for (cid in circleIds) {
            circleRegs += Repo.circleRef(cid).collection("places")
                .addSnapshotListener { snap, _ ->
                    if (snap != null) placesByCircle[cid] = snap.documents.map { it.toPlace() }
                }

            circleRegs += Repo.eventsSince(cid, startedAt)
                .addSnapshotListener { snap, _ ->
                    if (snap == null) return@addSnapshotListener
                    for (change in snap.documentChanges) {
                        if (change.type != DocumentChange.Type.ADDED) continue
                        val event = change.document.toEvent()
                        if (event.uid == Repo.uid) continue
                        if (!notified.add(event.id)) continue
                        Notifications.showEvent(this@LocationService, event, cid, circleNames[cid] ?: "")
                    }
                }
        }
    }

    // ---------------- Localização ----------------

    private fun applySharing() {
        val sharing = Prefs.isSharing(this)
        if (sharing && !updating) {
            // ao (re)começar, envia a primeira posição sem esperar o intervalo
            lastWrite = null
            lastWriteAt = 0L
            requestUpdates(fast = false)
            fetchLastLocation()
        }
        if (!sharing) {
            if (updating) {
                fused.removeLocationUpdates(callback)
                updating = false
            }
            flushHistory()
            Repo.setSharingFlag(circleIds, false)
        }
        updateNotification()
    }

    @SuppressLint("MissingPermission")
    private fun requestUpdates(fast: Boolean) {
        if (!Perms.hasLocation(this)) return
        val request = if (fast) {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 8_000L)
                .setMinUpdateIntervalMillis(4_000L)
                .setMinUpdateDistanceMeters(8f)
                .build()
        } else {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 60_000L)
                .setMinUpdateIntervalMillis(20_000L)
                .build()
        }
        try {
            // pedir de novo com o mesmo callback substitui o pedido anterior
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
            updating = true
            fastMode = fast
        } catch (_: SecurityException) {
            updating = false
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchLastLocation() {
        try {
            fused.lastLocation.addOnSuccessListener { loc -> if (loc != null) onLocation(loc) }
        } catch (_: SecurityException) {
        }
    }

    private fun onLocation(loc: Location) {
        if (Repo.uid == null || !Prefs.isSharing(this)) return
        val now = System.currentTimeMillis()

        // Em movimento? Ajusta a frequência do GPS.
        val speed = if (loc.hasSpeed()) loc.speed else 0f
        val jump = lastFix?.distanceTo(loc) ?: 0f
        val moving = speed >= 1.0f || (jump > 40f && loc.accuracy < 40f)
        lastFix = loc
        if (moving) lastMovingAt = now
        if (moving && !fastMode) requestUpdates(fast = true)
        else if (!moving && fastMode && now - lastMovingAt > 3 * 60_000L) requestUpdates(fast = false)

        val places = checkPlaces(loc)
        val status = Geo.statusFor(loc)
        val moved = lastWrite?.distanceTo(loc) ?: Float.MAX_VALUE
        val sinceWrite = now - lastWriteAt

        // Posição para o círculo: no máximo a cada 30 s em movimento (economiza o plano grátis)
        val shouldWrite = (moved >= 25f && sinceWrite >= 30_000L) ||
            sinceWrite >= 3 * 60_000L ||
            places != lastPlaces ||
            (status != lastStatus && sinceWrite >= 15_000L)

        if (shouldWrite && circleIds.isNotEmpty()) {
            val (battery, charging) = Geo.battery(this)
            Repo.writeLocation(
                circleIds,
                mapOf(
                    "name" to Repo.myName(this),
                    "lat" to loc.latitude,
                    "lng" to loc.longitude,
                    "accuracy" to loc.accuracy.toDouble(),
                    "speed" to speed.toDouble(),
                    "battery" to battery,
                    "charging" to charging,
                    "status" to status,
                    "sharing" to true,
                    "updatedAt" to now
                ),
                places
            )
            lastWrite = loc
            lastWriteAt = now
            lastStatus = status
            lastPlaces = places
        }

        // Histórico: só pontos precisos; a cada 20 m em movimento ou 10 min parado
        if (loc.accuracy <= 35f) {
            val movedSinceHistory = lastHistory?.distanceTo(loc) ?: Float.MAX_VALUE
            if (movedSinceHistory >= 20f || now - lastHistoryAt >= 10 * 60_000L) {
                historyBuffer += HistoryPoint(loc.latitude, loc.longitude, now, loc.accuracy.toDouble())
                lastHistory = loc
                lastHistoryAt = now
            }
        }
        val oldest = historyBuffer.firstOrNull()?.t
        if (historyBuffer.size >= 30 || (oldest != null && now - oldest >= 2 * 60_000L)) flushHistory()
    }

    /** Envia os pontos guardados de uma vez (um documento por lote). */
    private fun flushHistory() {
        if (historyBuffer.isEmpty()) return
        Repo.addHistoryChunk(historyBuffer.toList())
        historyBuffer.clear()
    }

    /**
     * Compara a posição com os lugares de cada círculo.
     * Usa uma margem de 40 m para não ficar "entrando e saindo" na borda.
     * Devolve, por círculo, o nome do lugar onde a pessoa está agora.
     */
    private fun checkPlaces(loc: Location): Map<String, String> {
        val result = mutableMapOf<String, String>()
        val reliable = loc.accuracy <= 150f
        for ((cid, places) in placesByCircle) {
            for (p in places) {
                val key = "$cid/${p.id}"
                val was = insidePlace[key]
                if (!reliable) {
                    if (was == true && cid !in result) result[cid] = p.name
                    continue
                }
                val d = Geo.distance(loc.latitude, loc.longitude, p.lat, p.lng).toDouble()
                val inside = when {
                    d <= p.radius -> true
                    d > p.radius + 40.0 -> false
                    else -> was ?: false
                }
                if (was == null) {
                    // primeira vez que vemos esse lugar: só anota, sem alerta
                    insidePlace[key] = inside
                } else if (was != inside) {
                    insidePlace[key] = inside
                    Repo.postEvent(
                        this, cid,
                        if (inside) CircleEvent.ARRIVE else CircleEvent.LEAVE,
                        p.name, loc.latitude, loc.longitude
                    )
                }
                if (inside && cid !in result) result[cid] = p.name
            }
        }
        return result
    }
}

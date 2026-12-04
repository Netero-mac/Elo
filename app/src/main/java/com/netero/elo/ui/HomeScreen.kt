@file:OptIn(ExperimentalMaterial3Api::class)

package com.netero.elo.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddLocation
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.netero.elo.OpenRequest
import com.netero.elo.data.Circle
import com.netero.elo.data.Member
import com.netero.elo.data.Place
import com.netero.elo.data.Repo
import com.netero.elo.data.toMember
import com.netero.elo.data.toPlace
import com.netero.elo.service.LocationService
import com.netero.elo.util.ExternalMaps
import com.netero.elo.util.Perms
import com.netero.elo.util.Prefs
import kotlinx.coroutines.launch
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.infowindow.InfoWindow

sealed interface Screen {
    data object Home : Screen
    data object Places : Screen
    /** Novo lugar (place = null) ou edição. lat/lng/name sugerem um ponto inicial. */
    data class PlaceEditor(
        val place: Place? = null,
        val lat: Double = 0.0,
        val lng: Double = 0.0,
        val name: String = ""
    ) : Screen
    data object Feed : Screen
    data class History(val uid: String, val name: String) : Screen
    data object Profile : Screen
    data class Route(val name: String, val lat: Double, val lng: Double) : Screen
    data object Explore : Screen
}

/** Para onde levar o mapa: uma pessoa ou um ponto (ex.: local de um SOS). */
data class FocusTarget(val uid: String?, val lat: Double = 0.0, val lng: Double = 0.0)

private enum class HomeDialog { Invite, Sos, Leave, SignOut }

@Composable
fun HomeScreen(
    circles: List<Circle>,
    openRequest: MutableState<OpenRequest?>,
    onAddCircle: () -> Unit
) {
    val ctx = LocalContext.current
    var selectedId by rememberSaveable { mutableStateOf(Prefs.selectedCircle(ctx)) }
    val circle = circles.firstOrNull { it.id == selectedId } ?: circles.first()
    var focus by remember { mutableStateOf<FocusTarget?>(null) }

    // Pilha de telas: voltar desempilha
    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val screen = stack.last()
    fun go(s: Screen) {
        stack.add(s)
    }
    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
    fun home() {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    // Toque numa notificação (SOS, chegada, saída) abre o mapa na pessoa
    val request = openRequest.value
    LaunchedEffect(request) {
        if (request != null) {
            if (circles.any { it.id == request.circleId }) {
                selectedId = request.circleId
                Prefs.setSelectedCircle(ctx, request.circleId)
            }
            focus = FocusTarget(request.memberUid, request.lat, request.lng)
            home()
            openRequest.value = null
        }
    }

    // Conserta círculos criados pela metade (ex.: sem código de convite válido)
    LaunchedEffect(circles.map { it.id to it.code }) {
        try {
            Repo.repairCircles(ctx, circles)
        } catch (_: Exception) {
        }
    }

    val members = rememberLive(circle.id, { Repo.membersQuery(circle.id) }) { it.toMember() }.dataOrEmpty()
    val places = rememberLive(circle.id, { Repo.placesQuery(circle.id) }) { it.toPlace() }.dataOrEmpty()
    val photos = rememberPhotos(members)

    BackHandler(enabled = stack.size > 1) { back() }

    when (val s = screen) {
        Screen.Home -> MapHome(
            circles = circles,
            circle = circle,
            members = members,
            places = places,
            photos = photos,
            focus = focus,
            onFocusHandled = { focus = null },
            onSelectCircle = { id ->
                selectedId = id
                Prefs.setSelectedCircle(ctx, id)
            },
            onAddCircle = onAddCircle,
            onOpen = { go(it) }
        )
        Screen.Places -> PlacesScreen(
            circle = circle,
            places = places,
            onBack = { back() },
            onAdd = { go(Screen.PlaceEditor()) },
            onEdit = { p -> go(Screen.PlaceEditor(place = p)) }
        )
        is Screen.PlaceEditor -> PlaceEditorScreen(
            circle = circle,
            existing = s.place,
            startLat = s.lat,
            startLng = s.lng,
            startName = s.name,
            onBack = { back() }
        )
        Screen.Feed -> FeedScreen(
            circle = circle,
            onBack = { back() },
            onOpen = { target ->
                focus = target
                home()
            }
        )
        is Screen.History -> HistoryScreen(uid = s.uid, name = s.name, onBack = { back() })
        Screen.Profile -> ProfileScreen(
            circles = circles,
            myPhoto = Repo.uid?.let { photos[it] },
            onBack = { back() }
        )
        is Screen.Route -> RouteScreen(name = s.name, destLat = s.lat, destLng = s.lng, onBack = { back() })
        Screen.Explore -> ExploreScreen(
            onBack = { back() },
            onRoute = { name, lat, lng -> go(Screen.Route(name, lat, lng)) },
            onSavePlace = { name, lat, lng -> go(Screen.PlaceEditor(lat = lat, lng = lng, name = name)) }
        )
    }
}

@SuppressLint("BatteryLife")
private fun openBatterySettings(ctx: Context) {
    try {
        ctx.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
        )
    } catch (e: Exception) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Exception) {
        }
    }
}

@Composable
private fun MapHome(
    circles: List<Circle>,
    circle: Circle,
    members: List<Member>,
    places: List<Place>,
    photos: Map<String, Bitmap>,
    focus: FocusTarget?,
    onFocusHandled: () -> Unit,
    onSelectCircle: (String) -> Unit,
    onAddCircle: () -> Unit,
    onOpen: (Screen) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val map = rememberMapView()
    val vivid = MapStyles.vivid(AppSettings.mapType, LocalDarkTheme.current)

    var sharing by remember { mutableStateOf(Prefs.isSharing(ctx)) }
    var circleMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<HomeDialog?>(null) }
    var sendingSos by remember { mutableStateOf(false) }
    var fittedCircle by remember { mutableStateOf<String?>(null) }
    var sheetUid by remember { mutableStateOf<String?>(null) }

    // Ajustes para funcionar com a tela desligada
    var needsBackground by remember { mutableStateOf(!Perms.hasBackground(ctx)) }
    var needsBattery by remember { mutableStateOf(!Perms.ignoringBatteryOptimizations(ctx)) }
    var needsNotifications by remember { mutableStateOf(!Perms.hasNotifications(ctx)) }
    var bannerHidden by remember { mutableStateOf(Prefs.setupHidden(ctx)) }
    LifecycleResumeEffect(Unit) {
        needsBackground = !Perms.hasBackground(ctx)
        needsBattery = !Perms.ignoringBatteryOptimizations(ctx)
        needsNotifications = !Perms.hasNotifications(ctx)
        onPauseOrDispose { }
    }
    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        needsBackground = !Perms.hasBackground(ctx)
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        needsNotifications = !Perms.hasNotifications(ctx)
    }

    // Desenha o mapa e decide para onde olhar
    LaunchedEffect(members, places, focus, photos, vivid) {
        InfoWindow.closeAllInfoWindowsOn(map)
        MapDraw.drawCircle(ctx, map, members, places, photos, vivid) { uid -> sheetUid = uid }
        if (focus != null) {
            val target: GeoPoint? =
                if (focus.lat != 0.0 || focus.lng != 0.0) GeoPoint(focus.lat, focus.lng)
                else members.firstOrNull { it.uid == focus.uid && it.hasLocation }?.let { GeoPoint(it.lat, it.lng) }
            if (target != null) {
                MapDraw.focus(map, target.latitude, target.longitude)
                fittedCircle = circle.id
                onFocusHandled()
            }
            return@LaunchedEffect
        }
        val located = members.filter { it.hasLocation }
        if (fittedCircle != circle.id && located.isNotEmpty()) {
            MapDraw.fit(map, located.map { GeoPoint(it.lat, it.lng) })
            fittedCircle = circle.id
        }
    }

    fun toggleSharing() {
        val newValue = !sharing
        Prefs.setSharing(ctx, newValue)
        sharing = newValue
        try {
            LocationService.refresh(ctx)
        } catch (_: Exception) {
        }
        scope.launch {
            snackbar.showSnackbar(if (newValue) "Compartilhamento retomado" else "Compartilhamento pausado")
        }
    }

    fun sendSos() {
        sendingSos = true
        scope.launch {
            try {
                val loc = currentLocation(ctx)
                val mine = members.firstOrNull { it.uid == Repo.uid }
                val lat = loc?.latitude ?: mine?.lat ?: 0.0
                val lng = loc?.longitude ?: mine?.lng ?: 0.0
                Repo.sendSos(ctx, circles.map { it.id }, lat, lng)
                snackbar.showSnackbar("SOS enviado para seus círculos")
            } catch (e: Exception) {
                snackbar.showSnackbar("Não foi possível enviar: ${Repo.friendlyError(e)}")
            } finally {
                sendingSos = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { circleMenu = true }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                circle.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold
                            )
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = "Trocar de círculo")
                        }
                        DropdownMenu(expanded = circleMenu, onDismissRequest = { circleMenu = false }) {
                            circles.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text(c.name) },
                                    onClick = {
                                        circleMenu = false
                                        onSelectCircle(c.id)
                                    },
                                    leadingIcon = {
                                        if (c.id == circle.id) Icon(Icons.Filled.Check, contentDescription = null)
                                        else Spacer(Modifier.size(24.dp))
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Criar ou entrar em outro") },
                                onClick = {
                                    circleMenu = false
                                    onAddCircle()
                                },
                                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) }
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { onOpen(Screen.Explore) }) {
                        Icon(Icons.Filled.Search, contentDescription = "Buscar lugares")
                    }
                    IconButton(onClick = { onOpen(Screen.Feed) }) {
                        Icon(Icons.Filled.Notifications, contentDescription = "Atividade")
                    }
                    Box {
                        IconButton(onClick = { moreMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Mais opções")
                        }
                        DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Perfil e ajustes") },
                                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                                onClick = { moreMenu = false; onOpen(Screen.Profile) }
                            )
                            DropdownMenuItem(
                                text = { Text("Convidar pessoas") },
                                leadingIcon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                                onClick = { moreMenu = false; dialog = HomeDialog.Invite }
                            )
                            DropdownMenuItem(
                                text = { Text("Lugares") },
                                leadingIcon = { Icon(Icons.Filled.Place, contentDescription = null) },
                                onClick = { moreMenu = false; onOpen(Screen.Places) }
                            )
                            DropdownMenuItem(
                                text = { Text(if (sharing) "Pausar compartilhamento" else "Retomar compartilhamento") },
                                leadingIcon = {
                                    Icon(
                                        if (sharing) Icons.Filled.PauseCircle else Icons.Filled.PlayCircle,
                                        contentDescription = null
                                    )
                                },
                                onClick = { moreMenu = false; toggleSharing() }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Sair do círculo") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
                                onClick = { moreMenu = false; dialog = HomeDialog.Leave }
                            )
                            DropdownMenuItem(
                                text = { Text("Sair da conta") },
                                onClick = { moreMenu = false; dialog = HomeDialog.SignOut },
                                leadingIcon = { Spacer(Modifier.size(24.dp)) }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
        ) {
            if (!bannerHidden && (needsBackground || needsBattery || needsNotifications)) {
                SetupBanner(
                    needsBackground = needsBackground,
                    needsBattery = needsBattery,
                    needsNotifications = needsNotifications,
                    onBackground = {
                        if (Build.VERSION.SDK_INT >= 29) {
                            backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        }
                    },
                    onBattery = { openBatterySettings(ctx) },
                    onNotifications = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onHide = {
                        Prefs.hideSetup(ctx)
                        bannerHidden = true
                    }
                )
            }
            if (!sharing) PausedBanner(onResume = { toggleSharing() })

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                MapBox(map, Modifier.fillMaxSize())
                MapCredits(Modifier.align(Alignment.BottomStart))
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MapTypeButton()
                    SmallFloatingActionButton(
                        onClick = {
                            val located = members.filter { it.hasLocation }
                            MapDraw.fit(map, located.map { GeoPoint(it.lat, it.lng) })
                        },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        Icon(Icons.Filled.ZoomOutMap, contentDescription = "Ver todos")
                    }
                    FloatingActionButton(
                        onClick = { if (!sendingSos) dialog = HomeDialog.Sos },
                        containerColor = SosRed,
                        contentColor = Color.White,
                        shape = CircleShape
                    ) {
                        if (sendingSos) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("SOS", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            MemberList(
                members = members,
                photos = photos,
                onOpen = { m -> sheetUid = m.uid },
                onHistory = { m -> onOpen(Screen.History(m.uid, m.name)) }
            )
        }
    }

    // Ficha da pessoa (toque na lista ou no marcador)
    val sheetMember = members.firstOrNull { it.uid == sheetUid }
    if (sheetMember != null) {
        MemberSheet(
            m = sheetMember,
            photo = photos[sheetMember.uid],
            isMe = sheetMember.uid == Repo.uid,
            onDismiss = { sheetUid = null },
            onShowOnMap = {
                sheetUid = null
                MapDraw.focus(map, sheetMember.lat, sheetMember.lng)
            },
            onRoute = {
                sheetUid = null
                onOpen(Screen.Route(sheetMember.name, sheetMember.lat, sheetMember.lng))
            },
            onOpenMaps = {
                sheetUid = null
                ExternalMaps.show(ctx, sheetMember.lat, sheetMember.lng, sheetMember.name)
            },
            onHistory = {
                sheetUid = null
                onOpen(Screen.History(sheetMember.uid, sheetMember.name))
            },
            onSavePlace = {
                sheetUid = null
                onOpen(Screen.PlaceEditor(lat = sheetMember.lat, lng = sheetMember.lng))
            }
        )
    }

    when (dialog) {
        HomeDialog.Invite -> InviteDialog(circle, onDismiss = { dialog = null })
        HomeDialog.Sos -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Enviar SOS?") },
            text = { Text("Todas as pessoas dos seus círculos recebem um alerta com a sua localização agora.") },
            confirmButton = {
                Button(
                    onClick = {
                        dialog = null
                        sendSos()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SosRed, contentColor = Color.White)
                ) { Text("Enviar SOS") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancelar") } }
        )
        HomeDialog.Leave -> ConfirmDialog(
            title = "Sair de ${circle.name}?",
            text = "Você deixa de ver e de ser visto pelas pessoas desse círculo.",
            confirmLabel = "Sair do círculo",
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                scope.launch {
                    try {
                        Repo.leaveCircle(circle.id)
                    } catch (e: Exception) {
                        snackbar.showSnackbar(Repo.friendlyError(e))
                    }
                }
            }
        )
        HomeDialog.SignOut -> ConfirmDialog(
            title = "Sair da conta?",
            text = "O compartilhamento para neste celular até você entrar de novo.",
            confirmLabel = "Sair",
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                LocationService.stop(ctx)
                Repo.signOut(ctx)
            }
        )
        null -> Unit
    }
}

@Composable
private fun MemberSheet(
    m: Member,
    photo: Bitmap?,
    isMe: Boolean,
    onDismiss: () -> Unit,
    onShowOnMap: () -> Unit,
    onRoute: () -> Unit,
    onOpenMaps: () -> Unit,
    onHistory: () -> Unit,
    onSavePlace: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                Avatar(m.name, m.uid, size = 56.dp, faded = isStale(m), photo = photo)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (isMe) "${m.name} (você)" else m.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        memberLine(m),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (m.battery >= 0) BatteryBadge(m.battery, m.charging)
            }
            Spacer(Modifier.height(12.dp))
            if (m.hasLocation) {
                SheetAction(Icons.Filled.MyLocation, "Ver no mapa", onShowOnMap)
                if (!isMe) SheetAction(Icons.Filled.Directions, "Rota até ${m.name}", onRoute)
                SheetAction(Icons.Filled.OpenInNew, "Abrir no Google Maps", onOpenMaps)
                SheetAction(Icons.Filled.AddLocation, "Salvar este local como lugar", onSavePlace)
            } else {
                Text(
                    "Ainda sem localização.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp)
                )
            }
            SheetAction(Icons.Filled.History, "Trajeto do dia", onHistory)
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun InviteDialog(circle: Circle, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Convidar para ${circle.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("A pessoa instala o Elo, cria a conta e toca em “Entrar com código”.")
                Text(
                    circle.code,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 6.sp,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val text = "Entra no meu círculo \"${circle.name}\" no Elo!\n\n" +
                    "1. Baixe o app: ${Links.APK_URL}\n" +
                    "2. Crie sua conta\n" +
                    "3. Toque em \"Entrar com código\" e digite: ${circle.code}"
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                ctx.startActivity(Intent.createChooser(send, "Enviar convite"))
                onDismiss()
            }) { Text("Compartilhar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fechar") } }
    )
}

@Composable
private fun SetupBanner(
    needsBackground: Boolean,
    needsBattery: Boolean,
    needsNotifications: Boolean,
    onBackground: () -> Unit,
    onBattery: () -> Unit,
    onNotifications: () -> Unit,
    onHide: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Para o Elo funcionar com a tela desligada",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            if (needsNotifications) {
                OutlinedButton(onClick = onNotifications, modifier = Modifier.fillMaxWidth()) {
                    Text("Notificações: permitir")
                }
            }
            if (needsBackground) {
                OutlinedButton(onClick = onBackground, modifier = Modifier.fillMaxWidth()) {
                    Text("Localização: permitir o tempo todo")
                }
            }
            if (needsBattery) {
                OutlinedButton(onClick = onBattery, modifier = Modifier.fillMaxWidth()) {
                    Text("Bateria: sem restrições")
                }
            }
            TextButton(onClick = onHide, modifier = Modifier.align(Alignment.End)) { Text("Agora não") }
        }
    }
}

@Composable
private fun PausedBanner(onResume: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.PauseCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "Sua localização está pausada",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onResume) { Text("Retomar") }
        }
    }
}

@Composable
private fun MemberList(
    members: List<Member>,
    photos: Map<String, Bitmap>,
    onOpen: (Member) -> Unit,
    onHistory: (Member) -> Unit
) {
    val me = Repo.uid
    val sorted = members.sortedWith(compareBy<Member>({ it.uid != me }, { it.name.lowercase() }))
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Text(
                "Pessoas no círculo",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp)
            )
            if (sorted.size <= 1) {
                Text(
                    "Convide alguém pelo menu ⋮ › Convidar pessoas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
            ) {
                items(sorted, key = { it.uid }) { m ->
                    MemberRow(
                        m = m,
                        photo = photos[m.uid],
                        isMe = m.uid == me,
                        onClick = { onOpen(m) },
                        onHistory = { onHistory(m) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberRow(m: Member, photo: Bitmap?, isMe: Boolean, onClick: () -> Unit, onHistory: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(m.name, m.uid, faded = isStale(m), photo = photo)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (isMe) "${m.name} (você)" else m.name,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                memberLine(m),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (m.battery >= 0) BatteryBadge(m.battery, m.charging)
        IconButton(onClick = onHistory) {
            Icon(
                Icons.Filled.History,
                contentDescription = "Trajeto de ${m.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BatteryBadge(level: Int, charging: Boolean) {
    val low = level < 20 && !charging
    val tint = if (low) SosRed else MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            when {
                charging -> Icons.Filled.BatteryChargingFull
                low -> Icons.Filled.BatteryAlert
                else -> Icons.Filled.BatteryFull
            },
            contentDescription = "Bateria",
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Text("$level%", style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

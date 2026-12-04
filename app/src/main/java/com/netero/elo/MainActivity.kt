package com.netero.elo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.firebase.auth.FirebaseAuth
import com.netero.elo.data.Repo
import com.netero.elo.data.toCircle
import com.netero.elo.service.LocationService
import com.netero.elo.ui.AuthScreen
import com.netero.elo.ui.CircleSetupScreen
import com.netero.elo.ui.EloTheme
import com.netero.elo.ui.EmptyState
import com.netero.elo.ui.HomeScreen
import com.netero.elo.ui.Load
import com.netero.elo.ui.LoadingBox
import com.netero.elo.ui.PermissionScreen
import com.netero.elo.ui.isAppDark
import com.netero.elo.ui.rememberLive
import com.netero.elo.util.Notifications
import com.netero.elo.util.Perms

/** Pedido vindo de uma notificação: abrir o mapa num círculo/pessoa/ponto. */
data class OpenRequest(
    val circleId: String,
    val memberUid: String?,
    val lat: Double,
    val lng: Double,
    val nonce: Long = System.nanoTime()
)

class MainActivity : ComponentActivity() {
    private val openRequest = mutableStateOf<OpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val dark = isAppDark()
            // Ícones da barra de status claros/escuros conforme o tema escolhido no app
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    ) { dark },
                    navigationBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.argb(0xE6, 0xFF, 0xFF, 0xFF),
                        android.graphics.Color.argb(0x80, 0x1B, 0x1B, 0x1B)
                    ) { dark }
                )
                onDispose { }
            }
            EloTheme(dark) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    EloRoot(openRequest)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val circleId = intent?.getStringExtra(Notifications.EXTRA_CIRCLE) ?: return
        openRequest.value = OpenRequest(
            circleId = circleId,
            memberUid = intent.getStringExtra(Notifications.EXTRA_MEMBER),
            lat = intent.getDoubleExtra(Notifications.EXTRA_LAT, 0.0),
            lng = intent.getDoubleExtra(Notifications.EXTRA_LNG, 0.0)
        )
    }
}

@Composable
private fun EloRoot(openRequest: MutableState<OpenRequest?>) {
    val ctx = LocalContext.current
    var user by remember { mutableStateOf(Repo.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth -> user = auth.currentUser }
        Repo.auth.addAuthStateListener(listener)
        onDispose { Repo.auth.removeAuthStateListener(listener) }
    }

    var hasLocation by remember { mutableStateOf(Perms.hasLocation(ctx)) }
    LifecycleResumeEffect(Unit) {
        hasLocation = Perms.hasLocation(ctx)
        onPauseOrDispose { }
    }

    val current = user
    when {
        current == null -> AuthScreen()
        !hasLocation -> PermissionScreen(onResult = { hasLocation = Perms.hasLocation(ctx) })
        else -> SignedIn(current.uid, openRequest)
    }
}

@Composable
private fun SignedIn(uid: String, openRequest: MutableState<OpenRequest?>) {
    val ctx = LocalContext.current
    LaunchedEffect(uid) {
        try {
            LocationService.start(ctx)
        } catch (_: Exception) {
        }
    }

    val circles = rememberLive(uid, { Repo.circlesQuery(uid) }) { it.toCircle() }
    var addingCircle by rememberSaveable { mutableStateOf(false) }

    when (circles) {
        Load.Loading -> LoadingBox()
        is Load.Fail -> Scaffold { inner ->
            EmptyState(
                "Não deu para carregar seus círculos",
                circles.message,
                Modifier
                    .fillMaxSize()
                    .padding(inner)
            )
        }
        is Load.Ok -> {
            val list = circles.data
            if (list.isEmpty() || addingCircle) {
                BackHandler(enabled = addingCircle && list.isNotEmpty()) { addingCircle = false }
                CircleSetupScreen(
                    canGoBack = list.isNotEmpty(),
                    onBack = { addingCircle = false },
                    onDone = { addingCircle = false }
                )
            } else {
                HomeScreen(list, openRequest, onAddCircle = { addingCircle = true })
            }
        }
    }
}

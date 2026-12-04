@file:OptIn(ExperimentalMaterial3Api::class)

package com.netero.elo.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.netero.elo.util.Photos
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.netero.elo.data.Member
import com.netero.elo.data.Repo
import com.netero.elo.util.Fmt

/** Estado de uma consulta "ao vivo" do Firestore. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val data: T) : Load<T>
    data class Fail(val message: String) : Load<Nothing>
}

fun <T> Load<List<T>>.dataOrEmpty(): List<T> = when (this) {
    is Load.Ok -> data
    else -> emptyList()
}

/** Escuta uma consulta do Firestore enquanto a tela estiver aberta. */
@Composable
fun <T> rememberLive(key: Any?, query: () -> Query, mapper: (DocumentSnapshot) -> T): Load<List<T>> {
    val state = produceState<Load<List<T>>>(initialValue = Load.Loading, key) {
        val registration = query().addSnapshotListener { snap, e ->
            if (e != null) {
                value = Load.Fail(Repo.friendlyError(e))
            } else if (snap != null) {
                value = Load.Ok(snap.documents.map(mapper))
            }
        }
        awaitDispose { registration.remove() }
    }
    return state.value
}

@Composable
fun BackTopBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title, maxLines = 1) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
    )
}

@Composable
fun Avatar(name: String, uid: String, size: Dp = 44.dp, faded: Boolean = false, photo: Bitmap? = null) {
    if (photo != null) {
        Image(
            bitmap = photo.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .alpha(if (faded) 0.5f else 1f)
        )
        return
    }
    val base = Color(MapDraw.colorFor(uid))
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (faded) base.copy(alpha = 0.4f) else base),
        contentAlignment = Alignment.Center
    ) {
        Text(
            initialOf(name),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.42f).sp
        )
    }
}

/** Carrega as fotos de perfil das pessoas (só baixa de novo quando a foto muda). */
@Composable
fun rememberPhotos(members: List<Member>): Map<String, Bitmap> {
    val ctx = LocalContext.current
    val wanted = members.filter { it.photoV > 0L }.map { it.uid to it.photoV }
    var photos by remember {
        mutableStateOf(
            wanted.mapNotNull { (uid, v) -> Photos.cached(uid, v)?.let { uid to it } }.toMap()
        )
    }
    LaunchedEffect(wanted) {
        val result = mutableMapOf<String, Bitmap>()
        for ((uid, v) in wanted) {
            val bmp = try {
                Photos.load(ctx, uid, v)
            } catch (_: Exception) {
                null
            }
            if (bmp != null) result[uid] = bmp
        }
        photos = result
    }
    return photos
}

fun initialOf(name: String): String =
    name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

@Composable
fun LoadingBox(modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun EmptyState(title: String, text: String, modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier.padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Linha de status: "Casa · Parado · há 2 min". */
fun memberLine(m: Member): String {
    if (!m.hasLocation) return if (m.sharing) "Aguardando localização" else "Compartilhamento pausado"
    val parts = mutableListOf<String>()
    if (!m.sharing) {
        parts += "Pausado"
    } else {
        if (m.placeName.isNotBlank()) parts += m.placeName
        if (m.status.isNotBlank()) parts += m.status
    }
    parts += Fmt.ago(m.updatedAt)
    return parts.joinToString(" · ")
}

fun isStale(m: Member): Boolean =
    !m.sharing || !m.hasLocation || System.currentTimeMillis() - m.updatedAt > 30 * 60_000L

object Links {
    /** Link direto do APK (release "latest" criada pelo GitHub Actions). Ajuste se o repositório tiver outro nome. */
    const val APK_URL = "https://github.com/Netero-mac/Elo/releases/download/latest/elo.apk"
}

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.netero.elo.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.netero.elo.data.Circle
import com.netero.elo.data.Repo
import com.netero.elo.util.PhotoUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ProfileScreen(circles: List<Circle>, myPhoto: Bitmap?, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val circleIds = circles.map { it.id }

    var name by rememberSaveable { mutableStateOf(Repo.myName(ctx)) }
    var photo by remember(myPhoto) { mutableStateOf(myPhoto) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            busy = true
            message = null
            scope.launch {
                try {
                    val bmp = withContext(Dispatchers.IO) { PhotoUtil.squareFromUri(ctx, uri) }
                        ?: error("Não deu para abrir essa imagem.")
                    Repo.setPhoto(circleIds, bmp)
                    photo = bmp
                    message = "Foto atualizada."
                } catch (e: Exception) {
                    message = Repo.friendlyError(e)
                } finally {
                    busy = false
                }
            }
        }
    }

    Scaffold(topBar = { BackTopBar("Perfil e ajustes", onBack) }) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Avatar(name, Repo.uid ?: "", size = 112.dp, photo = photo)
                if (busy) CircularProgressIndicator(Modifier.size(112.dp))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    enabled = !busy
                ) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Trocar foto")
                }
                if (photo != null) {
                    OutlinedButton(
                        onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    Repo.setPhoto(circleIds, null)
                                    photo = null
                                    message = "Foto removida."
                                } catch (e: Exception) {
                                    message = Repo.friendlyError(e)
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = !busy
                    ) { Text("Remover") }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(30) },
                label = { Text("Seu nome") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                onClick = {
                    val n = name.trim()
                    if (n.isEmpty()) {
                        message = "Digite um nome."
                    } else {
                        busy = true
                        scope.launch {
                            try {
                                Repo.setName(ctx, circleIds, n)
                                message = "Nome atualizado."
                            } catch (e: Exception) {
                                message = Repo.friendlyError(e)
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Salvar nome") }

            message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

            HorizontalDivider()

            Text("Tema", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = AppSettings.theme == mode,
                        onClick = { AppSettings.updateTheme(ctx, mode) },
                        label = { Text(mode.label) }
                    )
                }
            }
            Text(
                "Automático segue o modo escuro do celular.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text("Mapa", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MapType.entries.forEach { type ->
                    FilterChip(
                        selected = AppSettings.mapType == type,
                        onClick = { AppSettings.updateMapType(ctx, type) },
                        label = { Text(type.label) }
                    )
                }
            }
            Text(
                "Satélite mostra as imagens reais, com nomes de ruas por cima.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

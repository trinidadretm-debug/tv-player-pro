package com.dual.iptvplayer.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.BuildConfig
import com.dual.iptvplayer.DualIptvApp
import com.dual.iptvplayer.data.preferences.AppSettings
import com.dual.iptvplayer.data.preferences.LibraryStore
import com.dual.iptvplayer.data.preferences.ParentalState
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.data.repository.SettingsRepository
import com.dual.iptvplayer.player.HealthCheckState
import com.dual.iptvplayer.ui.components.PinDialog
import com.dual.iptvplayer.ui.components.TvButton
import com.dual.iptvplayer.ui.components.TvFocusableCard
import com.dual.iptvplayer.ui.theme.*
import com.dual.iptvplayer.update.UpdateState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    channelRepository: ChannelRepository? = null,
    modifier: Modifier = Modifier
) {
    val settings by settingsRepository.settingsFlow.collectAsState(initial = AppSettings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var infoMessage by remember { mutableStateOf<String?>(null) }

    val library = channelRepository?.library
    val hideDead by (library?.hideDead ?: remember { MutableStateFlow(true) }).collectAsState()
    val deadUrls by (library?.deadUrls ?: remember { MutableStateFlow(emptySet<String>()) }).collectAsState()
    val parental by (library?.parental ?: remember { MutableStateFlow(ParentalState()) }).collectAsState()
    val checker = (context.applicationContext as? DualIptvApp)?.healthChecker
    val checkState by (checker?.state ?: remember { MutableStateFlow(HealthCheckState()) }).collectAsState()
    var parentalStep by remember { mutableStateOf<ParentalStep?>(null) }
    val updateManager = (context.applicationContext as? DualIptvApp)?.updateManager
    val updateState by (updateManager?.state ?: remember { MutableStateFlow(UpdateState()) }).collectAsState()
    val backup = channelRepository?.let { repo -> rememberFavoritesBackup(repo) { infoMessage = it } }

    if (library != null) {
        when (parentalStep) {
            ParentalStep.CREATE -> {
                var first by remember { mutableStateOf<String?>(null) }
                key(first) {
                    PinDialog(
                        title = if (first == null) "Elige un PIN de 4 cifras" else "Repite el PIN",
                        onDismiss = { parentalStep = null }
                    ) { pin ->
                        when (first) {
                            null -> first = pin
                            pin -> {
                                library.setPin(pin)
                                parentalStep = ParentalStep.CATEGORIES
                            }
                            else -> return@PinDialog "No coincide con el primero"
                        }
                        null
                    }
                }
            }
            ParentalStep.UNLOCK -> PinDialog(title = "Escribe tu PIN", onDismiss = { parentalStep = null }) { pin ->
                if (library.unlock(pin)) {
                    parentalStep = null
                    null
                } else {
                    val wait = library.pinBlockedSeconds()
                    if (wait > 0) "Demasiados intentos: espera $wait segundos" else "PIN incorrecto"
                }
            }
            ParentalStep.CATEGORIES -> LockedCategoriesDialog(channelRepository, library) { parentalStep = null }
            null -> Unit
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "CONFIGURACIÓN",
                color = TvCyanAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp
            )
            Text(
                text = "Personaliza el reproductor, buffer, control remoto y listas IPTV",
                color = TvTextSecondary,
                fontSize = 13.sp
            )

            if (!infoMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = infoMessage!!,
                    color = TvCyanAccent,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Section: Reproductor
                item {
                    SettingsSectionTitle("REPRODUCTOR MULTIMEDIA")
                }
                item {
                    SettingsToggleItem(
                        title = "Reproducción automática al iniciar",
                        subtitle = "Comienza a reproducir el último canal sintonizado al abrir la aplicación",
                        isChecked = settings.autoPlayOnBoot,
                        onToggle = { scope.launch { settingsRepository.setAutoPlayOnBoot(it) } }
                    )
                }
                item {
                    SettingsToggleItem(
                        title = "Abrir último canal visto",
                        subtitle = "Recuerda el último canal que estabas viendo",
                        isChecked = settings.resumeLastChannel,
                        onToggle = { scope.launch { settingsRepository.setResumeLastChannel(it) } }
                    )
                }
                item {
                    SettingsOptionsItem(
                        title = "Perfil de Buffer",
                        subtitle = "Ajusta la anticipación de carga de vídeo según la velocidad de tu conexión",
                        currentValue = settings.bufferProfile,
                        options = listOf("Estándar (15s - 50s)", "Rápido (5s - 20s)", "Extendido (30s - 120s)"),
                        onSelect = { scope.launch { settingsRepository.setBufferProfile(it) } }
                    )
                }
                item {
                    SettingsOptionsItem(
                        title = "Modo de Decodificación",
                        subtitle = "Utiliza decodificación por hardware para menor consumo de CPU y máxima fluidez",
                        currentValue = settings.decoderMode,
                        options = listOf("Hardware (Recomendado)", "Software", "Automático"),
                        onSelect = { scope.launch { settingsRepository.setDecoderMode(it) } }
                    )
                }

                item {
                    SettingsOptionsItem(
                        title = "Actualizar guía EPG",
                        subtitle = "Cada cuánto se vuelve a descargar cada fuente de la guía de programación",
                        currentValue = "Cada ${settings.epgAutoRefreshHours} Horas",
                        options = listOf("Cada 6 Horas", "Cada 12 Horas", "Cada 24 Horas", "Cada 48 Horas"),
                        onSelect = { option ->
                            val hours = option.split(" ")[1].toIntOrNull() ?: 6
                            scope.launch { settingsRepository.setEpgAutoRefreshHours(hours) }
                        }
                    )
                }

                // Section: Interfaz & OSD
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsSectionTitle("INTERFAZ Y CONTROL REMOTO")
                }
                item {
                    SettingsOptionsItem(
                        title = "Tiempo de visualización de OSD",
                        subtitle = "Segundos que el menú en pantalla permanece visible antes de auto-ocultarse",
                        currentValue = "${settings.osdTimeoutSeconds} Segundos",
                        options = listOf("3 Segundos", "5 Segundos", "8 Segundos", "12 Segundos"),
                        onSelect = { option ->
                            val sec = option.split(" ")[0].toIntOrNull() ?: 5
                            scope.launch { settingsRepository.setOsdTimeoutSeconds(sec) }
                        }
                    )
                }
                item {
                    SettingsToggleItem(
                        title = "D-Pad Arriba / Abajo cambia de canal",
                        subtitle = "Permite cambiar de canal rápidamente con las flechas del control remoto",
                        isChecked = settings.dpadChannelSwitch,
                        onToggle = { scope.launch { settingsRepository.setDpadChannelSwitch(it) } }
                    )
                }

                if (library != null) {
                    librarySections(
                        library = library,
                        isHideDeadOn = hideDead,
                        deadCount = deadUrls.size,
                        check = checkState,
                        onToggleCheck = { if (checkState.isRunning) checker?.stop() else checker?.start() },
                        parental = parental,
                        onParental = { parentalStep = it },
                        backup = backup
                    )
                }

                // Section: Sistema
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsSectionTitle("SISTEMA")
                }
                if (updateManager != null) item {
                    val available = updateState.available
                    SettingsActionItem(
                        title = if (available != null) "Actualizar a la versión ${available.version}" else "Buscar actualizaciones",
                        subtitle = updateState.message ?: "Tienes la versión ${BuildConfig.VERSION_NAME}. La app también lo comprueba sola al abrirse",
                        buttonText = if (updateState.isChecking) "Buscando..." else if (available != null) "Actualizar" else "Buscar",
                        onClick = { updateManager.check(isManual = true) }
                    )
                }
                item {
                    SettingsActionItem(
                        title = "Limpiar Caché",
                        subtitle = "Borra la memoria temporal de logos, imágenes y guías descargadas",
                        buttonText = "Limpiar",
                        onClick = {
                            scope.launch {
                                (context.applicationContext as DualIptvApp).clearCaches()
                                infoMessage = "Caché eliminada. La guía EPG se está descargando de nuevo."
                            }
                        }
                    )
                }
                item {
                    SettingsActionItem(
                        title = "Restablecer Configuración",
                        subtitle = "Restaura todas las preferencias de la aplicación a sus valores de fábrica",
                        buttonText = "Restablecer",
                        onClick = {
                            scope.launch {
                                settingsRepository.clearSettings()
                                infoMessage = "Configuración restablecida."
                            }
                        }
                    )
                }
                item {
                    TvFocusableCard(
                        onClick = { },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text(
                                text = "TV Player Pro - Professional Edition",
                                color = TvTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Versión ${BuildConfig.VERSION_NAME} • Diseñado exclusivamente para Android TV, Google TV y Amazon Fire TV Stick. 100% Nativo Kotlin & Media3 ExoPlayer.",
                                color = TvTextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

private enum class ParentalStep { CREATE, UNLOCK, CATEGORIES }

private fun LazyListScope.librarySections(
    library: LibraryStore,
    isHideDeadOn: Boolean,
    deadCount: Int,
    check: HealthCheckState,
    onToggleCheck: () -> Unit,
    parental: ParentalState,
    onParental: (ParentalStep) -> Unit,
    backup: FavoritesBackup?
) {
    item {
        Spacer(modifier = Modifier.height(8.dp))
        SettingsSectionTitle("CANALES CAÍDOS")
    }
    item {
        SettingsToggleItem(
            title = "Ocultar canales caídos",
            subtitle = "Los que fallan en dos ocasiones desaparecen de las listas durante una semana. Los favoritos nunca se ocultan",
            isChecked = isHideDeadOn,
            onToggle = { library.setHideDead(it) }
        )
    }
    item {
        SettingsActionItem(
            title = if (check.isRunning) "Revisando ${check.checked} de ${check.total}: ${check.dead} caídos" else "Revisar todos los canales",
            subtitle = check.message ?: "Comprueba uno por uno cuáles dan vídeo. Puede tardar media hora; mientras tanto puedes seguir viendo la TV",
            buttonText = if (check.isRunning) "Detener" else "Revisar",
            onClick = onToggleCheck
        )
    }
    if (deadCount > 0) item {
        SettingsActionItem(
            title = "Volver a mostrar los ocultos",
            subtitle = "$deadCount direcciones marcadas como caídas",
            buttonText = "Mostrar",
            onClick = { library.forgetDead() }
        )
    }

    item {
        Spacer(modifier = Modifier.height(8.dp))
        SettingsSectionTitle("CONTROL PARENTAL")
    }
    if (!parental.hasPin) item {
        SettingsActionItem(
            title = "Crear PIN",
            subtitle = "Las categorías que bloquees desaparecen de toda la app hasta escribir el PIN",
            buttonText = "Crear",
            onClick = { onParental(ParentalStep.CREATE) }
        )
    } else if (!parental.isUnlocked) item {
        SettingsActionItem(
            title = "Desbloquear",
            subtitle = "${parental.lockedCategories.size} categorías ocultas. Se vuelven a bloquear al salir de la app",
            buttonText = "Escribir PIN",
            onClick = { onParental(ParentalStep.UNLOCK) }
        )
    } else {
        item {
            SettingsActionItem(
                title = "Categorías bloqueadas",
                subtitle = "${parental.lockedCategories.size} categorías piden el PIN",
                buttonText = "Elegir",
                onClick = { onParental(ParentalStep.CATEGORIES) }
            )
        }
        item {
            SettingsActionItem(
                title = "Bloquear ahora",
                subtitle = "Oculta otra vez las categorías bloqueadas",
                buttonText = "Bloquear",
                onClick = { library.lock() }
            )
        }
        item {
            SettingsActionItem(
                title = "Quitar el PIN",
                subtitle = "Desactiva el control parental y desbloquea todas las categorías",
                buttonText = "Quitar",
                onClick = { library.removePin() }
            )
        }
    }

    if (backup != null) {
        item {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSectionTitle("COPIA DE FAVORITOS")
        }
        item {
            SettingsActionItem(
                title = "Guardar favoritos",
                subtitle = "Guarda tus favoritos y su orden en un archivo",
                buttonText = "Guardar",
                onClick = backup.save
            )
        }
        item {
            SettingsActionItem(
                title = "Recuperar favoritos",
                subtitle = "Añade los favoritos de una copia guardada",
                buttonText = "Recuperar",
                onClick = backup.recover
            )
        }
    }
}

@Composable
private fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        color = TvCyanAccent,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        letterSpacing = 0.5.sp
    )
}

@Composable
private fun SettingsToggleItem(
    title: String,
    subtitle: String,
    isChecked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    TvFocusableCard(
        onClick = { onToggle(!isChecked) },
        modifier = Modifier.fillMaxWidth()
    ) { isFocused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = TvTextPrimary,
                    fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = TvTextSecondary,
                    fontSize = 12.sp
                )
            }

            Switch(
                checked = isChecked,
                onCheckedChange = null, // the whole card is the button: no second stop for the remote
                colors = SwitchDefaults.colors(
                    checkedThumbColor = TvBackgroundDark,
                    checkedTrackColor = TvCyanAccent,
                    uncheckedThumbColor = TvTextSecondary,
                    uncheckedTrackColor = TvSurfaceElevated
                )
            )
        }
    }
}

@Composable
private fun SettingsOptionsItem(
    title: String,
    subtitle: String,
    currentValue: String,
    options: List<String>,
    onSelect: (String) -> Unit
) {
    TvFocusableCard(
        onClick = {
            val nextIdx = (options.indexOf(currentValue) + 1) % options.size
            onSelect(options[nextIdx])
        },
        modifier = Modifier.fillMaxWidth()
    ) { isFocused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = TvTextPrimary,
                    fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = TvTextSecondary,
                    fontSize = 12.sp
                )
            }

            Text(
                text = currentValue,
                color = TvCyanAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun SettingsActionItem(
    title: String,
    subtitle: String,
    buttonText: String,
    onClick: () -> Unit
) {
    TvFocusableCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) { isFocused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = TvTextPrimary,
                    fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = TvTextSecondary,
                    fontSize = 12.sp
                )
            }

            TvButton(
                text = buttonText,
                onClick = onClick,
                isPrimary = isFocused
            )
        }
    }
}

package app.horizonremote

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val Bg = Color(0xFF000000)
private val Panel = Color(0xFF1C1C1E)
private val Panel2 = Color(0xFF2C2C2E)
private val BtnPressed = Color(0xFF48484A)
private val Blue = Color(0xFF0A84FF)
private val Green = Color(0xFF30D158)
private val Red = Color(0xFFFF453A)
private val Muted = Color(0xFF8E8E93)

val LocalHaptics = compositionLocalOf { true }

@Composable
fun HorizonTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Blue,
            onPrimary = Color.White,
            background = Bg,
            onBackground = Color.White,
            surface = Panel,
            onSurface = Color.White,
            surfaceVariant = Panel2,
            onSurfaceVariant = Muted,
        ),
        content = content,
    )
}

// ---------------------------------------------------------------------------------------------
// Root screen
// ---------------------------------------------------------------------------------------------

@Composable
fun RemoteApp(vm: RemoteViewModel) {
    val ui by vm.state.collectAsState()
    var showSource by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showSave by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Preset?>(null) }

    val pic = ui.picture
    val onStorage = pic?.source == "E_INPUT_SOURCE_STORAGE"

    CompositionLocalProvider(LocalHaptics provides ui.haptics) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Horizon Remote", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text(
                            subtitle(ui),
                            fontSize = 13.sp,
                            color = if (ui.connected || ui.checking) Muted else Red,
                        )
                    }
                    HeaderButton(label = "Settings", onClick = { showSettings = true }) {
                        Text("⚙", fontSize = 20.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    HeaderButton(label = "Choose source", enabled = ui.connected && !ui.busy, onClick = { showSource = true }) {
                        Text("⇄", fontSize = 20.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    HeaderButton(label = "Power", enabled = ui.connected && ui.authorized, onClick = { vm.power() }) {
                        PowerIcon(if (ui.connected && ui.authorized) Red else Muted)
                    }
                }

                if (!ui.connected && !ui.checking) {
                    Card {
                        Text("Can't reach the projector", fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Looking for ${ui.hostText}. Check that the projector is on, the bridge is installed, and your phone is on the same Wi-Fi. You can change the address or search for it in Settings.",
                            fontSize = 13.sp,
                            color = Muted,
                        )
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { showSettings = true }) { Text("Open settings") }
                    }
                }

                val err = ui.error
                if (err != null) {
                    Card {
                        Text("Error", fontWeight = FontWeight.SemiBold, color = Red)
                        Spacer(Modifier.height(4.dp))
                        Text(err, fontSize = 13.sp)
                        TextButton(onClick = { vm.dismissError() }) { Text("Dismiss") }
                    }
                }

                if (ui.authorized) {
                    RemoteCard(onKey = { vm.sendKey(it) })
                } else {
                    Card {
                        Text("Remote needs access", fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Tap Authorize. A one-time prompt appears on the projector — accept it with the physical remote (choose \"Always allow\").",
                            fontSize = 13.sp,
                            color = Muted,
                        )
                        Spacer(Modifier.height(10.dp))
                        TextButton(
                            onClick = { vm.authorize() },
                            enabled = !ui.authorizing && ui.connected,
                        ) {
                            Text(if (ui.authorizing) "Waiting for Allow on TV…" else "Authorize")
                        }
                    }
                }

                // Display settings
                Card {
                    Text("Display settings", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Section(
                            title = "Presets",
                            actions = {
                                SmallAction("+", enabled = ui.connected && !ui.busy && pic != null) { showSave = true }
                            },
                        ) {
                            if (ui.presets.isEmpty()) {
                                MutedText("No presets yet. Tune the sliders, then tap + to save.")
                            } else {
                                ui.presets.forEach { p ->
                                    PresetRow(
                                        preset = p,
                                        enabled = ui.connected && !ui.busy,
                                        onApply = { vm.applyPreset(p.id) },
                                        onSync = { vm.syncPreset(p.id) },
                                        onDelete = { deleteTarget = p },
                                    )
                                }
                            }
                        }

                        Section(
                            title = "White balance",
                            actions = {
                                SmallAction("↻", enabled = ui.connected && !ui.busy && !onStorage && pic != null) {
                                    vm.resetPicture()
                                }
                            },
                        ) {
                            PictureSliders(
                                keys = listOf(
                                    Triple("wbRed", "Red gain", Red),
                                    Triple("wbGreen", "Green gain", Green),
                                    Triple("wbBlue", "Blue gain", Blue),
                                ),
                                pic = pic,
                                onStorage = onStorage,
                                enabled = ui.connected,
                                onCommit = { k, v -> vm.setKnob(k, v) },
                            )
                        }

                        Section(title = "Picture") {
                            PictureSliders(
                                keys = listOf(
                                    Triple("brightness", "Brightness", Color(0xFFF5F5F7)),
                                    Triple("contrast", "Contrast", Color(0xFFF5F5F7)),
                                    Triple("saturation", "Saturation", Color(0xFFF5F5F7)),
                                    Triple("sharpness", "Sharpness", Color(0xFFF5F5F7)),
                                    Triple("hue", "Hue", Color(0xFFF5F5F7)),
                                ),
                                pic = pic,
                                onStorage = onStorage,
                                enabled = ui.connected,
                                onCommit = { k, v -> vm.setKnob(k, v) },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }

        if (showSource) {
            SourceDialog(
                ui = ui,
                onPick = { to ->
                    showSource = false
                    vm.switchInput(to)
                },
                onClose = { showSource = false },
            )
        }

        if (showSave) {
            var name by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showSave = false },
                title = { Text("Save preset") },
                text = {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Preset name") },
                        singleLine = true,
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = name.isNotBlank(),
                        onClick = {
                            vm.savePreset(name)
                            showSave = false
                        },
                    ) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { showSave = false }) { Text("Cancel") } },
            )
        }

        val toDelete = deleteTarget
        if (toDelete != null) {
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text("Delete preset") },
                text = { Text("Delete \"${toDelete.name}\"?") },
                confirmButton = {
                    TextButton(onClick = {
                        vm.deletePreset(toDelete.id)
                        deleteTarget = null
                    }) { Text("Delete", color = Red) }
                },
                dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
            )
        }

        if (showSettings) {
            SettingsDialog(ui = ui, vm = vm, onClose = { showSettings = false })
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Remote
// ---------------------------------------------------------------------------------------------

@Composable
private fun RemoteCard(onKey: (Int) -> Unit) {
    Card {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                RemoteKey("Settings", Keys.XGIMI_SETTINGS, onKey, repeat = false) { Glyph("⚙") }
                RemoteKey("Assistant", Keys.ASSIST, onKey, repeat = false) { AssistantDots() }
                RemoteKey("Auto focus", Keys.XGIMI_AUTOFOCUS, onKey, repeat = false) { Glyph("◎") }
            }

            DPad(onKey)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                RemoteKey("Back", Keys.BACK, onKey, repeat = false) { Glyph("↩") }
                RemoteKey("Menu", Keys.MENU, onKey, repeat = false) { Glyph("☰") }
                RemoteKey("Home", Keys.HOME, onKey, repeat = false) { Glyph("⌂") }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HoldButton(
                    label = "Volume down",
                    onPress = { onKey(Keys.VOLUME_DOWN) },
                    modifier = Modifier.size(width = 92.dp, height = 56.dp),
                    shape = RoundedCornerShape(28.dp),
                ) { Glyph("−", 26) }
                RemoteKey("Mute", Keys.VOLUME_MUTE, onKey, repeat = false) { Glyph("🔇") }
                HoldButton(
                    label = "Volume up",
                    onPress = { onKey(Keys.VOLUME_UP) },
                    modifier = Modifier.size(width = 92.dp, height = 56.dp),
                    shape = RoundedCornerShape(28.dp),
                ) { Glyph("+", 26) }
            }
        }
    }
}

@Composable
private fun RemoteKey(
    label: String,
    key: Int,
    onKey: (Int) -> Unit,
    repeat: Boolean,
    content: @Composable BoxScope.() -> Unit,
) {
    HoldButton(
        label = label,
        onPress = { onKey(key) },
        modifier = Modifier.size(60.dp),
        repeat = repeat,
        content = content,
    )
}

@Composable
private fun DPad(onKey: (Int) -> Unit) {
    Box(
        modifier = Modifier
            .size(248.dp)
            .clip(CircleShape)
            .background(Panel2),
        contentAlignment = Alignment.Center,
    ) {
        HoldButton(
            label = "Up",
            onPress = { onKey(Keys.DPAD_UP) },
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(width = 96.dp, height = 64.dp),
            shape = RoundedCornerShape(32.dp),
            idle = Color.Transparent,
        ) { Glyph("▲") }
        HoldButton(
            label = "Down",
            onPress = { onKey(Keys.DPAD_DOWN) },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(width = 96.dp, height = 64.dp),
            shape = RoundedCornerShape(32.dp),
            idle = Color.Transparent,
        ) { Glyph("▼") }
        HoldButton(
            label = "Left",
            onPress = { onKey(Keys.DPAD_LEFT) },
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp).size(width = 64.dp, height = 96.dp),
            shape = RoundedCornerShape(32.dp),
            idle = Color.Transparent,
        ) { Glyph("◀") }
        HoldButton(
            label = "Right",
            onPress = { onKey(Keys.DPAD_RIGHT) },
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).size(width = 64.dp, height = 96.dp),
            shape = RoundedCornerShape(32.dp),
            idle = Color.Transparent,
        ) { Glyph("▶") }
        HoldButton(
            label = "OK",
            onPress = { onKey(Keys.DPAD_CENTER) },
            modifier = Modifier.size(92.dp),
            repeat = false,
            idle = Panel,
        ) { Text("OK", fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
    }
}

/**
 * A button that fires once on press and, if [repeat] is set, keeps firing while held
 * (380 ms initial delay, then every 80 ms) — like the physical remote's auto-repeat.
 */
@Composable
private fun HoldButton(
    label: String,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    repeat: Boolean = true,
    shape: Shape = CircleShape,
    idle: Color = Panel2,
    content: @Composable BoxScope.() -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val hapticsOn by rememberUpdatedState(LocalHaptics.current)
    val latest by rememberUpdatedState(onPress)

    Box(
        modifier = modifier
            .clip(shape)
            .background(if (pressed) BtnPressed else idle)
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .pointerInput(repeat) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        if (hapticsOn) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        latest()
                        val job = if (repeat) {
                            scope.launch {
                                delay(380)
                                while (true) {
                                    latest()
                                    delay(80)
                                }
                            }
                        } else {
                            null
                        }
                        try {
                            tryAwaitRelease()
                        } finally {
                            job?.cancel()
                            pressed = false
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun Glyph(text: String, size: Int = 20) {
    Text(text, fontSize = size.sp, textAlign = TextAlign.Center)
}

@Composable
private fun AssistantDots() {
    Canvas(Modifier.size(22.dp)) {
        val r = size.minDimension * 0.14f
        val d = size.minDimension * 0.3f
        val c = center
        drawCircle(Blue, r, Offset(c.x - d, c.y))
        drawCircle(Green, r, Offset(c.x + d, c.y))
        drawCircle(Red, r, Offset(c.x, c.y - d))
        drawCircle(Color(0xFFFFD60A), r, Offset(c.x, c.y + d))
    }
}

@Composable
private fun PowerIcon(color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val s = size.minDimension
        val w = s * 0.11f
        drawArc(
            color = color,
            startAngle = -60f,
            sweepAngle = 300f,
            useCenter = false,
            topLeft = Offset(s * 0.12f, s * 0.18f),
            size = Size(s * 0.76f, s * 0.76f),
            style = Stroke(width = w, cap = StrokeCap.Round),
        )
        drawLine(
            color = color,
            start = Offset(s / 2f, s * 0.06f),
            end = Offset(s / 2f, s * 0.5f),
            strokeWidth = w,
            cap = StrokeCap.Round,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Display settings pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun PictureSliders(
    keys: List<Triple<String, String, Color>>,
    pic: Picture?,
    onStorage: Boolean,
    enabled: Boolean,
    onCommit: (String, Int) -> Unit,
) {
    when {
        pic == null -> MutedText("Loading…")
        onStorage -> MutedText("Not applicable on Apps. Switch to HDMI to adjust.")
        else -> keys.forEach { (field, label, accent) ->
            LabeledSlider(
                label = label,
                accent = accent,
                value = pic.values[field] ?: 50,
                enabled = enabled,
                onCommit = { onCommit(field, it) },
            )
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    accent: Color,
    value: Int,
    enabled: Boolean,
    onCommit: (Int) -> Unit,
) {
    var local by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(local.roundToInt().toString(), fontSize = 14.sp, color = accent)
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onCommit(local.roundToInt()) },
            valueRange = 0f..100f,
            enabled = enabled,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
        )
    }
}

@Composable
private fun PresetRow(
    preset: Preset,
    enabled: Boolean,
    onApply: () -> Unit,
    onSync: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onApply)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(presetDot(preset.values)),
        )
        Spacer(Modifier.width(10.dp))
        Text(preset.name, modifier = Modifier.weight(1f), fontSize = 15.sp)
        if (preset.builtin) {
            Text("built-in", fontSize = 12.sp, color = Muted)
        } else {
            SmallAction("↻", enabled = enabled, onClick = onSync)
            SmallAction("×", enabled = enabled, danger = true, onClick = onDelete)
        }
    }
}

private fun presetDot(values: Map<String, Int>): Color {
    fun channel(key: String): Float {
        val n = (values[key] ?: 50).coerceIn(0, 100)
        return (80f + n / 100f * 175f) / 255f
    }
    return Color(channel("wbRed"), channel("wbGreen"), channel("wbBlue"))
}

@Composable
private fun SourceDialog(ui: UiState, onPick: (String) -> Unit, onClose: () -> Unit) {
    val current = ui.picture?.source
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Source") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SourceRow("Apps", "Android TV", current == "E_INPUT_SOURCE_STORAGE") { onPick("STORAGE") }
                for (port in 1..2) {
                    val named = ui.inputs.firstOrNull { it.port == port }?.label
                    SourceRow(
                        title = named ?: "HDMI $port",
                        subtitle = if (named != null) "HDMI $port" else "",
                        active = current == "E_INPUT_SOURCE_HDMI$port",
                    ) { onPick("HDMI$port") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

@Composable
private fun SourceRow(title: String, subtitle: String, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) Blue.copy(alpha = 0.25f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), fontSize = 16.sp)
        if (subtitle.isNotEmpty()) Text(subtitle, fontSize = 12.sp, color = Muted)
    }
}

@Composable
private fun SettingsDialog(ui: UiState, vm: RemoteViewModel, onClose: () -> Unit) {
    var host by remember { mutableStateOf(ui.hostText) }
    // Discovery (or any other change) updates the saved address; mirror it into the field.
    LaunchedEffect(ui.hostText) { host = ui.hostText }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Projector address") },
                    supportingText = { Text("e.g. xgimi.local or 192.168.0.55") },
                    singleLine = true,
                )
                TextButton(onClick = { vm.findProjector() }, enabled = !ui.discovering) {
                    Text(if (ui.discovering) "Searching…" else "Find projector on Wi-Fi")
                }
                SwitchRow("Use phone volume buttons", ui.volumeKeys) { vm.setVolumeKeys(it) }
                SwitchRow("Vibrate on button press", ui.haptics) { vm.setHaptics(it) }
                Text(
                    "Independent app, not affiliated with XGIMI. Needs the xgimi-bridge app running on the projector.",
                    fontSize = 12.sp,
                    color = Muted,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (host.isNotBlank() && host.trim() != ui.hostText) vm.setHost(host)
                onClose()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ---------------------------------------------------------------------------------------------
// Small building blocks
// ---------------------------------------------------------------------------------------------

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Panel)
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun Section(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Panel2)
            .padding(horizontal = 14.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            actions()
            Text(if (open) "▾" else "▸", color = Muted, modifier = Modifier.padding(start = 6.dp))
        }
        if (open) {
            content()
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun MutedText(text: String) {
    Text(text, fontSize = 13.sp, color = Muted, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun SmallAction(
    text: String,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 20.sp,
            color = when {
                !enabled -> Muted
                danger -> Red
                else -> Blue
            },
        )
    }
}

@Composable
private fun HeaderButton(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Panel2)
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

private fun subtitle(ui: UiState): String {
    if (ui.checking) return "Connecting…"
    if (!ui.connected) return "Disconnected"
    val pic = ui.picture ?: return "Connected"
    val src = pic.source
    val label = when {
        src == null -> ""
        src == "E_INPUT_SOURCE_STORAGE" -> "Android TV"
        src.startsWith("E_INPUT_SOURCE_HDMI") -> {
            val port = src.removePrefix("E_INPUT_SOURCE_HDMI").toIntOrNull()
            if (port == null) src else (ui.inputs.firstOrNull { it.port == port }?.label ?: "HDMI $port")
        }
        else -> src
    }
    val mode = pic.pictureMode?.let { PICTURE_MODES[it] }
    val base = when {
        label.isEmpty() -> mode ?: "Connected"
        mode != null -> "$label ($mode)"
        else -> label
    }
    return if (ui.busy) "$base · sending" else base
}

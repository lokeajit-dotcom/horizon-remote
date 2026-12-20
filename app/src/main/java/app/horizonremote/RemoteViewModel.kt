package app.horizonremote

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Android keycodes the bridge understands (same ones the bridge's own web remote uses). */
object Keys {
    const val BACK = 4
    const val HOME = 3
    const val MENU = 82
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val VOLUME_UP = 24
    const val VOLUME_DOWN = 25
    const val VOLUME_MUTE = 164
    const val ASSIST = 219

    // Xgimi-specific keycodes (Horizon Pro firmware)
    const val XGIMI_AUTOFOCUS = 2099
    const val XGIMI_POWER = 2100
    const val XGIMI_SETTINGS = 2101
}

/** Picture values the bridge exposes, keyed by the field names in /api/picture and presets. */
val PICTURE_KEYS = listOf(
    "wbRed", "wbGreen", "wbBlue",
    "brightness", "contrast", "saturation", "sharpness", "hue",
)

/** Field name -> endpoint name for POST /api/picture/<knob>. */
val KNOB_ENDPOINTS = mapOf(
    "wbRed" to "wb-red",
    "wbGreen" to "wb-green",
    "wbBlue" to "wb-blue",
    "brightness" to "brightness",
    "contrast" to "contrast",
    "saturation" to "saturation",
    "sharpness" to "sharpness",
    "hue" to "hue",
)

val PICTURE_MODES = mapOf(1 to "Movie", 9 to "Football", 6 to "Office", 4 to "Game", 3 to "User")

data class Picture(
    val values: Map<String, Int> = emptyMap(),
    val source: String? = null,
    val pictureMode: Int? = null,
)

data class Preset(
    val id: String,
    val name: String,
    val builtin: Boolean,
    val values: Map<String, Int>,
)

data class HdmiInput(val port: Int, val label: String)

data class UiState(
    val hostText: String = "xgimi.local",
    val connected: Boolean = false,
    val checking: Boolean = true,
    val authorized: Boolean = true,
    val authorizing: Boolean = false,
    val picture: Picture? = null,
    val inputs: List<HdmiInput> = emptyList(),
    val presets: List<Preset> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
    val discovering: Boolean = false,
    val volumeKeys: Boolean = true,
    val haptics: Boolean = true,
)

class RemoteViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("remote", Context.MODE_PRIVATE)
    private val client: BridgeClient
    private val discovery = Discovery(app)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    // Key presses go through a small queue that drops the oldest entry when full, so holding a
    // button can never build up a backlog of stale requests.
    private val keyChannel = Channel<Int>(capacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var pollJob: Job? = null
    private var authJob: Job? = null

    init {
        val saved = prefs.getString("host", "xgimi.local") ?: "xgimi.local"
        val (h, p) = parseHostPort(saved)
        client = BridgeClient(h, p)
        _state.update {
            it.copy(
                hostText = saved,
                volumeKeys = prefs.getBoolean("volumeKeys", true),
                haptics = prefs.getBoolean("haptics", true),
            )
        }
        viewModelScope.launch { runKeyWorker() }
    }

    // ---- lifecycle -------------------------------------------------------------------------

    fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (isActive) {
                refresh()
                delay(if (_state.value.connected) 5000L else 1500L)
            }
        }
    }

    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    fun interceptVolumeKeys(): Boolean {
        val s = _state.value
        return s.volumeKeys && s.connected && s.authorized
    }

    // ---- keys ------------------------------------------------------------------------------

    fun sendKey(code: Int) {
        keyChannel.trySend(code)
    }

    fun power() {
        viewModelScope.launch {
            try {
                client.post("/api/adb/keyevent/${Keys.XGIMI_POWER}", null, 3000)
            } catch (e: Exception) {
                handleFailure(e)
            }
        }
    }

    private suspend fun runKeyWorker() {
        for (code in keyChannel) {
            try {
                client.post("/api/adb/keyevent/$code", null, 1500)
            } catch (e: Exception) {
                handleFailure(e)
            }
        }
    }

    // ---- polling / state -------------------------------------------------------------------

    private suspend fun refresh() {
        try {
            client.get("/api/state")
            val wasConnected = _state.value.connected
            _state.update { it.copy(connected = true, checking = false, error = if (wasConnected) it.error else null) }

            try {
                val presets = parsePresets(client.get("/api/presets"))
                _state.update { it.copy(presets = presets) }
            } catch (e: Exception) {
                if (e is IOException) throw e
            }
            try {
                val inputs = parseInputs(client.get("/api/inputs"))
                _state.update { it.copy(inputs = inputs) }
            } catch (e: Exception) {
                if (e is IOException) throw e
            }
            try {
                val auth = JSONObject(client.get("/api/adb/status")).optBoolean("authorized", true)
                _state.update { it.copy(authorized = auth) }
            } catch (e: Exception) {
                if (e is IOException) throw e
            }
            if (!wasConnected || _state.value.picture == null) loadPicture()
        } catch (e: IOException) {
            _state.update { it.copy(connected = false, checking = false) }
        } catch (e: Exception) {
            // The bridge answered but something was unexpected; stay connected.
            _state.update { it.copy(checking = false) }
        }
    }

    private suspend fun loadPicture() {
        try {
            val p = parsePicture(client.get("/api/picture"))
            _state.update { it.copy(picture = p) }
        } catch (e: Exception) {
            if (e is IOException) throw e
        }
    }

    // ---- picture ---------------------------------------------------------------------------

    fun setKnob(field: String, value: Int) {
        val ep = KNOB_ENDPOINTS[field] ?: return
        // Optimistic: the bridge's getter for these values is unreliable, so trust what we wrote.
        _state.update { s ->
            val pic = s.picture ?: return@update s
            s.copy(picture = pic.copy(values = pic.values + (field to value)))
        }
        viewModelScope.launch {
            busy(true)
            try {
                client.post("/api/picture/$ep", JSONObject().put("value", value), 3000)
            } catch (e: Exception) {
                handleFailure(e)
            } finally {
                busy(false)
            }
        }
    }

    fun resetPicture() {
        viewModelScope.launch {
            busy(true)
            try {
                val mode = _state.value.picture?.pictureMode ?: 0
                client.post(
                    "/api/picture/reset",
                    JSONObject().put("mode", mode).put("force", false),
                    8000,
                )
                loadPicture()
            } catch (e: Exception) {
                handleFailure(e)
            } finally {
                busy(false)
            }
        }
    }

    fun switchInput(to: String) {
        viewModelScope.launch {
            busy(true)
            try {
                client.post("/api/input", JSONObject().put("to", to), 4000)
                val aidlSource = when (to) {
                    "STORAGE" -> "E_INPUT_SOURCE_STORAGE"
                    "HDMI1" -> "E_INPUT_SOURCE_HDMI1"
                    "HDMI2" -> "E_INPUT_SOURCE_HDMI2"
                    "HDMI3" -> "E_INPUT_SOURCE_HDMI3"
                    else -> null
                }
                try {
                    val p = parsePicture(client.get("/api/picture"))
                    _state.update {
                        it.copy(picture = if (aidlSource != null) p.copy(source = aidlSource) else p)
                    }
                } catch (e: Exception) {
                    if (aidlSource != null) {
                        _state.update { s ->
                            val pic = s.picture
                            if (pic == null) s else s.copy(picture = pic.copy(source = aidlSource))
                        }
                    }
                }
            } catch (e: Exception) {
                handleFailure(e)
            } finally {
                busy(false)
            }
        }
    }

    // ---- presets ---------------------------------------------------------------------------

    fun applyPreset(id: String) {
        val preset = _state.value.presets.firstOrNull { it.id == id }
        viewModelScope.launch {
            busy(true)
            try {
                client.post("/api/presets/$id/apply", null, 8000)
                if (preset != null) {
                    _state.update { s ->
                        val pic = s.picture
                        if (pic == null) s else s.copy(picture = pic.copy(values = pic.values + preset.values))
                    }
                }
            } catch (e: Exception) {
                handleFailure(e)
            } finally {
                busy(false)
            }
        }
    }

    fun savePreset(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            busy(true)
            try {
                client.post("/api/presets", JSONObject().put("name", clean), 5000)
                _state.update { it.copy(presets = parsePresets(client.get("/api/presets"))) }
            } catch (e: Exception) {
                handleFailure(e)
            } finally {
                busy(false)
            }
        }
    }

    fun syncPreset(id: String) {
        viewModelScope.launch {
            busy(true)
            try {
                client.post("/api/presets/$id/sync", null, 5000)
                _state.update { it.copy(presets = parsePresets(client.get("/api/presets"))) }
            } catch (e: Exception) {
                handleFailure(e)
            } finally {
                busy(false)
            }
        }
    }

    fun deletePreset(id: String) {
        viewModelScope.launch {
            busy(true)
            try {
                client.call("DELETE", "/api/presets/$id", null, 5000)
                _state.update { it.copy(presets = parsePresets(client.get("/api/presets"))) }
            } catch (e: Exception) {
                handleFailure(e)
            } finally {
                busy(false)
            }
        }
    }

    // ---- first-run ADB authorization -------------------------------------------------------

    fun authorize() {
        if (authJob?.isActive == true) return
        authJob = viewModelScope.launch {
            _state.update { it.copy(authorizing = true) }
            // The authorize call blocks until the user taps Allow on the projector, so run it
            // in the background and poll the status endpoint to flip the UI as soon as it lands.
            val request = async {
                try {
                    client.post("/api/adb/authorize", null, 90_000)
                    null
                } catch (e: Exception) {
                    e
                }
            }
            var ok = false
            while (isActive && !ok) {
                delay(1000)
                ok = try {
                    JSONObject(client.get("/api/adb/status", 2000)).optBoolean("authorized", false)
                } catch (e: Exception) {
                    false
                }
                if (!ok && request.isCompleted) break
            }
            if (!ok) {
                val err = if (request.isCompleted) request.await() else null
                if (err != null) handleFailure(err)
            }
            _state.update { it.copy(authorized = ok || it.authorized, authorizing = false) }
        }
    }

    // ---- settings --------------------------------------------------------------------------

    fun setHost(text: String) {
        val clean = text.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        if (clean.isEmpty()) return
        val (h, p) = parseHostPort(clean)
        client.host = h
        client.port = p
        prefs.edit().putString("host", clean).apply()
        _state.update { it.copy(hostText = clean, connected = false, checking = true, picture = null) }
    }

    fun setVolumeKeys(on: Boolean) {
        prefs.edit().putBoolean("volumeKeys", on).apply()
        _state.update { it.copy(volumeKeys = on) }
    }

    fun setHaptics(on: Boolean) {
        prefs.edit().putBoolean("haptics", on).apply()
        _state.update { it.copy(haptics = on) }
    }

    fun findProjector() {
        if (_state.value.discovering) return
        viewModelScope.launch {
            _state.update { it.copy(discovering = true) }
            val found = withTimeoutOrNull(10_000L) { discovery.find() }
            _state.update { it.copy(discovering = false) }
            if (found != null) {
                setHost(found)
            } else {
                _state.update {
                    it.copy(error = "Couldn't find the projector. Make sure the bridge is running and your phone is on the same Wi-Fi, or enter its IP address in Settings.")
                }
            }
        }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    // ---- helpers ---------------------------------------------------------------------------

    private fun busy(on: Boolean) {
        _state.update { it.copy(busy = on) }
    }

    private fun handleFailure(e: Throwable) {
        if (e is CancellationException) return
        if (e is IOException) {
            _state.update { it.copy(connected = false) }
        } else {
            _state.update { it.copy(error = e.message ?: e.toString()) }
        }
    }
}

// ---- parsing ---------------------------------------------------------------------------------

private fun parseHostPort(input: String): Pair<String, Int> {
    val idx = input.lastIndexOf(':')
    if (idx > 0 && input.indexOf(':') == idx) {
        val port = input.substring(idx + 1).toIntOrNull()
        if (port != null) return input.substring(0, idx) to port
    }
    return input to 8080
}

private fun parsePicture(json: String): Picture {
    val o = JSONObject(json)
    val values = HashMap<String, Int>()
    for (k in PICTURE_KEYS) {
        if (o.has(k) && !o.isNull(k)) values[k] = o.optInt(k, 50)
    }
    val source = if (o.has("currentInputSource") && !o.isNull("currentInputSource")) {
        o.optString("currentInputSource")
    } else {
        null
    }
    val mode = if (o.has("pictureMode") && !o.isNull("pictureMode")) o.optInt("pictureMode") else null
    return Picture(values, source, mode)
}

private fun parsePresets(json: String): List<Preset> {
    val arr = JSONArray(json)
    val out = ArrayList<Preset>()
    for (i in 0 until arr.length()) {
        val p = arr.optJSONObject(i) ?: continue
        val vals = HashMap<String, Int>()
        val v = p.optJSONObject("values")
        if (v != null) {
            for (k in PICTURE_KEYS) {
                if (v.has(k) && !v.isNull(k)) vals[k] = v.optInt(k)
            }
        }
        out.add(Preset(p.optString("id"), p.optString("name"), p.optBoolean("builtin", false), vals))
    }
    return out
}

private fun parseInputs(json: String): List<HdmiInput> {
    val arr = JSONArray(json)
    val out = ArrayList<HdmiInput>()
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val port = o.optInt("hdmiPortId", -1)
        if (port < 0) continue
        val name = o.optString("displayName", "").ifEmpty { o.optString("label", "") }
        if (name.isNotEmpty() && name != "null") out.add(HdmiInput(port, name))
    }
    return out
}

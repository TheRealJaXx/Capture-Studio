package com.example.net

import org.json.JSONArray
import org.json.JSONObject

/**
 * Protocol constants and JSON message serializers/deserializers for Capture Studio Control Link.
 */
object Protocol {
    const val CONTROL_PORT = 45454
    const val AUDIO_UDP_PORT = 45455
    const val SERVICE_TYPE = "_capturestudio._tcp."
    const val SERVICE_NAME_PREFIX = "CaptureStudioFeed"

    // Message Types
    const val TYPE_HELLO = "hello"
    const val TYPE_HELLO_ACK = "hello_ack"
    const val TYPE_STATE = "state"
    const val TYPE_SET_GAIN = "set_gain"
    const val TYPE_SET_MUTE = "set_mute"
    const val TYPE_BUTTON = "button"
    const val TYPE_METER = "meter"
    const val TYPE_PING = "ping"
    const val TYPE_PONG = "pong"
    const val TYPE_AUDIO_START = "audio_start"
    const val TYPE_AUDIO_STOP = "audio_stop"
    const val TYPE_SET_LOCAL_MONITOR = "set_local_monitor"
    const val TYPE_COMMAND = "cmd"
    const val TYPE_CMD_ACK = "cmd_ack"

    // Sources
    const val SRC_MIC = "mic"
    const val SRC_CAPTURE = "capture"

    data class SourceMeter(
        val rms: Float = -60f,
        val peak: Float = -60f
    ) {
        companion object {
            val SILENCE = SourceMeter(-60f, -60f)
        }
    }

    data class SceneSummary(
        val id: String,
        val name: String
    )

    data class CommandMessage(
        val cmdId: String,
        val action: String,
        val targetId: String? = null,
        val strArg: String? = null,
        val floatArg: Float? = null,
        val boolArg: Boolean? = null
    )

    data class CommandAck(
        val cmdId: String,
        val ok: Boolean,
        val action: String,
        val message: String = ""
    )

    data class FeedState(
        val captureGain: Float = 1.0f,
        val captureMuted: Boolean = false,
        val micGain: Float = 1.0f,
        val micMuted: Boolean = false,
        val micAvailable: Boolean = true,
        val localMonitor: Boolean = true,
        val audioStreaming: Boolean = false,
        val buttonLabels: List<String> = listOf(
            "Button 1", "Button 2", "Button 3", "Button 4", "Button 5", "Button 6"
        ),
        // Studio production state (authoritative on Main device, synced to Remote)
        val activeSceneId: String = "scene_gameplay",
        val activeSceneName: String = "Gameplay",
        val scenes: List<SceneSummary> = emptyList(),
        val hdmiVisible: Boolean = true,
        val cameraVisible: Boolean = false,
        val cameraFront: Boolean = false,
        val overlayVisible: Boolean = false,
        val logoVisible: Boolean = false,
        val textOverlayVisible: Boolean = false,
        val backdropVisible: Boolean = false,
        val isRecording: Boolean = false,
        val recordingDurationSec: Long = 0L,
        val isStreaming: Boolean = false,
        val streamStatusText: String = "Offline",
        val enhancementEnabled: Boolean = false,
        val programFullscreen: Boolean = false,
        val scaleModeFill: Boolean = false
    )

    fun createHelloMessage(pin: String, token: String?): String {
        return JSONObject().apply {
            put("t", TYPE_HELLO)
            put("pin", pin)
            token?.let { put("token", it) }
        }.toString()
    }

    fun createHelloAckMessage(ok: Boolean, token: String?, error: String?): String {
        return JSONObject().apply {
            put("t", TYPE_HELLO_ACK)
            put("ok", ok)
            token?.let { put("token", it) }
            error?.let { put("error", it) }
        }.toString()
    }

    fun createStateMessage(state: FeedState): String {
        return JSONObject().apply {
            put("t", TYPE_STATE)
            put("captureGain", state.captureGain.toDouble())
            put("captureMuted", state.captureMuted)
            put("micGain", state.micGain.toDouble())
            put("micMuted", state.micMuted)
            put("micAvailable", state.micAvailable)
            put("localMonitor", state.localMonitor)
            put("audioStreaming", state.audioStreaming)
            val arr = JSONArray()
            state.buttonLabels.forEach { arr.put(it) }
            put("buttonLabels", arr)
            put("activeSceneId", state.activeSceneId)
            put("activeSceneName", state.activeSceneName)
            val scenesArr = JSONArray()
            state.scenes.forEach { s ->
                scenesArr.put(JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                })
            }
            put("scenes", scenesArr)
            put("hdmiVisible", state.hdmiVisible)
            put("cameraVisible", state.cameraVisible)
            put("cameraFront", state.cameraFront)
            put("overlayVisible", state.overlayVisible)
            put("logoVisible", state.logoVisible)
            put("textOverlayVisible", state.textOverlayVisible)
            put("backdropVisible", state.backdropVisible)
            put("isRecording", state.isRecording)
            put("recordingDurationSec", state.recordingDurationSec)
            put("isStreaming", state.isStreaming)
            put("streamStatusText", state.streamStatusText)
            put("enhancementEnabled", state.enhancementEnabled)
            put("programFullscreen", state.programFullscreen)
            put("scaleModeFill", state.scaleModeFill)
        }.toString()
    }

    fun parseStateMessage(json: JSONObject): FeedState {
        val buttonLabels = mutableListOf<String>()
        if (json.has("buttonLabels")) {
            val arr = json.getJSONArray("buttonLabels")
            for (i in 0 until arr.length()) {
                buttonLabels.add(arr.getString(i))
            }
        } else {
            buttonLabels.addAll(listOf("Button 1", "Button 2", "Button 3", "Button 4", "Button 5", "Button 6"))
        }

        val scenes = mutableListOf<SceneSummary>()
        val scenesArr = json.optJSONArray("scenes")
        if (scenesArr != null) {
            for (i in 0 until scenesArr.length()) {
                val obj = scenesArr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "")
                val name = obj.optString("name", "")
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    scenes.add(SceneSummary(id = id, name = name))
                }
            }
        }

        return FeedState(
            captureGain = json.optDouble("captureGain", 1.0).toFloat(),
            captureMuted = json.optBoolean("captureMuted", false),
            micGain = json.optDouble("micGain", 1.0).toFloat(),
            micMuted = json.optBoolean("micMuted", false),
            micAvailable = json.optBoolean("micAvailable", true),
            localMonitor = json.optBoolean("localMonitor", true),
            audioStreaming = json.optBoolean("audioStreaming", false),
            buttonLabels = buttonLabels,
            activeSceneId = json.optString("activeSceneId", "scene_gameplay"),
            activeSceneName = json.optString("activeSceneName", "Gameplay"),
            scenes = scenes,
            hdmiVisible = json.optBoolean("hdmiVisible", true),
            cameraVisible = json.optBoolean("cameraVisible", false),
            cameraFront = json.optBoolean("cameraFront", false),
            overlayVisible = json.optBoolean("overlayVisible", false),
            logoVisible = json.optBoolean("logoVisible", false),
            textOverlayVisible = json.optBoolean("textOverlayVisible", false),
            backdropVisible = json.optBoolean("backdropVisible", false),
            isRecording = json.optBoolean("isRecording", false),
            recordingDurationSec = json.optLong("recordingDurationSec", 0L),
            isStreaming = json.optBoolean("isStreaming", false),
            streamStatusText = json.optString("streamStatusText", "Offline"),
            enhancementEnabled = json.optBoolean("enhancementEnabled", false),
            programFullscreen = json.optBoolean("programFullscreen", false),
            scaleModeFill = json.optBoolean("scaleModeFill", false)
        )
    }

    fun createMeterMessage(mic: SourceMeter, capture: SourceMeter): String {
        return JSONObject().apply {
            put("t", TYPE_METER)
            put("mic", JSONObject().apply {
                put("rms", mic.rms.toDouble())
                put("peak", mic.peak.toDouble())
            })
            put("capture", JSONObject().apply {
                put("rms", capture.rms.toDouble())
                put("peak", capture.peak.toDouble())
            })
        }.toString()
    }

    fun parseMeterMessage(json: JSONObject): Pair<SourceMeter, SourceMeter> {
        val micObj = json.optJSONObject("mic")
        val capObj = json.optJSONObject("capture")

        val mic = if (micObj != null) {
            SourceMeter(
                rms = micObj.optDouble("rms", -60.0).toFloat(),
                peak = micObj.optDouble("peak", -60.0).toFloat()
            )
        } else SourceMeter.SILENCE

        val cap = if (capObj != null) {
            SourceMeter(
                rms = capObj.optDouble("rms", -60.0).toFloat(),
                peak = capObj.optDouble("peak", -60.0).toFloat()
            )
        } else SourceMeter.SILENCE

        return Pair(mic, cap)
    }

    fun createCommandMessage(
        cmdId: String,
        action: String,
        targetId: String? = null,
        strArg: String? = null,
        floatArg: Float? = null,
        boolArg: Boolean? = null
    ): String {
        return JSONObject().apply {
            put("t", TYPE_COMMAND)
            put("cmdId", cmdId)
            put("action", action)
            targetId?.let { put("targetId", it) }
            strArg?.let { put("strArg", it) }
            floatArg?.let { put("floatArg", it.toDouble()) }
            boolArg?.let { put("boolArg", it) }
        }.toString()
    }

    fun parseCommandMessage(json: JSONObject): CommandMessage {
        return CommandMessage(
            cmdId = json.optString("cmdId", ""),
            action = json.optString("action", ""),
            targetId = json.optString("targetId", "").takeIf { it.isNotEmpty() },
            strArg = json.optString("strArg", "").takeIf { it.isNotEmpty() },
            floatArg = if (json.has("floatArg")) json.optDouble("floatArg").toFloat() else null,
            boolArg = if (json.has("boolArg")) json.optBoolean("boolArg") else null
        )
    }

    fun createCommandAckMessage(
        cmdId: String,
        ok: Boolean,
        action: String,
        message: String = ""
    ): String {
        return JSONObject().apply {
            put("t", TYPE_CMD_ACK)
            put("cmdId", cmdId)
            put("ok", ok)
            put("action", action)
            put("message", message)
        }.toString()
    }

    fun parseCommandAckMessage(json: JSONObject): CommandAck {
        return CommandAck(
            cmdId = json.optString("cmdId", ""),
            ok = json.optBoolean("ok", false),
            action = json.optString("action", ""),
            message = json.optString("message", "")
        )
    }

    fun createSetGainMessage(src: String, value: Float): String {
        return JSONObject().apply {
            put("t", TYPE_SET_GAIN)
            put("src", src)
            put("v", value.toDouble())
        }.toString()
    }

    fun createSetMuteMessage(src: String, value: Boolean): String {
        return JSONObject().apply {
            put("t", TYPE_SET_MUTE)
            put("src", src)
            put("v", value)
        }.toString()
    }

    fun createButtonMessage(id: String): String {
        return JSONObject().apply {
            put("t", TYPE_BUTTON)
            put("id", id)
        }.toString()
    }

    fun createButtonMessage(id: Int): String {
        return createButtonMessage(id.toString())
    }

    fun createSetLocalMonitorMessage(enabled: Boolean): String {
        return JSONObject().apply {
            put("t", TYPE_SET_LOCAL_MONITOR)
            put("v", enabled)
        }.toString()
    }

    fun createAudioStartMessage(): String {
        return JSONObject().apply { put("t", TYPE_AUDIO_START) }.toString()
    }

    fun createAudioStopMessage(): String {
        return JSONObject().apply { put("t", TYPE_AUDIO_STOP) }.toString()
    }

    fun createPingMessage(): String {
        return JSONObject().apply { put("t", TYPE_PING) }.toString()
    }

    fun createPongMessage(): String {
        return JSONObject().apply { put("t", TYPE_PONG) }.toString()
    }
}

package com.example.studio

import android.content.Context
import android.util.Log
import com.example.player.ScaleMode
import com.example.ui.CameraAspectRatio
import com.example.ui.CameraLayout
import com.example.ui.CameraPipSize
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Local atomic JSON repository for OBS-style scenes and per-scene source configurations.
 */
class SceneRepository(private val storageFile: File) {

    constructor(context: Context) : this(File(context.filesDir, "studio_scenes.json"))

    companion object {
        private const val TAG = "SceneRepository"
        const val SCENE_GAMEPLAY_ID = "scene_gameplay"
        const val SCENE_STARTING_SOON_ID = "scene_starting_soon"
        const val SCENE_BRB_ID = "scene_brb"
        const val SCENE_INTERMISSION_ID = "scene_intermission"
        const val SCENE_ENDING_ID = "scene_ending"

        fun defaultScenes(): List<SceneConfig> = listOf(
            SceneConfig(
                id = SCENE_GAMEPLAY_ID,
                name = "Gameplay",
                hdmiEnabled = true,
                hdmiScaleMode = ScaleMode.FIT,
                cameraLayout = CameraLayout.OFF,
                textOverlay = TextOverlayConfig(
                    enabled = false,
                    headline = "NOW PLAYING",
                    subheadline = "Live Capture Feed",
                    position = TextPosition.BOTTOM_LEFT
                ),
                backdrop = BackdropConfig(
                    enabled = false,
                    style = BackdropStyle.SOLID_STUDIO,
                    title = "GAMEPLAY",
                    subtitle = "Live Feed Active",
                    showLiveBadge = false
                )
            ),
            SceneConfig(
                id = SCENE_STARTING_SOON_ID,
                name = "Starting Soon",
                hdmiEnabled = false,
                hdmiScaleMode = ScaleMode.FIT,
                cameraLayout = CameraLayout.OFF,
                textOverlay = TextOverlayConfig(
                    enabled = true,
                    headline = "STARTING SOON",
                    subheadline = "Grab a snack — going live shortly",
                    position = TextPosition.BOTTOM_CENTER,
                    accentColorArgb = 0xFF3B82F6
                ),
                backdrop = BackdropConfig(
                    enabled = true,
                    style = BackdropStyle.GRADIENT_BLUE,
                    title = "STREAM STARTING SOON",
                    subtitle = "Preparing audio, capture feed & overlays",
                    showLiveBadge = true
                )
            ),
            SceneConfig(
                id = SCENE_BRB_ID,
                name = "Be Right Back",
                hdmiEnabled = false,
                hdmiScaleMode = ScaleMode.FIT,
                cameraLayout = CameraLayout.OFF,
                textOverlay = TextOverlayConfig(
                    enabled = false,
                    headline = "BE RIGHT BACK",
                    subheadline = "Short break",
                    position = TextPosition.BOTTOM_CENTER,
                    accentColorArgb = 0xFFF59E0B
                ),
                backdrop = BackdropConfig(
                    enabled = true,
                    style = BackdropStyle.GRADIENT_AMBER,
                    title = "BE RIGHT BACK",
                    subtitle = "Taking a quick breather — stay tuned",
                    showLiveBadge = true
                )
            ),
            SceneConfig(
                id = SCENE_INTERMISSION_ID,
                name = "Intermission",
                hdmiEnabled = true,
                hdmiScaleMode = ScaleMode.FIT,
                cameraLayout = CameraLayout.PIP_TOP_RIGHT,
                textOverlay = TextOverlayConfig(
                    enabled = true,
                    headline = "INTERMISSION",
                    subheadline = "Next match starting soon",
                    position = TextPosition.BOTTOM_LEFT,
                    accentColorArgb = 0xFF10B981
                ),
                backdrop = BackdropConfig(
                    enabled = true,
                    style = BackdropStyle.GRADIENT_EMERALD,
                    title = "INTERMISSION",
                    subtitle = "Chat & Break",
                    showLiveBadge = true
                )
            ),
            SceneConfig(
                id = SCENE_ENDING_ID,
                name = "Ending Screen",
                hdmiEnabled = false,
                hdmiScaleMode = ScaleMode.FIT,
                cameraLayout = CameraLayout.OFF,
                textOverlay = TextOverlayConfig(
                    enabled = false,
                    headline = "THANKS FOR WATCHING",
                    subheadline = "See you next stream",
                    position = TextPosition.BOTTOM_CENTER,
                    accentColorArgb = 0xFFEF4444
                ),
                backdrop = BackdropConfig(
                    enabled = true,
                    style = BackdropStyle.GRADIENT_CRIMSON,
                    title = "THANKS FOR WATCHING",
                    subtitle = "Stream ending — follow & subscribe for more",
                    showLiveBadge = false
                )
            )
        )

        fun defaultStore(): StudioSceneStore {
            val scenes = defaultScenes()
            return StudioSceneStore(activeSceneId = scenes.first().id, scenes = scenes)
        }
    }

    fun loadStore(): StudioSceneStore {
        return try {
            if (!storageFile.exists()) {
                val initial = defaultStore()
                saveStore(initial)
                return initial
            }
            val raw = storageFile.readText()
            if (raw.isBlank()) {
                val initial = defaultStore()
                saveStore(initial)
                return initial
            }
            fromJsonString(raw)
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to load scenes JSON, falling back to defaults: ${e.message}")
            defaultStore()
        }
    }

    fun saveStore(store: StudioSceneStore) {
        try {
            storageFile.parentFile?.mkdirs()
            val temp = File(storageFile.parentFile, "${storageFile.name}.tmp")
            temp.writeText(toJsonString(store))
            if (!temp.renameTo(storageFile)) {
                storageFile.writeText(temp.readText())
                temp.delete()
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to save scenes JSON: ${e.message}")
        }
    }

    fun selectScene(store: StudioSceneStore, sceneId: String): StudioSceneStore {
        if (store.scenes.none { it.id == sceneId }) return store
        return store.copy(activeSceneId = sceneId).also { saveStore(it) }
    }

    fun createScene(store: StudioSceneStore, name: String): StudioSceneStore {
        val trimmed = name.trim().ifEmpty { "Scene ${store.scenes.size + 1}" }
        val newScene = SceneConfig(
            id = "scene_${UUID.randomUUID().toString().take(8)}",
            name = trimmed,
            hdmiEnabled = true,
            cameraLayout = CameraLayout.OFF
        )
        return store.copy(
            activeSceneId = newScene.id,
            scenes = store.scenes + newScene
        ).also { saveStore(it) }
    }

    fun renameScene(store: StudioSceneStore, sceneId: String, newName: String): StudioSceneStore {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return store
        val updated = store.scenes.map { if (it.id == sceneId) it.copy(name = trimmed) else it }
        return store.copy(scenes = updated).also { saveStore(it) }
    }

    fun duplicateScene(store: StudioSceneStore, sceneId: String): StudioSceneStore {
        val src = store.scenes.firstOrNull { it.id == sceneId } ?: return store
        val copy = src.copy(
            id = "scene_${UUID.randomUUID().toString().take(8)}",
            name = "${src.name} Copy"
        )
        val idx = store.scenes.indexOfFirst { it.id == sceneId }
        val mutable = store.scenes.toMutableList()
        mutable.add(idx + 1, copy)
        return store.copy(activeSceneId = copy.id, scenes = mutable).also { saveStore(it) }
    }

    fun deleteScene(store: StudioSceneStore, sceneId: String): StudioSceneStore {
        if (store.scenes.size <= 1) return store
        val remaining = store.scenes.filterNot { it.id == sceneId }
        if (remaining.size == store.scenes.size) return store
        val nextActive = if (store.activeSceneId == sceneId) remaining.first().id else store.activeSceneId
        return store.copy(activeSceneId = nextActive, scenes = remaining).also { saveStore(it) }
    }

    fun updateScene(
        store: StudioSceneStore,
        sceneId: String = store.activeSceneId,
        transform: (SceneConfig) -> SceneConfig
    ): StudioSceneStore {
        val updated = store.scenes.map { scene ->
            if (scene.id == sceneId) transform(scene) else scene
        }
        return store.copy(scenes = updated).also { saveStore(it) }
    }

    fun toJsonString(store: StudioSceneStore): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("activeSceneId", store.activeSceneId)
        val arr = JSONArray()
        store.scenes.forEach { scene ->
            arr.put(serializeScene(scene))
        }
        root.put("scenes", arr)
        return root.toString(2)
    }

    fun fromJsonString(raw: String): StudioSceneStore {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("scenes")
        val scenes = mutableListOf<SceneConfig>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                scenes.add(deserializeScene(obj))
            }
        }
        if (scenes.isEmpty()) return defaultStore()
        val activeId = root.optString("activeSceneId", scenes.first().id)
        val validActiveId = if (scenes.any { it.id == activeId }) activeId else scenes.first().id
        return StudioSceneStore(activeSceneId = validActiveId, scenes = scenes)
    }

    private fun serializeScene(s: SceneConfig): JSONObject = JSONObject().apply {
        put("id", s.id)
        put("name", s.name)
        put("hdmiEnabled", s.hdmiEnabled)
        put("hdmiScaleMode", s.hdmiScaleMode.name)
        put("cameraLayout", s.cameraLayout.name)
        put("cameraFront", s.cameraFront)
        put("cameraPipSize", s.cameraPipSize.name)
        put("cameraAspectRatio", s.cameraAspectRatio.name)
        put("cameraBorder", s.cameraBorder)
        put("pngOverlayEnabled", s.pngOverlayEnabled)
        put("pngOverlayUri", s.pngOverlayUri)
        put("pngOverlayCx", s.pngOverlayCx.toDouble())
        put("pngOverlayCy", s.pngOverlayCy.toDouble())
        put("pngOverlayWidth", s.pngOverlayWidth.toDouble())
        put("logoOverlay", JSONObject().apply {
            put("enabled", s.logoOverlay.enabled)
            put("uri", s.logoOverlay.uri)
            put("cx", s.logoOverlay.cx.toDouble())
            put("cy", s.logoOverlay.cy.toDouble())
            put("widthFraction", s.logoOverlay.widthFraction.toDouble())
        })
        put("textOverlay", JSONObject().apply {
            put("enabled", s.textOverlay.enabled)
            put("headline", s.textOverlay.headline)
            put("subheadline", s.textOverlay.subheadline)
            put("position", s.textOverlay.position.name)
            put("accentColorArgb", s.textOverlay.accentColorArgb)
            put("textScale", s.textOverlay.textScale.toDouble())
        })
        put("backdrop", JSONObject().apply {
            put("enabled", s.backdrop.enabled)
            put("style", s.backdrop.style.name)
            put("title", s.backdrop.title)
            put("subtitle", s.backdrop.subtitle)
            put("showLiveBadge", s.backdrop.showLiveBadge)
        })
    }

    private fun deserializeScene(obj: JSONObject): SceneConfig {
        val logoObj = obj.optJSONObject("logoOverlay")
        val textObj = obj.optJSONObject("textOverlay")
        val backdropObj = obj.optJSONObject("backdrop")

        return SceneConfig(
            id = obj.optString("id", "scene_${UUID.randomUUID().toString().take(8)}"),
            name = obj.optString("name", "Scene"),
            hdmiEnabled = obj.optBoolean("hdmiEnabled", true),
            hdmiScaleMode = safeEnum(obj.optString("hdmiScaleMode"), ScaleMode.FIT),
            cameraLayout = safeEnum(obj.optString("cameraLayout"), CameraLayout.OFF),
            cameraFront = obj.optBoolean("cameraFront", false),
            cameraPipSize = safeEnum(obj.optString("cameraPipSize"), CameraPipSize.LARGE),
            cameraAspectRatio = safeEnum(obj.optString("cameraAspectRatio"), CameraAspectRatio.RATIO_4_3),
            cameraBorder = obj.optBoolean("cameraBorder", true),
            pngOverlayEnabled = obj.optBoolean("pngOverlayEnabled", false),
            pngOverlayUri = obj.optString("pngOverlayUri", "").takeIf { it.isNotBlank() && it != "null" },
            pngOverlayCx = obj.optDouble("pngOverlayCx", 0.5).toFloat().coerceIn(0.05f, 0.95f),
            pngOverlayCy = obj.optDouble("pngOverlayCy", 0.5).toFloat().coerceIn(0.05f, 0.95f),
            pngOverlayWidth = obj.optDouble("pngOverlayWidth", 0.35).toFloat().coerceIn(0.08f, 0.95f),
            logoOverlay = if (logoObj != null) {
                LogoOverlayConfig(
                    enabled = logoObj.optBoolean("enabled", false),
                    uri = logoObj.optString("uri", "").takeIf { it.isNotBlank() && it != "null" },
                    cx = logoObj.optDouble("cx", 0.88).toFloat().coerceIn(0.05f, 0.95f),
                    cy = logoObj.optDouble("cy", 0.14).toFloat().coerceIn(0.05f, 0.95f),
                    widthFraction = logoObj.optDouble("widthFraction", 0.14).toFloat().coerceIn(0.05f, 0.6f)
                )
            } else LogoOverlayConfig(),
            textOverlay = if (textObj != null) {
                TextOverlayConfig(
                    enabled = textObj.optBoolean("enabled", false),
                    headline = textObj.optString("headline", "CAPTURE STUDIO LIVE"),
                    subheadline = textObj.optString("subheadline", "Main Broadcast Feed"),
                    position = safeEnum(textObj.optString("position"), TextPosition.BOTTOM_LEFT),
                    accentColorArgb = textObj.optLong("accentColorArgb", 0xFF3B82F6),
                    textScale = textObj.optDouble("textScale", 1.0).toFloat().coerceIn(0.6f, 2.0f)
                )
            } else TextOverlayConfig(),
            backdrop = if (backdropObj != null) {
                BackdropConfig(
                    enabled = backdropObj.optBoolean("enabled", false),
                    style = safeEnum(backdropObj.optString("style"), BackdropStyle.GRADIENT_BLUE),
                    title = backdropObj.optString("title", "STARTING SOON"),
                    subtitle = backdropObj.optString("subtitle", "Broadcast starts shortly"),
                    showLiveBadge = backdropObj.optBoolean("showLiveBadge", true)
                )
            } else BackdropConfig()
        )
    }

    private inline fun <reified T : Enum<T>> safeEnum(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return try {
            enumValueOf<T>(raw)
        } catch (_: Throwable) {
            fallback
        }
    }
}

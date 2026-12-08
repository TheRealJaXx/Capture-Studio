package com.example.deck

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.studio.StudioSourceType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Local durable persistence + JSON export/import + button icon storage for customizable
 * Stream Deck remote controller layouts.
 */
class DeckRepository(
    private val file: File,
    private val iconsDir: File? = file.parentFile?.let { File(it, "deck_icons") }
) {

    companion object {
        private const val TAG = "DeckRepository"
        private const val FILE_NAME = "deck_layouts.json"
        private const val EXPORT_SCHEMA = "capture_studio_deck_v1"

        fun forContext(context: Context): DeckRepository {
            return DeckRepository(
                file = File(context.filesDir, FILE_NAME),
                iconsDir = File(context.filesDir, "deck_icons")
            )
        }

        fun defaultStore(): DeckStore {
            val pages = listOf(
                DeckPageConfig(
                    id = "page_scenes",
                    name = "Scenes",
                    columns = 3,
                    rows = 2,
                    buttons = listOf(
                        DeckButtonConfig(
                            id = "btn_scene_gameplay",
                            slotIndex = 0,
                            label = "Gameplay",
                            iconKey = DeckIconKey.GAMEPAD,
                            bgColorArgb = 0xFF1E3A8A,
                            accentColorArgb = 0xFF60A5FA,
                            actionType = DeckActionType.SWITCH_SCENE,
                            targetId = "scene_gameplay"
                        ),
                        DeckButtonConfig(
                            id = "btn_scene_starting",
                            slotIndex = 1,
                            label = "Starting Soon",
                            iconKey = DeckIconKey.SCENE,
                            bgColorArgb = 0xFF1A2236,
                            accentColorArgb = 0xFF3B82F6,
                            actionType = DeckActionType.SWITCH_SCENE,
                            targetId = "scene_starting_soon"
                        ),
                        DeckButtonConfig(
                            id = "btn_scene_brb",
                            slotIndex = 2,
                            label = "Be Right Back",
                            iconKey = DeckIconKey.WALLPAPER,
                            bgColorArgb = 0xFF78350F,
                            accentColorArgb = 0xFFF59E0B,
                            actionType = DeckActionType.SWITCH_SCENE,
                            targetId = "scene_brb"
                        ),
                        DeckButtonConfig(
                            id = "btn_scene_intermission",
                            slotIndex = 3,
                            label = "Intermission",
                            iconKey = DeckIconKey.TV,
                            bgColorArgb = 0xFF064E3B,
                            accentColorArgb = 0xFF10B981,
                            actionType = DeckActionType.SWITCH_SCENE,
                            targetId = "scene_intermission"
                        ),
                        DeckButtonConfig(
                            id = "btn_scene_ending",
                            slotIndex = 4,
                            label = "Ending",
                            iconKey = DeckIconKey.POWER,
                            bgColorArgb = 0xFF7F1D1D,
                            accentColorArgb = 0xFFEF4444,
                            actionType = DeckActionType.SWITCH_SCENE,
                            targetId = "scene_ending"
                        ),
                        DeckButtonConfig(
                            id = "btn_prog_fullscreen",
                            slotIndex = 5,
                            label = "Program Full",
                            iconKey = DeckIconKey.FULLSCREEN,
                            bgColorArgb = 0xFF0F172A,
                            accentColorArgb = 0xFF06B6D4,
                            actionType = DeckActionType.TOGGLE_FULLSCREEN_PROGRAM
                        )
                    )
                ),
                DeckPageConfig(
                    id = "page_production",
                    name = "Production",
                    columns = 3,
                    rows = 2,
                    buttons = listOf(
                        DeckButtonConfig(
                            id = "btn_live_stream",
                            slotIndex = 0,
                            label = "Go Live",
                            iconKey = DeckIconKey.STREAM,
                            bgColorArgb = 0xFF7F1D1D,
                            accentColorArgb = 0xFFEF4444,
                            requireConfirmation = true,
                            actionType = DeckActionType.TOGGLE_STREAM
                        ),
                        DeckButtonConfig(
                            id = "btn_record",
                            slotIndex = 1,
                            label = "Record MP4",
                            iconKey = DeckIconKey.RECORD,
                            bgColorArgb = 0xFF78350F,
                            accentColorArgb = 0xFFF59E0B,
                            actionType = DeckActionType.TOGGLE_REC
                        ),
                        DeckButtonConfig(
                            id = "btn_mute_mic",
                            slotIndex = 2,
                            label = "Mute Mic",
                            iconKey = DeckIconKey.MIC_OFF,
                            bgColorArgb = 0xFF1A2236,
                            accentColorArgb = 0xFFEF4444,
                            actionType = DeckActionType.MUTE_MIC
                        ),
                        DeckButtonConfig(
                            id = "btn_mute_capture",
                            slotIndex = 3,
                            label = "Mute Game",
                            iconKey = DeckIconKey.VOLUME_DOWN,
                            bgColorArgb = 0xFF1A2236,
                            accentColorArgb = 0xFFF59E0B,
                            actionType = DeckActionType.MUTE_CAPTURE
                        ),
                        DeckButtonConfig(
                            id = "btn_local_monitor",
                            slotIndex = 4,
                            label = "Local Mon",
                            iconKey = DeckIconKey.HEADPHONES,
                            bgColorArgb = 0xFF1E3A8A,
                            accentColorArgb = 0xFF3B82F6,
                            actionType = DeckActionType.TOGGLE_LOCAL_MONITOR
                        ),
                        DeckButtonConfig(
                            id = "btn_sd_enhance",
                            slotIndex = 5,
                            label = "SD+ Filter",
                            iconKey = DeckIconKey.SPARKLES,
                            bgColorArgb = 0xFF3B0764,
                            accentColorArgb = 0xFFA855F7,
                            actionType = DeckActionType.TOGGLE_ENHANCEMENT
                        )
                    )
                ),
                DeckPageConfig(
                    id = "page_sources",
                    name = "Sources",
                    columns = 3,
                    rows = 2,
                    buttons = listOf(
                        DeckButtonConfig(
                            id = "btn_src_hdmi",
                            slotIndex = 0,
                            label = "HDMI Feed",
                            iconKey = DeckIconKey.TV,
                            bgColorArgb = 0xFF1E3A8A,
                            accentColorArgb = 0xFF3B82F6,
                            actionType = DeckActionType.TOGGLE_SOURCE,
                            targetId = StudioSourceType.HDMI_CAPTURE.key
                        ),
                        DeckButtonConfig(
                            id = "btn_src_png",
                            slotIndex = 1,
                            label = "PNG Overlay",
                            iconKey = DeckIconKey.LAYERS,
                            bgColorArgb = 0xFF1A2236,
                            accentColorArgb = 0xFF06B6D4,
                            actionType = DeckActionType.TOGGLE_OVERLAY,
                            targetId = StudioSourceType.PNG_OVERLAY.key
                        ),
                        DeckButtonConfig(
                            id = "btn_src_logo",
                            slotIndex = 2,
                            label = "Logo Badge",
                            iconKey = DeckIconKey.IMAGE,
                            bgColorArgb = 0xFF1A2236,
                            accentColorArgb = 0xFF10B981,
                            actionType = DeckActionType.TOGGLE_OVERLAY,
                            targetId = StudioSourceType.LOGO_OVERLAY.key
                        ),
                        DeckButtonConfig(
                            id = "btn_src_text",
                            slotIndex = 3,
                            label = "Lower Third",
                            iconKey = DeckIconKey.TEXT,
                            bgColorArgb = 0xFF1A2236,
                            accentColorArgb = 0xFF3B82F6,
                            actionType = DeckActionType.TOGGLE_OVERLAY,
                            targetId = StudioSourceType.TEXT_OVERLAY.key
                        ),
                        DeckButtonConfig(
                            id = "btn_src_backdrop",
                            slotIndex = 4,
                            label = "Backdrop",
                            iconKey = DeckIconKey.WALLPAPER,
                            bgColorArgb = 0xFF064E3B,
                            accentColorArgb = 0xFF10B981,
                            actionType = DeckActionType.TOGGLE_SOURCE,
                            targetId = StudioSourceType.SCENE_BACKDROP.key
                        ),
                        DeckButtonConfig(
                            id = "btn_gain_up",
                            slotIndex = 5,
                            label = "Game +10%",
                            iconKey = DeckIconKey.VOLUME_UP,
                            bgColorArgb = 0xFF0F172A,
                            accentColorArgb = 0xFF10B981,
                            actionType = DeckActionType.ADJUST_GAIN_UP,
                            targetId = "capture",
                            floatArg = 0.10f
                        )
                    )
                ),
                DeckPageConfig(
                    id = "page_camera",
                    name = "Camera & View",
                    columns = 3,
                    rows = 2,
                    buttons = listOf(
                        DeckButtonConfig(
                            id = "btn_cam_pip",
                            slotIndex = 0,
                            label = "Camera PiP",
                            iconKey = DeckIconKey.CAMERA,
                            bgColorArgb = 0xFF1E3A8A,
                            accentColorArgb = 0xFF3B82F6,
                            actionType = DeckActionType.TOGGLE_CAMERA
                        ),
                        DeckButtonConfig(
                            id = "btn_cam_flip",
                            slotIndex = 1,
                            label = "Flip Lens",
                            iconKey = DeckIconKey.FLIP_CAM,
                            bgColorArgb = 0xFF1A2236,
                            accentColorArgb = 0xFF06B6D4,
                            actionType = DeckActionType.FLIP_CAMERA
                        ),
                        DeckButtonConfig(
                            id = "btn_cam_size",
                            slotIndex = 2,
                            label = "PiP Size",
                            iconKey = DeckIconKey.PIP_SIZE,
                            bgColorArgb = 0xFF1A2236,
                            accentColorArgb = 0xFFE2E8F0,
                            actionType = DeckActionType.PIP_SIZE
                        ),
                        DeckButtonConfig(
                            id = "btn_cam_aspect",
                            slotIndex = 3,
                            label = "PiP Aspect",
                            iconKey = DeckIconKey.ASPECT,
                            bgColorArgb = 0xFF1A2236,
                            accentColorArgb = 0xFFE2E8F0,
                            actionType = DeckActionType.ASPECT_RATIO
                        ),
                        DeckButtonConfig(
                            id = "btn_fit_fill",
                            slotIndex = 4,
                            label = "Fit / Fill",
                            iconKey = DeckIconKey.FIT_SCREEN,
                            bgColorArgb = 0xFF0F172A,
                            accentColorArgb = 0xFF3B82F6,
                            actionType = DeckActionType.FIT_FILL
                        ),
                        DeckButtonConfig(
                            id = "btn_go_scenes",
                            slotIndex = 5,
                            label = "Back: Scenes",
                            iconKey = DeckIconKey.ARROW_PREV,
                            bgColorArgb = 0xFF3B0764,
                            accentColorArgb = 0xFFA855F7,
                            actionType = DeckActionType.GO_TO_PAGE,
                            targetId = "0"
                        )
                    )
                )
            )
            val defaultLayout = DeckLayoutProfile(
                id = "layout_studio_default",
                name = "Studio Default",
                pages = pages
            )
            return DeckStore(
                activeLayoutId = defaultLayout.id,
                activePageIndex = 0,
                layouts = listOf(defaultLayout)
            )
        }
    }

    fun loadStore(): DeckStore {
        if (!file.exists()) {
            val fresh = defaultStore()
            saveStore(fresh)
            return fresh
        }
        return try {
            val raw = file.readText()
            val parsed = parseStoreJson(JSONObject(raw))
            if (parsed.layouts.isEmpty()) defaultStore() else parsed
        } catch (e: Exception) {
            Log.w(TAG, "Corrupted deck store, restoring defaults: ${e.message}")
            defaultStore()
        }
    }

    fun saveStore(store: DeckStore) {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(serializeStore(store).toString(2))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving deck store", e)
        }
    }

    // ---- Layout CRUD ----

    fun selectLayout(store: DeckStore, layoutId: String): DeckStore {
        if (store.layouts.none { it.id == layoutId }) return store
        return store.copy(activeLayoutId = layoutId, activePageIndex = 0).also(::saveStore)
    }

    fun createLayout(store: DeckStore, name: String): DeckStore {
        val cleanName = name.trim().ifEmpty { "Layout ${store.layouts.size + 1}" }
        val newPage = DeckPageConfig(
            id = "page_${UUID.randomUUID().toString().take(8)}",
            name = "Page 1",
            columns = 3,
            rows = 2,
            buttons = emptyList()
        )
        val newLayout = DeckLayoutProfile(
            id = "layout_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            pages = listOf(newPage)
        )
        return store.copy(
            activeLayoutId = newLayout.id,
            activePageIndex = 0,
            layouts = store.layouts + newLayout
        ).also(::saveStore)
    }

    fun renameLayout(store: DeckStore, layoutId: String, newName: String): DeckStore {
        val clean = newName.trim()
        if (clean.isEmpty()) return store
        return store.copy(
            layouts = store.layouts.map {
                if (it.id == layoutId) it.copy(name = clean) else it
            }
        ).also(::saveStore)
    }

    fun duplicateLayout(store: DeckStore, layoutId: String): DeckStore {
        val src = store.layouts.firstOrNull { it.id == layoutId } ?: return store
        val copy = src.copy(
            id = "layout_${UUID.randomUUID().toString().take(8)}",
            name = "${src.name} Copy",
            pages = src.pages.map { page ->
                page.copy(
                    id = "page_${UUID.randomUUID().toString().take(8)}",
                    buttons = page.buttons.map { btn ->
                        btn.copy(id = "btn_${UUID.randomUUID().toString().take(8)}")
                    }
                )
            }
        )
        return store.copy(
            activeLayoutId = copy.id,
            activePageIndex = 0,
            layouts = store.layouts + copy
        ).also(::saveStore)
    }

    fun deleteLayout(store: DeckStore, layoutId: String): DeckStore {
        if (store.layouts.size <= 1) return store
        val remaining = store.layouts.filterNot { it.id == layoutId }
        val nextActiveId = if (store.activeLayoutId == layoutId) remaining.first().id else store.activeLayoutId
        return store.copy(
            activeLayoutId = nextActiveId,
            activePageIndex = 0,
            layouts = remaining
        ).also(::saveStore)
    }

    // ---- Page CRUD ----

    fun selectPage(store: DeckStore, pageIndex: Int): DeckStore {
        val maxIdx = (store.activeLayout.pages.size - 1).coerceAtLeast(0)
        return store.copy(activePageIndex = pageIndex.coerceIn(0, maxIdx)).also(::saveStore)
    }

    fun addPage(store: DeckStore, name: String): DeckStore {
        val layout = store.activeLayout
        val clean = name.trim().ifEmpty { "Page ${layout.pages.size + 1}" }
        val page = DeckPageConfig(
            id = "page_${UUID.randomUUID().toString().take(8)}",
            name = clean,
            columns = store.activePage.columns,
            rows = store.activePage.rows
        )
        val updated = updateLayoutPages(store, layout.id) { it + page }
        return updated.copy(activePageIndex = updated.activeLayout.pages.lastIndex).also(::saveStore)
    }

    fun renamePage(store: DeckStore, pageId: String, newName: String): DeckStore {
        val clean = newName.trim()
        if (clean.isEmpty()) return store
        return updateLayoutPages(store, store.activeLayout.id) { pages ->
            pages.map { if (it.id == pageId) it.copy(name = clean) else it }
        }.also(::saveStore)
    }

    fun deletePage(store: DeckStore, pageId: String): DeckStore {
        val layout = store.activeLayout
        if (layout.pages.size <= 1) return store
        val updated = updateLayoutPages(store, layout.id) { pages ->
            pages.filterNot { it.id == pageId }
        }
        val clampedIdx = store.activePageIndex.coerceIn(0, updated.activeLayout.pages.lastIndex)
        return updated.copy(activePageIndex = clampedIdx).also(::saveStore)
    }

    fun setPageGridSize(store: DeckStore, pageId: String, gridSize: DeckGridSize): DeckStore {
        return updateLayoutPages(store, store.activeLayout.id) { pages ->
            pages.map { page ->
                if (page.id != pageId) page
                else page.copy(
                    columns = gridSize.columns,
                    rows = gridSize.rows,
                    buttons = page.buttons.filter { it.slotIndex < gridSize.capacity }
                )
            }
        }.also(::saveStore)
    }

    // ---- Button CRUD & Drag-and-Drop Reorder ----

    fun upsertButton(store: DeckStore, pageId: String, button: DeckButtonConfig): DeckStore {
        return updateLayoutPages(store, store.activeLayout.id) { pages ->
            pages.map { page ->
                if (page.id != pageId) page
                else {
                    val safeSlot = button.slotIndex.coerceIn(0, page.capacity - 1)
                    val cleanBtn = button.copy(slotIndex = safeSlot)
                    val filtered = page.buttons.filterNot {
                        it.id == cleanBtn.id || it.slotIndex == safeSlot
                    }
                    page.copy(buttons = (filtered + cleanBtn).sortedBy { it.slotIndex })
                }
            }
        }.also(::saveStore)
    }

    fun removeButton(store: DeckStore, pageId: String, buttonId: String): DeckStore {
        return updateLayoutPages(store, store.activeLayout.id) { pages ->
            pages.map { page ->
                if (page.id != pageId) page
                else page.copy(buttons = page.buttons.filterNot { it.id == buttonId })
            }
        }.also(::saveStore)
    }

    fun moveOrSwapButton(store: DeckStore, pageId: String, fromSlot: Int, toSlot: Int): DeckStore {
        if (fromSlot == toSlot) return store
        return updateLayoutPages(store, store.activeLayout.id) { pages ->
            pages.map { page ->
                if (page.id != pageId) page
                else if (fromSlot !in 0 until page.capacity || toSlot !in 0 until page.capacity) page
                else {
                    val source = page.buttons.firstOrNull { it.slotIndex == fromSlot } ?: return@map page
                    val target = page.buttons.firstOrNull { it.slotIndex == toSlot }
                    val updatedButtons = page.buttons.map { btn ->
                        when (btn.id) {
                            source.id -> btn.copy(slotIndex = toSlot)
                            target?.id -> btn.copy(slotIndex = fromSlot)
                            else -> btn
                        }
                    }.sortedBy { it.slotIndex }
                    page.copy(buttons = updatedButtons)
                }
            }
        }.also(::saveStore)
    }

    // ---- Custom Button Image Import ----

    fun importButtonImage(context: Context, sourceUri: Uri): String? {
        val dir = iconsDir ?: return null
        return try {
            dir.mkdirs()
            val outFile = File(dir, "btn_${UUID.randomUUID().toString().take(8)}.img")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 8192)
                }
            } ?: return null
            if (outFile.length() <= 0L) {
                outFile.delete()
                null
            } else {
                outFile.absolutePath
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed importing custom button icon", e)
            null
        }
    }

    // ---- Export / Import ----

    fun exportLayoutJson(layout: DeckLayoutProfile): String {
        val root = JSONObject()
        root.put("schema", EXPORT_SCHEMA)
        root.put("exportedAtMs", System.currentTimeMillis())
        root.put("layout", serializeLayout(layout, stripLocalImagePaths = true))
        return root.toString(2)
    }

    fun importLayoutJson(store: DeckStore, rawJson: String): Result<DeckStore> {
        return try {
            val root = JSONObject(rawJson)
            val layoutObj = if (root.has("layout")) root.getJSONObject("layout") else root
            val parsed = parseLayoutJson(layoutObj)
            if (parsed.pages.isEmpty()) {
                return Result.failure(IllegalArgumentException("Imported layout has no pages"))
            }
            val imported = parsed.copy(
                id = "layout_${UUID.randomUUID().toString().take(8)}",
                name = makeUniqueName(parsed.name, store.layouts.map { it.name }),
                pages = parsed.pages.map { p ->
                    p.copy(
                        id = "page_${UUID.randomUUID().toString().take(8)}",
                        buttons = p.buttons.map { b ->
                            b.copy(id = "btn_${UUID.randomUUID().toString().take(8)}")
                        }
                    )
                }
            )
            val updated = store.copy(
                activeLayoutId = imported.id,
                activePageIndex = 0,
                layouts = store.layouts + imported
            ).also(::saveStore)
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun makeUniqueName(baseName: String, existing: List<String>): String {
        val clean = baseName.trim().ifEmpty { "Imported Layout" }
        if (clean !in existing) return clean
        var idx = 2
        while ("$clean ($idx)" in existing) idx++
        return "$clean ($idx)"
    }

    private fun updateLayoutPages(
        store: DeckStore,
        layoutId: String,
        transform: (List<DeckPageConfig>) -> List<DeckPageConfig>
    ): DeckStore {
        return store.copy(
            layouts = store.layouts.map { layout ->
                if (layout.id == layoutId) layout.copy(pages = transform(layout.pages))
                else layout
            }
        )
    }

    // ---- JSON Serialization ----

    private fun serializeStore(store: DeckStore): JSONObject {
        val root = JSONObject()
        root.put("version", 1)
        root.put("activeLayoutId", store.activeLayoutId)
        root.put("activePageIndex", store.activePageIndex)
        val arr = JSONArray()
        store.layouts.forEach { arr.put(serializeLayout(it, stripLocalImagePaths = false)) }
        root.put("layouts", arr)
        return root
    }

    private fun serializeLayout(layout: DeckLayoutProfile, stripLocalImagePaths: Boolean): JSONObject {
        val obj = JSONObject()
        obj.put("id", layout.id)
        obj.put("name", layout.name)
        val arr = JSONArray()
        layout.pages.forEach { page ->
            val pObj = JSONObject()
            pObj.put("id", page.id)
            pObj.put("name", page.name)
            pObj.put("columns", page.columns)
            pObj.put("rows", page.rows)
            val btnArr = JSONArray()
            page.buttons.forEach { b ->
                val bObj = JSONObject()
                bObj.put("id", b.id)
                bObj.put("slotIndex", b.slotIndex)
                bObj.put("label", b.label)
                bObj.put("iconKey", b.iconKey.name)
                if (!stripLocalImagePaths && !b.customImagePath.isNullOrBlank()) {
                    bObj.put("customImagePath", b.customImagePath)
                }
                bObj.put("bgColorArgb", b.bgColorArgb)
                bObj.put("accentColorArgb", b.accentColorArgb)
                bObj.put("sizeScale", b.sizeScale.toDouble())
                bObj.put("requireConfirmation", b.requireConfirmation)
                bObj.put("actionType", b.actionType.name)
                if (!b.targetId.isNullOrBlank()) bObj.put("targetId", b.targetId)
                b.floatArg?.let { bObj.put("floatArg", it.toDouble()) }
                btnArr.put(bObj)
            }
            pObj.put("buttons", btnArr)
            arr.put(pObj)
        }
        obj.put("pages", arr)
        return obj
    }

    private fun parseStoreJson(root: JSONObject): DeckStore {
        val arr = root.optJSONArray("layouts") ?: JSONArray()
        val layouts = (0 until arr.length()).mapNotNull { idx ->
            runCatching { parseLayoutJson(arr.getJSONObject(idx)) }.getOrNull()
        }
        val activeId = root.optString("activeLayoutId", layouts.firstOrNull()?.id ?: "layout_studio_default")
        val pageIdx = root.optInt("activePageIndex", 0)
        return DeckStore(
            activeLayoutId = if (layouts.any { it.id == activeId }) activeId else (layouts.firstOrNull()?.id ?: ""),
            activePageIndex = pageIdx,
            layouts = layouts
        )
    }

    private fun parseLayoutJson(obj: JSONObject): DeckLayoutProfile {
        val pagesArr = obj.optJSONArray("pages") ?: JSONArray()
        val pages = (0 until pagesArr.length()).map { idx ->
            val pObj = pagesArr.getJSONObject(idx)
            val cols = pObj.optInt("columns", 3).coerceIn(2, 4)
            val rows = pObj.optInt("rows", 2).coerceIn(2, 4)
            val capacity = cols * rows
            val btnsArr = pObj.optJSONArray("buttons") ?: JSONArray()
            val btns = (0 until btnsArr.length()).mapNotNull { bIdx ->
                val bObj = btnsArr.getJSONObject(bIdx)
                val slot = bObj.optInt("slotIndex", -1)
                if (slot !in 0 until capacity) return@mapNotNull null
                val rawPath = if (bObj.has("customImagePath") && !bObj.isNull("customImagePath")) {
                    bObj.optString("customImagePath").takeIf { it.isNotBlank() }
                } else null
                val floatArg = if (bObj.has("floatArg") && !bObj.isNull("floatArg")) {
                    bObj.optDouble("floatArg").toFloat()
                } else null
                DeckButtonConfig(
                    id = bObj.optString("id", "btn_${UUID.randomUUID().toString().take(6)}"),
                    slotIndex = slot,
                    label = bObj.optString("label", "Button"),
                    iconKey = DeckIconKey.fromName(bObj.optString("iconKey")),
                    customImagePath = rawPath,
                    bgColorArgb = bObj.optLong("bgColorArgb", 0xFF1A2236),
                    accentColorArgb = bObj.optLong("accentColorArgb", 0xFF3B82F6),
                    sizeScale = bObj.optDouble("sizeScale", 1.0).toFloat().coerceIn(0.8f, 1.25f),
                    requireConfirmation = bObj.optBoolean("requireConfirmation", false),
                    actionType = DeckActionType.fromName(bObj.optString("actionType")),
                    targetId = if (bObj.has("targetId") && !bObj.isNull("targetId")) {
                        bObj.optString("targetId").takeIf { it.isNotBlank() }
                    } else null,
                    floatArg = floatArg
                )
            }.distinctBy { it.slotIndex }

            DeckPageConfig(
                id = pObj.optString("id", "page_${UUID.randomUUID().toString().take(6)}"),
                name = pObj.optString("name", "Page ${idx + 1}"),
                columns = cols,
                rows = rows,
                buttons = btns
            )
        }
        return DeckLayoutProfile(
            id = obj.optString("id", "layout_${UUID.randomUUID().toString().take(6)}"),
            name = obj.optString("name", "Studio Layout"),
            pages = pages.ifEmpty {
                listOf(DeckPageConfig(id = "page_1", name = "Page 1", columns = 3, rows = 2))
            }
        )
    }
}

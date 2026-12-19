package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.glb.GlbEngine
import com.example.data.local.PtwLocalStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject

data class GlbUiState(
    val mappings: List<GlbEngine.EquipmentNodeMapping> = emptyList(),
    val eqLayerMap: Map<Int, String> = emptyMap(),
    val availableZones: Int = 0,
    val totalZones: Int = 29,
    val savedViewpoints: List<GlbEngine.SavedViewpoint> = emptyList(),
    val lastInspection: GlbEngine.GlbInspection? = null
)

@HiltViewModel
class GlbViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: PtwLocalStore
) : ViewModel() {

    private val _state = MutableStateFlow(GlbUiState())
    val state: StateFlow<GlbUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val loadedMappings = withContext(Dispatchers.IO) { loadMappingsFromAssets() }
            val availCount = withContext(Dispatchers.IO) { loadManifestAvailableCount() }
            val vps = store.loadSavedViewpoints()
            _state.update {
                it.copy(
                    mappings = loadedMappings,
                    eqLayerMap = loadedMappings.associate { m -> m.eqIndex to m.layer.name },
                    availableZones = availCount,
                    savedViewpoints = vps
                )
            }
        }
    }

    fun inspectGlbBytes(bytes: ByteArray): GlbEngine.GlbInspection {
        val result = GlbEngine.inspectGlbBytes(bytes, _state.value.mappings)
        _state.update { it.copy(lastInspection = result) }
        return result
    }

    fun saveViewpoint(zoneId: Int, name: String, th: Float, ph: Float, ds: Float, tx: Float, tz: Float) {
        viewModelScope.launch {
            val vp = GlbEngine.SavedViewpoint(
                id = "vp_${zoneId}_${System.currentTimeMillis()}",
                zoneId = zoneId,
                name = name.trim().ifBlank { "زاوية $zoneId" },
                th = th,
                ph = ph,
                ds = ds,
                tx = tx,
                tz = tz,
                createdAtMs = System.currentTimeMillis()
            )
            val next = _state.value.savedViewpoints + vp
            store.saveSavedViewpoints(next)
            _state.update { it.copy(savedViewpoints = next) }
        }
    }

    fun deleteViewpoint(id: String) {
        viewModelScope.launch {
            val next = _state.value.savedViewpoints.filterNot { it.id == id }
            store.saveSavedViewpoints(next)
            _state.update { it.copy(savedViewpoints = next) }
        }
    }

    private fun loadMappingsFromAssets(): List<GlbEngine.EquipmentNodeMapping> {
        return runCatching {
            val raw = context.assets.open("models/glb_mapping.json").bufferedReader().use { it.readText() }
            val arr = JSONObject(raw).getJSONArray("mappings")
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val aliasesArr = o.optJSONArray("aliases")
                val aliases = if (aliasesArr != null) List(aliasesArr.length()) { j -> aliasesArr.getString(j) } else emptyList()
                val layer = runCatching {
                    GlbEngine.DisciplineLayer.valueOf(o.optString("layer", "MECHANICAL"))
                }.getOrDefault(GlbEngine.DisciplineLayer.MECHANICAL)
                GlbEngine.EquipmentNodeMapping(
                    eqIndex = o.getInt("eqIndex"),
                    pos = o.optString("pos"),
                    tag = o.optString("tag"),
                    areaId = o.optInt("areaId"),
                    layer = layer,
                    nodeName = o.optString("nodeName"),
                    aliases = aliases
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun loadManifestAvailableCount(): Int {
        return runCatching {
            val raw = context.assets.open("models/models_manifest.json").bufferedReader().use { it.readText() }
            JSONObject(raw).optInt("availableZones", 0)
        }.getOrDefault(0)
    }
}

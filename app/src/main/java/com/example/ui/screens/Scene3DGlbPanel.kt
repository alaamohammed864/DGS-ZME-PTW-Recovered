package com.example.ui.screens

import android.app.ActivityManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.glb.GlbEngine
import com.example.ui.screens.SceneCamera
import com.example.ui.screens.SceneVisibility
import com.example.viewmodel.GlbUiState
import kotlinx.coroutines.delay

@Composable
fun Scene3DPhaseB2Controls(
    vis: SceneVisibility,
    onVisChange: (SceneVisibility) -> Unit,
    cam: SceneCamera,
    onCamChange: (SceneCamera) -> Unit,
    selectedZoneId: Int?,
    glbState: GlbUiState,
    onInspectGlbBytes: (ByteArray) -> GlbEngine.GlbInspection,
    onSaveViewpoint: (zoneId: Int, name: String, cam: SceneCamera) -> Unit,
    onDeleteViewpoint: (id: String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val autoQuality = remember {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        GlbEngine.selectQualityTier(
            ramMb = am?.memoryClass ?: 256,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            isLowRamDevice = am?.isLowRamDevice ?: false
        )
    }
    var isTourPlaying by remember { mutableStateOf(false) }
    var vpNameInput by remember { mutableStateOf("") }

    val zoneViewpoints = remember(glbState.savedViewpoints, selectedZoneId) {
        if (selectedZoneId != null) glbState.savedViewpoints.filter { it.zoneId == selectedZoneId }
        else glbState.savedViewpoints
    }

    LaunchedEffect(isTourPlaying, zoneViewpoints) {
        if (!isTourPlaying) return@LaunchedEffect
        if (zoneViewpoints.isEmpty()) {
            isTourPlaying = false
            onShowMessage("لا توجد نقاط مشاهدة محفوظة للتجول")
            return@LaunchedEffect
        }
        var idx = 0
        while (isTourPlaying) {
            val vp = zoneViewpoints[idx % zoneViewpoints.size]
            onCamChange(SceneCamera(th = vp.th, ph = vp.ph, ds = vp.ds, tx = vp.tx, tz = vp.tz))
            onShowMessage("جولة: ${vp.name} (منطقة ${vp.zoneId})")
            idx++
            delay(2800L)
        }
    }

    val glbPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes == null) {
                onShowMessage("تعذّر قراءة ملف GLB")
            } else {
                val insp = onInspectGlbBytes(bytes)
                if (insp.valid) {
                    val comp = buildString {
                        if (insp.hasDraco) append("Draco ")
                        if (insp.hasMeshopt) append("meshopt")
                        if (isEmpty()) append("غير مضغوط")
                    }.trim()
                    onShowMessage(
                        "GLB صالح ✓ | عقد: ${insp.nodeNames.size} | مجسمات: ${insp.meshCount} | مرتبط بـ ${insp.matchedEquipmentIndices.size}/169 معدة | $comp"
                    )
                } else {
                    onShowMessage("GLB غير صالح: ${insp.error}")
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Color mode (CAD / Risk / Permit) & GLB Inspector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlbEngine.ColorMode.entries.forEach { cm ->
                ToolbarChipButton(
                    label = cm.labelAr,
                    active = vis.colorMode == cm.code,
                    tag = "m3_color_${cm.code.lowercase()}"
                ) { onVisChange(vis.copy(colorMode = cm.code)) }
            }
            ToolbarChipButton(
                label = "قصّ أفقي / Cut",
                active = vis.sectionPlaneEnabled,
                tag = "m3_section_toggle"
            ) { onVisChange(vis.copy(sectionPlaneEnabled = !vis.sectionPlaneEnabled)) }
            ToolbarChipButton(
                label = "فحص GLB (${glbState.availableZones}/${glbState.totalZones})",
                active = false,
                tag = "m3_glb_inspect"
            ) { glbPicker.launch(arrayOf("*/*")) }
            Text(
                text = "جودة: ${autoQuality.labelAr}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
        }

        // Discipline layers
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GlbEngine.DisciplineLayer.entries.forEach { lyr ->
                ToolbarChipButton(
                    label = lyr.labelAr,
                    active = vis.disciplineFilter == lyr.code,
                    tag = "m3_layer_${lyr.code.lowercase()}"
                ) { onVisChange(vis.copy(disciplineFilter = lyr.code)) }
            }
        }

        // Section plane height slider
        if (vis.sectionPlaneEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "ارتفاع القصّ: %.1f م".format(vis.sectionPlaneY),
                    style = MaterialTheme.typography.labelSmall
                )
                Slider(
                    value = vis.sectionPlaneY,
                    onValueChange = { onVisChange(vis.copy(sectionPlaneY = it)) },
                    valueRange = 1f..20f,
                    modifier = Modifier.weight(1f).testTag("m3_section_slider")
                )
            }
        }

        // Saved Viewpoint Tours (Item 22)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = vpNameInput,
                onValueChange = { vpNameInput = it },
                placeholder = { Text("اسم زاوية المشاهدة", style = MaterialTheme.typography.labelSmall) },
                singleLine = true,
                modifier = Modifier.width(150.dp).heightIn(min = 48.dp)
            )
            ToolbarChipButton("حفظ الزاوية", active = false, tag = "m3_vp_save") {
                val zid = selectedZoneId ?: 1
                onSaveViewpoint(zid, vpNameInput, cam)
                vpNameInput = ""
                onShowMessage("تم حفظ نقطة المشاهدة للمنطقة $zid")
            }
            ToolbarChipButton(
                label = if (isTourPlaying) "إيقاف الجولة" else "تشغيل الجولة (${zoneViewpoints.size})",
                active = isTourPlaying,
                tag = "m3_vp_tour"
            ) { isTourPlaying = !isTourPlaying }
            zoneViewpoints.forEach { vp ->
                InputChip(
                    selected = false,
                    onClick = {
                        onCamChange(SceneCamera(th = vp.th, ph = vp.ph, ds = vp.ds, tx = vp.tx, tz = vp.tz))
                    },
                    label = { Text("${vp.name} (Z${vp.zoneId})") },
                    trailingIcon = {
                        IconButton(onClick = { onDeleteViewpoint(vp.id) }) {
                            Icon(Icons.Default.Close, contentDescription = "حذف الزاوية", modifier = Modifier.size(16.dp))
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }
    }
}

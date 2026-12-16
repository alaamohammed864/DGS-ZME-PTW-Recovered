package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.EquipmentRecord
import com.example.data.Model3DItem
import com.example.data.ZoneInfo
import com.example.data.ZoneTypeInfo
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.PI
import kotlin.math.roundToInt

@Composable
fun BiText(
    ar: String,
    en: String?,
    modifier: Modifier = Modifier,
    arStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    arColor: Color = MaterialTheme.colorScheme.onSurface,
    enColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLinesAr: Int = Int.MAX_VALUE
) {
    Column(modifier = modifier) {
        Text(
            text = ar,
            style = arStyle,
            color = arColor,
            maxLines = maxLinesAr,
            overflow = TextOverflow.Ellipsis
        )
        if (!en.isNullOrBlank() && en != ar) {
            Text(
                text = en,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = enColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ZoneBadgeChip(
    zone: ZoneInfo,
    typeInfo: ZoneTypeInfo?,
    zoneColor: Color = typeInfo?.color ?: Color.Gray,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("zone_chip_${zone.id}"),
        color = bg,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(zoneColor)
                    .border(0.75.dp, Color.Black.copy(alpha = 0.35f), CircleShape)
            )
            Text(
                text = "${zone.id}",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = zone.nameAr,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SearchBarField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    testTag: String = "search_input"
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
        singleLine = true,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = {
            Icon(Icons.Default.Search, contentDescription = "بحث / Search")
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.testTag("${testTag}_clear")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "مسح البحث / Clear search")
                }
            }
        },
        shape = RoundedCornerShape(12.dp)
    )
}

@Composable
fun CollapsibleInfoCard(
    titleAr: String,
    titleEn: String? = null,
    initiallyExpanded: Boolean = true,
    headerExtra: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BiText(
                    ar = titleAr,
                    en = titleEn,
                    arStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.weight(1f)
                )
                headerExtra?.invoke()
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "طي" else "توسيع",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
fun ReasonPromptDialog(
    title: String,
    subtitle: String,
    confirmLabel: String = "تأكيد / Confirm",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("سبب التغيير (إلزامي) / Reason (required)") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reason_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (reason.trim().isNotEmpty()) onConfirm(reason.trim()) },
                enabled = reason.trim().isNotEmpty(),
                modifier = Modifier.testTag("reason_confirm_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء / Cancel")
            }
        }
    )
}

@Composable
fun EditEquipmentDialog(
    initialRecord: EquipmentRecord?,
    zones: List<ZoneInfo>,
    isDuplicatePos: (String) -> Boolean,
    onDismiss: () -> Unit,
    onSave: (pos: String, tag: String, desc: String, areaId: Int, reason: String) -> Unit
) {
    var pos by remember { mutableStateOf(initialRecord?.pos ?: "") }
    var tag by remember { mutableStateOf(initialRecord?.tag ?: "") }
    var desc by remember { mutableStateOf(initialRecord?.desc ?: "") }
    var areaIdText by remember { mutableStateOf((initialRecord?.areaId ?: 1).toString()) }
    var reason by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (initialRecord == null) "إضافة معدة جديدة / Add Equipment"
                else "تعديل المعدة ${initialRecord.pos} / Edit Equipment",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = pos,
                    onValueChange = { pos = it; errorText = null },
                    label = { Text("رقم الموضع POS") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("eq_pos_input")
                )
                OutlinedTextField(
                    value = tag,
                    onValueChange = { tag = it; errorText = null },
                    label = { Text("الوسم Tag") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("eq_tag_input")
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("الوصف Description") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("eq_desc_input")
                )
                OutlinedTextField(
                    value = areaIdText,
                    onValueChange = { areaIdText = it.filter { c -> c.isDigit() }; errorText = null },
                    label = { Text("رقم المنطقة (1 - ${zones.size}) / Area ID") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("eq_area_input")
                )
                val areaName = areaIdText.toIntOrNull()?.let { id -> zones.firstOrNull { it.id == id }?.nameAr }
                if (areaName != null) {
                    Text(
                        text = areaName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it; errorText = null },
                    label = { Text("سبب التعديل (إلزامي) / Reason") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("eq_reason_input")
                )
                if (errorText != null) {
                    Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p = pos.trim()
                    val t = tag.trim()
                    val d = desc.trim()
                    val a = areaIdText.toIntOrNull() ?: -1
                    val r = reason.trim()
                    when {
                        p.isEmpty() || t.isEmpty() -> errorText = "رقم الموضع والوسم مطلوبان"
                        a !in 1..zones.size -> errorText = "رقم المنطقة يجب أن يكون بين 1 و ${zones.size}"
                        r.isEmpty() -> errorText = "سبب التعديل إلزامي"
                        isDuplicatePos(p) -> errorText = "رقم POS مكرر في السجل"
                        else -> onSave(p, t, d, a, r)
                    }
                },
                modifier = Modifier.testTag("eq_save_button")
            ) {
                Text("حفظ / Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء / Cancel") }
        }
    )
}

@Composable
fun EditModelDimsDialog(
    pos: String,
    model: Model3DItem,
    onDismiss: () -> Unit,
    onSave: (a: Float, b: Float, rotDeg: Float, reason: String) -> Unit
) {
    var aText by remember { mutableStateOf(model.a.toString()) }
    var bText by remember { mutableStateOf(model.b.toString()) }
    var rotText by remember { mutableStateOf(((model.rot * 180.0 / PI).roundToInt()).toString()) }
    var reason by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val labelA = when (model.type) {
        1, 4, 11 -> "نصف القطر r"
        10 -> "الارتفاع h"
        0 -> "مقياس الحجم scale"
        else -> "الطول / العرض (a)"
    }
    val labelB = when (model.type) {
        1, 4, 11 -> "الارتفاع h"
        2, 3 -> "نصف القطر r"
        else -> "العمق (b)"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("أبعاد المجسم ثلاثي الأبعاد — POS $pos", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = aText,
                    onValueChange = { aText = it; errorText = null },
                    label = { Text(labelA) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = bText,
                    onValueChange = { bText = it; errorText = null },
                    label = { Text(labelB) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = rotText,
                    onValueChange = { rotText = it; errorText = null },
                    label = { Text("زاوية الدوران (درجة) / Rotation deg") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it; errorText = null },
                    label = { Text("سبب التعديل (إلزامي) / Reason") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorText != null) {
                    Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val a = aText.toFloatOrNull()
                    val b = bText.toFloatOrNull()
                    val rot = rotText.toFloatOrNull() ?: 0f
                    val r = reason.trim()
                    when {
                        a == null || a <= 0f -> errorText = "قيمة $labelA غير صالحة"
                        b == null || b < 0f -> errorText = "قيمة $labelB غير صالحة"
                        r.isEmpty() -> errorText = "سبب التعديل إلزامي"
                        else -> onSave(a, b, rot, r)
                    }
                }
            ) { Text("تحديث / Update") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء / Cancel") }
        }
    )
}

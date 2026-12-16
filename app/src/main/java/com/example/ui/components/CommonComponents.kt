package com.example.ui.components

import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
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
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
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

private class SafeTextToolbar(private val view: View) : TextToolbar {
    private var actionMode: ActionMode? = null
    private var isDetachedOrDisposed: Boolean = false
    override var status: TextToolbarStatus = TextToolbarStatus.Hidden
        private set

    private var onCopy: (() -> Unit)? = null
    private var onPaste: (() -> Unit)? = null
    private var onCut: (() -> Unit)? = null
    private var onSelectAll: (() -> Unit)? = null
    private val menuRect = android.graphics.Rect()

    private val callback = object : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            if (isDetachedOrDisposed || !view.isAttachedToWindow) return false
            syncMenu(menu)
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            if (isDetachedOrDisposed || !view.isAttachedToWindow) return false
            return syncMenu(menu)
        }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            when (item.itemId) {
                MENU_COPY -> onCopy?.invoke()
                MENU_PASTE -> onPaste?.invoke()
                MENU_CUT -> onCut?.invoke()
                MENU_SELECT_ALL -> onSelectAll?.invoke()
                else -> return false
            }
            if (actionMode === mode) {
                actionMode = null
                status = TextToolbarStatus.Hidden
                if (!isDetachedOrDisposed && view.isAttachedToWindow && view.windowToken != null) {
                    runCatching { mode.finish() }
                }
            }
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) {
            if (actionMode === mode) {
                actionMode = null
                status = TextToolbarStatus.Hidden
            }
        }

        override fun onGetContentRect(mode: ActionMode, view: View?, outRect: android.graphics.Rect) {
            outRect.set(menuRect)
        }
    }

    private fun syncMenu(menu: Menu): Boolean {
        var changed = false
        changed = syncItem(menu, MENU_COPY, 0, android.R.string.copy, onCopy != null) || changed
        changed = syncItem(menu, MENU_PASTE, 1, android.R.string.paste, onPaste != null) || changed
        changed = syncItem(menu, MENU_CUT, 2, android.R.string.cut, onCut != null) || changed
        changed = syncItem(menu, MENU_SELECT_ALL, 3, android.R.string.selectAll, onSelectAll != null) || changed
        return changed
    }

    private fun syncItem(menu: Menu, id: Int, order: Int, titleRes: Int, present: Boolean): Boolean {
        val existing = menu.findItem(id)
        return if (present && existing == null) {
            menu.add(0, id, order, titleRes).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            true
        } else if (!present && existing != null) {
            menu.removeItem(id)
            true
        } else {
            false
        }
    }

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        if (isDetachedOrDisposed || !view.isAttachedToWindow || view.windowToken == null) {
            hide()
            return
        }
        menuRect.set(
            rect.left.roundToInt(),
            rect.top.roundToInt(),
            rect.right.roundToInt(),
            rect.bottom.roundToInt()
        )
        onCopy = onCopyRequested
        onPaste = onPasteRequested
        onCut = onCutRequested
        onSelectAll = onSelectAllRequested

        val current = actionMode
        if (current == null) {
            status = TextToolbarStatus.Shown
            val started = runCatching {
                view.startActionMode(callback, ActionMode.TYPE_FLOATING)
            }.getOrNull()
            actionMode = started
            if (started == null) {
                status = TextToolbarStatus.Hidden
            }
        } else {
            runCatching {
                current.invalidate()
                current.invalidateContentRect()
            }
        }
    }

    override fun hide() {
        status = TextToolbarStatus.Hidden
        val mode = actionMode
        actionMode = null
        if (mode != null && !isDetachedOrDisposed && view.isAttachedToWindow && view.windowToken != null) {
            runCatching { mode.finish() }
        }
    }

    fun markDetached() {
        isDetachedOrDisposed = true
        actionMode = null
        status = TextToolbarStatus.Hidden
    }

    fun dispose() {
        hide()
        isDetachedOrDisposed = true
        actionMode = null
        status = TextToolbarStatus.Hidden
    }

    private companion object {
        const val MENU_COPY = 0
        const val MENU_PASTE = 1
        const val MENU_CUT = 2
        const val MENU_SELECT_ALL = 3
    }
}

@Composable
fun rememberSafeTextToolbar(): TextToolbar {
    val view = LocalView.current
    val toolbar = remember(view) { SafeTextToolbar(view) }
    DisposableEffect(view, toolbar) {
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                toolbar.markDetached()
            }
        }
        view.addOnAttachStateChangeListener(listener)
        onDispose {
            view.removeOnAttachStateChangeListener(listener)
            toolbar.dispose()
        }
    }
    return toolbar
}

@Composable
fun ProvideSafeTextToolbar(
    onToolbarReady: ((TextToolbar, FocusManager) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val toolbar = rememberSafeTextToolbar()
    val focusManager = LocalFocusManager.current
    SideEffect {
        onToolbarReady?.invoke(toolbar, focusManager)
    }
    CompositionLocalProvider(LocalTextToolbar provides toolbar) {
        content()
    }
}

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
    val textToolbar = LocalTextToolbar.current
    DisposableEffect(textToolbar) {
        onDispose { textToolbar.hide() }
    }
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
                    onClick = {
                        textToolbar.hide()
                        onQueryChange("")
                    },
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
    var dialogToolbar by remember { mutableStateOf<TextToolbar?>(null) }
    var dialogFocusManager by remember { mutableStateOf<FocusManager?>(null) }
    fun cleanup() {
        dialogToolbar?.hide()
        dialogFocusManager?.clearFocus(force = true)
    }
    AlertDialog(
        onDismissRequest = {
            cleanup()
            onDismiss()
        },
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            ProvideSafeTextToolbar(
                onToolbarReady = { tb, fm ->
                    dialogToolbar = tb
                    dialogFocusManager = fm
                }
            ) {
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (reason.trim().isNotEmpty()) {
                        cleanup()
                        onConfirm(reason.trim())
                    }
                },
                enabled = reason.trim().isNotEmpty(),
                modifier = Modifier.testTag("reason_confirm_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = {
                cleanup()
                onDismiss()
            }) {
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
    var dialogToolbar by remember { mutableStateOf<TextToolbar?>(null) }
    var dialogFocusManager by remember { mutableStateOf<FocusManager?>(null) }
    fun cleanup() {
        dialogToolbar?.hide()
        dialogFocusManager?.clearFocus(force = true)
    }

    AlertDialog(
        onDismissRequest = {
            cleanup()
            onDismiss()
        },
        title = {
            Text(
                if (initialRecord == null) "إضافة معدة جديدة / Add Equipment"
                else "تعديل المعدة ${initialRecord.pos} / Edit Equipment",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            ProvideSafeTextToolbar(
                onToolbarReady = { tb, fm ->
                    dialogToolbar = tb
                    dialogFocusManager = fm
                }
            ) {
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
                        else -> {
                            cleanup()
                            onSave(p, t, d, a, r)
                        }
                    }
                },
                modifier = Modifier.testTag("eq_save_button")
            ) {
                Text("حفظ / Save")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                cleanup()
                onDismiss()
            }) { Text("إلغاء / Cancel") }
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
    var dialogToolbar by remember { mutableStateOf<TextToolbar?>(null) }
    var dialogFocusManager by remember { mutableStateOf<FocusManager?>(null) }
    fun cleanup() {
        dialogToolbar?.hide()
        dialogFocusManager?.clearFocus(force = true)
    }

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
        onDismissRequest = {
            cleanup()
            onDismiss()
        },
        title = { Text("أبعاد المجسم ثلاثي الأبعاد — POS $pos", style = MaterialTheme.typography.titleMedium) },
        text = {
            ProvideSafeTextToolbar(
                onToolbarReady = { tb, fm ->
                    dialogToolbar = tb
                    dialogFocusManager = fm
                }
            ) {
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
                        else -> {
                            cleanup()
                            onSave(a, b, rot, r)
                        }
                    }
                }
            ) { Text("تحديث / Update") }
        },
        dismissButton = {
            TextButton(onClick = {
                cleanup()
                onDismiss()
            }) { Text("إلغاء / Cancel") }
        }
    )
}

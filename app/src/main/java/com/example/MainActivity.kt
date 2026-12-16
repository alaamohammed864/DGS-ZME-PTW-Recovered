package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.AppSection
import com.example.ui.components.InterZoneGalleryModal
import com.example.ui.components.PhotoLightboxOverlay
import com.example.ui.components.ProvideSafeTextToolbar
import com.example.ui.components.ZoneDetailModal
import com.example.ui.screens.*
import com.example.ui.theme.PtwTheme
import com.example.viewmodel.PtwViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PtwTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ProvideSafeTextToolbar {
                        PtwAppRoot()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PtwAppRoot(viewModel: PtwViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    val textToolbar = LocalTextToolbar.current

    LaunchedEffect(
        uiState.currentSection,
        drawerState.isOpen,
        uiState.modalZoneId,
        uiState.modalInterZoneKey,
        uiState.lightbox != null
    ) {
        textToolbar.hide()
        focusManager.clearFocus(force = true)
    }

    LaunchedEffect(uiState.toastMessage) {
        val msg = uiState.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            viewModel.consumeToast()
        }
    }

    // Hierarchical BackHandler
    BackHandler(
        enabled = uiState.lightbox != null ||
            uiState.modalZoneId != null ||
            uiState.modalInterZoneKey != null ||
            drawerState.isOpen ||
            uiState.currentSection != AppSection.MODEL_3D
    ) {
        when {
            uiState.lightbox != null -> viewModel.closeLightbox()
            uiState.modalZoneId != null || uiState.modalInterZoneKey != null -> viewModel.closeModals()
            drawerState.isOpen -> scope.launch { drawerState.close() }
            uiState.currentSection != AppSection.MODEL_3D -> viewModel.navigateTo(AppSection.MODEL_3D)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = uiState.currentSection != AppSection.MODEL_3D && uiState.currentSection != AppSection.MAP_GPS,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.widthIn(max = 310.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.drawer_title),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
                    AppSection.entries.forEach { section ->
                        NavigationDrawerItem(
                            icon = { Icon(sectionIcon(section), contentDescription = null) },
                            label = {
                                Column {
                                    Text(section.titleAr, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        section.titleEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            selected = uiState.currentSection == section,
                            onClick = {
                                viewModel.navigateTo(section)
                                scope.launch { drawerState.close() }
                            },
                            modifier = Modifier
                                .padding(NavigationDrawerItemDefaults.ItemPadding)
                                .testTag("drawer_${section.id}")
                        )
                    }
                }
            }
        }
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = { scope.launch { drawerState.open() } },
                            modifier = Modifier.testTag("open_drawer_button")
                        ) {
                            Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.menu_open))
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = uiState.currentSection.titleAr,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${stringResource(R.string.app_name)} · ${uiState.currentSection.titleEn}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.navigateTo(AppSection.MODEL_3D) },
                            modifier = Modifier.testTag("quick_3d_btn")
                        ) {
                            Icon(
                                Icons.Default.ViewInAr,
                                contentDescription = "المجسم ثلاثي الأبعاد / 3D Model",
                                tint = if (uiState.currentSection == AppSection.MODEL_3D) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { viewModel.navigateTo(AppSection.MAP_GPS) },
                            modifier = Modifier.testTag("quick_map_btn")
                        ) {
                            Icon(
                                Icons.Default.Map,
                                contentDescription = "الخريطة / Map",
                                tint = if (uiState.currentSection == AppSection.MAP_GPS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background)
            ) {
                if (uiState.isReady) {
                    val ds = viewModel.dataset
                    when (uiState.currentSection) {
                        AppSection.MODEL_3D -> Scene3DScreen(
                            dataset = ds,
                            equipmentRows = uiState.equipmentRows,
                            activeModels3d = uiState.activeModels3d,
                            mapBitmap = viewModel.mapBitmap,
                            selectedZoneId = uiState.selectedZoneId,
                            selectedEqIndex = uiState.selectedEquipmentIndex,
                            onPickZoneOrEq = { z, eq, modal -> viewModel.selectZoneIn3D(z, eq, modal) },
                            onOpenInterZone = { k -> viewModel.openInterZoneModal(k) },
                            onOpenPhoto = { albumId, idx -> viewModel.openLightbox(albumId, idx) },
                            onFocusMap = { z, eq -> viewModel.focusMapZone(z, eq, openModal = false) },
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )
                        AppSection.MAP_GPS -> Map2DScreen(
                            dataset = ds,
                            uiState = uiState,
                            mapBitmap = viewModel.mapBitmap,
                            onSelectZoneAndEq = { z, eq, modal ->
                                viewModel.focusMapZone(z, eq, modal)
                            },
                            onOpenZoneModal = { z -> viewModel.openZoneModal(z) },
                            onOpenPhoto = { albumId, idx -> viewModel.openLightbox(albumId, idx) },
                            onToggleGps = { viewModel.toggleGps() },
                            onToggleCompass = { viewModel.toggleCompass() },
                            onToggleRecord = { viewModel.toggleRecordTrack() },
                            onSetFollow = { force -> viewModel.toggleFollowUser(force) },
                            onClearTrack = { viewModel.clearTrack() },
                            onAddCalPoint = { wx, wy, lat, lon -> viewModel.addCalibrationPoint(wx, wy, lat, lon) },
                            onSetSingleCalPoint = { wx, wy, lat, lon -> viewModel.setSingleCalibrationPoint(wx, wy, lat, lon) },
                            onRemoveCalPoint = { idx -> viewModel.removeCalibrationPoint(idx) },
                            onResetCalRef = { viewModel.resetCalibrationToReference() },
                            onClearCal = { viewModel.clearCalibration() },
                            onAveragedGps = { viewModel.averagedCalibrationGps() },
                            onRefreshPerms = { viewModel.refreshPermissions() },
                            onGoPermissions = { viewModel.navigateTo(AppSection.PERMISSIONS) },
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )
                        AppSection.PERMISSIONS -> PermissionsSettingsScreen(
                            uiState = uiState,
                            onRefreshPerms = { viewModel.refreshPermissions() },
                            onToggleGps = { viewModel.toggleGps() },
                            onUpdatePrefs = { p -> viewModel.updateGeoPrefs(p) },
                            onClearLogs = { viewModel.clearDiagLogs() },
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )
                        AppSection.AREA_GUIDE -> AreaGuideScreen(
                            dataset = ds,
                            equipmentRows = uiState.equipmentRows,
                            englishOf = { viewModel.englishOf(it) },
                            onOpenZone = { z -> viewModel.openZoneModal(z) },
                            onOpenInterZone = { k -> viewModel.openInterZoneModal(k) },
                            onOpenPhoto = { albumId, idx -> viewModel.openLightbox(albumId, idx) }
                        )
                        AppSection.EQUIPMENT -> EquipmentSearchScreen(
                            dataset = ds,
                            equipmentRows = uiState.equipmentRows,
                            onJumpMap = { z, eq -> viewModel.focusMapZone(z, eq, openModal = false) },
                            onOpenZone = { z, eq -> viewModel.openZoneModal(z, eq) },
                            onOpenPhoto = { albumId, idx -> viewModel.openLightbox(albumId, idx) }
                        )
                        AppSection.REGISTER -> EquipmentRegisterScreen(
                            dataset = ds,
                            equipmentRows = uiState.equipmentRows,
                            activeModels3d = uiState.activeModels3d,
                            logs = uiState.registerLogs,
                            isDuplicatePos = { p, o, a -> viewModel.isDuplicatePos(p, o, a) },
                            onAdd = { p, t, d, a, r -> viewModel.addEquipment(p, t, d, a, r) },
                            onEdit = { rec, p, t, d, a, r -> viewModel.editEquipment(rec, p, t, d, a, r) },
                            onToggleDelete = { rec, r -> viewModel.toggleDeleteEquipment(rec, r) },
                            onUpdateModelDims = { eqIdx, pos, oa, ob, a, b, rot, r ->
                                viewModel.updateModelDimensions(eqIdx, pos, oa, ob, a, b, rot, r)
                            },
                            onRestoreBaseline = { r -> viewModel.restoreRegisterBaseline(r) },
                            onImportRows = { rows, r -> viewModel.importRegisterRows(rows, r) },
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )
                        AppSection.AUDIT -> EngineeringAuditScreen(
                            audit = uiState.auditSummary,
                            onOpenZone = { z -> viewModel.openZoneModal(z) }
                        )
                        AppSection.CHECKLISTS -> ChecklistsScreen(
                            dataset = ds,
                            checkedItems = uiState.checkedItems,
                            englishOf = { viewModel.englishOf(it) },
                            onToggleCheck = { k -> viewModel.toggleChecklistItem(k) },
                            onOpenZone = { z -> viewModel.openZoneModal(z) }
                        )
                        AppSection.SAFETY -> SafetyEmergencyScreen(dataset = ds)
                        AppSection.PAGA -> PaGaTagsScreen(dataset = ds)
                        AppSection.QUIZ -> QuizScreen(
                            quizState = uiState.quizState,
                            onAnswer = { zid -> viewModel.answerQuiz(zid) },
                            onNext = { viewModel.nextQuizQuestion() },
                            onRestart = { viewModel.startNewQuiz() }
                        )
                    }
                }

                // Startup loading overlay
                AnimatedVisibility(
                    visible = !uiState.isReady,
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0C1729)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = Color(0xFFFB923C))
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                text = "جاري تحميل بيانات المحطة...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
        }
    }

    if (uiState.isReady) {
        val ds = viewModel.dataset
        // Zone Details Modal
        uiState.modalZoneId?.let { zid ->
            ZoneDetailModal(
                zoneId = zid,
                selectedEqIndex = uiState.modalSelectedEqIndex,
                dataset = ds,
                equipmentRows = uiState.equipmentRows,
                englishOf = { viewModel.englishOf(it) },
                onDismiss = { viewModel.closeModals() },
                onOpenPhoto = { albumId, idx -> viewModel.openLightbox(albumId, idx) },
                onFocusMap = { z, eq ->
                    viewModel.closeModals()
                    viewModel.focusMapZone(z, eq, openModal = false)
                },
                onFocus3D = { z, eq ->
                    viewModel.closeModals()
                    viewModel.selectZoneIn3D(z, eq, openModal = false)
                    viewModel.navigateTo(AppSection.MODEL_3D)
                }
            )
        }

        // Inter-Zone Gallery Modal
        uiState.modalInterZoneKey?.let { key ->
            ds.interZoneGalleries[key]?.let { gal ->
                InterZoneGalleryModal(
                    gallery = gal,
                    onDismiss = { viewModel.closeModals() },
                    onOpenPhoto = { idx -> viewModel.openLightbox(key, idx) }
                )
            }
        }

        // Full-screen Photo Lightbox
        uiState.lightbox?.let { lb ->
            PhotoLightboxOverlay(
                lightbox = lb,
                onIndexChange = { viewModel.setLightboxIndex(it) },
                onDismiss = { viewModel.closeLightbox() }
            )
        }
    }
    }
}

private fun sectionIcon(section: AppSection): ImageVector {
    return when (section) {
        AppSection.MODEL_3D -> Icons.Default.ViewInAr
        AppSection.MAP_GPS -> Icons.Default.Map
        AppSection.PERMISSIONS -> Icons.Default.AdminPanelSettings
        AppSection.AREA_GUIDE -> Icons.Default.MenuBook
        AppSection.EQUIPMENT -> Icons.Default.PrecisionManufacturing
        AppSection.REGISTER -> Icons.AutoMirrored.Filled.ListAlt
        AppSection.AUDIT -> Icons.Default.Analytics
        AppSection.CHECKLISTS -> Icons.AutoMirrored.Filled.FactCheck
        AppSection.SAFETY -> Icons.Default.HealthAndSafety
        AppSection.PAGA -> Icons.Default.Campaign
        AppSection.QUIZ -> Icons.Default.Quiz
    }
}

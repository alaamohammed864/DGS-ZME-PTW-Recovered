package com.example

import android.content.Intent
import android.content.res.Configuration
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppSection
import com.example.ui.components.InterZoneGalleryModal
import com.example.ui.components.PhotoLightboxOverlay
import com.example.ui.components.ProvideSafeTextToolbar
import com.example.ui.components.ZoneDetailModal
import com.example.ui.screens.*
import com.example.ui.theme.PtwTheme
import com.example.viewmodel.MapGpsViewModel
import com.example.viewmodel.PtwUiState
import com.example.viewmodel.PtwViewModel
import com.example.viewmodel.RegisterAuditViewModel
import com.example.viewmodel.SafetyQuizViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val deepLinkZoneFlow = MutableStateFlow<Int?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        parseDeepLink(intent)
        setContent {
            PtwTheme {
                ProvideSafeTextToolbar {
                    PtwAppRoot(
                        deepLinkZoneFlow = deepLinkZoneFlow,
                        onDeepLinkConsumed = { deepLinkZoneFlow.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseDeepLink(intent)
    }

    private fun parseDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "dgszme" || data.host != "zone") return
        val fromPath = data.pathSegments.firstOrNull()?.toIntOrNull()
        val fromQuery = data.getQueryParameter("id")?.toIntOrNull()
        val zid = fromPath ?: fromQuery ?: return
        if (zid in 1..29) {
            deepLinkZoneFlow.value = zid
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PtwAppRoot(
    deepLinkZoneFlow: MutableStateFlow<Int?>,
    onDeepLinkConsumed: () -> Unit,
    shellVm: PtwViewModel = hiltViewModel(),
    mapGpsVm: MapGpsViewModel = hiltViewModel(),
    registerVm: RegisterAuditViewModel = hiltViewModel(),
    safetyQuizVm: SafetyQuizViewModel = hiltViewModel(),
    permitsVm: com.example.viewmodel.PermitsSafetyViewModel = hiltViewModel(),
    securityVm: com.example.viewmodel.SecuritySyncViewModel = hiltViewModel(),
    glbVm: com.example.viewmodel.GlbViewModel = hiltViewModel()
) {
    val shellState by shellVm.shellState.collectAsStateWithLifecycle()
    val mapState by mapGpsVm.state.collectAsStateWithLifecycle()
    val regState by registerVm.state.collectAsStateWithLifecycle()
    val sqState by safetyQuizVm.state.collectAsStateWithLifecycle()
    val permitsState by permitsVm.state.collectAsStateWithLifecycle()
    val securityState by securityVm.state.collectAsStateWithLifecycle()
    val glbState by glbVm.state.collectAsStateWithLifecycle()
    val pendingDeepLink by deepLinkZoneFlow.collectAsStateWithLifecycle()

    val isEnglish = shellState.appLanguage == "en"
    val layoutDir = if (isEnglish) LayoutDirection.Ltr else LayoutDirection.Rtl
    val baseContext = LocalContext.current
    val localizedContext = remember(baseContext, shellState.appLanguage) {
        val locale = Locale.forLanguageTag(shellState.appLanguage)
        val config = Configuration(baseContext.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        baseContext.createConfigurationContext(config)
    }

    // Handle incoming deep links (`dgszme://zone/<id>`)
    LaunchedEffect(pendingDeepLink, shellState.isReady) {
        val zid = pendingDeepLink
        if (zid != null) {
            shellVm.handleDeepLinkZone(zid)
            if (shellState.isReady) {
                onDeepLinkConsumed()
            }
        }
    }

    // Composite state snapshot for screens that expect PtwUiState
    val uiState = remember(shellState, mapState, regState, sqState) {
        PtwUiState(
            isReady = shellState.isReady,
            currentSection = shellState.currentSection,
            selectedZoneId = shellState.selectedZoneId,
            selectedEquipmentIndex = shellState.selectedEquipmentIndex,
            modalZoneId = shellState.modalZoneId,
            modalSelectedEqIndex = shellState.modalSelectedEqIndex,
            modalInterZoneKey = shellState.modalInterZoneKey,
            lightbox = shellState.lightbox,
            equipmentRows = regState.equipmentRows,
            activeModels3d = regState.activeModels3d,
            registerLogs = regState.registerLogs,
            auditSummary = regState.auditSummary,
            mapSelectedZoneId = shellState.mapSelectedZoneId,
            mapSelectedEqIndex = shellState.mapSelectedEqIndex,
            calibrationPoints = mapState.calibrationPoints,
            transform = mapState.transform,
            gpsOn = mapState.gpsOn,
            gpsFix = mapState.gpsFix,
            gpsCount = mapState.gpsCount,
            compassOn = mapState.compassOn,
            compassHeading = mapState.compassHeading,
            isRecording = mapState.isRecording,
            trackPoints = mapState.trackPoints,
            followUser = mapState.followUser,
            hazardAlertText = mapState.hazardAlertText,
            geoStatusNote = mapState.geoStatusNote,
            geoPrefs = mapState.geoPrefs,
            diagLogs = mapState.diagLogs,
            hasLocationPerm = mapState.hasLocationPerm,
            hasFineLocation = mapState.hasFineLocation,
            isLocationServicesEnabled = mapState.isLocationServicesEnabled,
            locationNeedsSystemSettings = mapState.locationNeedsSystemSettings,
            activeLocationProviders = mapState.activeLocationProviders,
            hasNotificationPerm = mapState.hasNotificationPerm,
            hasCompassSensor = mapState.hasCompassSensor,
            checkedItems = sqState.checkedItems,
            quizState = sqState.quizState,
            toastMessage = shellState.toastMessage
        )
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    val textToolbar = LocalTextToolbar.current

    LaunchedEffect(
        shellState.currentSection,
        drawerState.isOpen,
        shellState.modalZoneId,
        shellState.modalInterZoneKey,
        shellState.lightbox != null
    ) {
        textToolbar.hide()
        focusManager.clearFocus(force = true)
    }

    LaunchedEffect(shellState.toastMessage) {
        val msg = shellState.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            shellVm.consumeToast()
        }
    }
    LaunchedEffect(mapState.lastMessage) {
        val msg = mapState.lastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            mapGpsVm.consumeMessage()
        }
    }
    LaunchedEffect(regState.lastMessage) {
        val msg = regState.lastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            registerVm.consumeMessage()
        }
    }
    LaunchedEffect(permitsState.lastMessage) {
        val msg = permitsState.lastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            permitsVm.consumeMessage()
        }
    }
    LaunchedEffect(securityState.lastMessage) {
        val msg = securityState.lastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            securityVm.consumeMessage()
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDir,
        LocalContext provides localizedContext
    ) {
        BackHandler(
            enabled = shellState.lightbox != null ||
                shellState.modalZoneId != null ||
                shellState.modalInterZoneKey != null ||
                drawerState.isOpen ||
                shellState.currentSection != AppSection.MODEL_3D
        ) {
            when {
                shellState.lightbox != null -> shellVm.closeLightbox()
                shellState.modalZoneId != null || shellState.modalInterZoneKey != null -> shellVm.closeModals()
                drawerState.isOpen -> scope.launch { drawerState.close() }
                shellState.currentSection != AppSection.MODEL_3D -> shellVm.navigateTo(AppSection.MODEL_3D)
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = shellState.currentSection != AppSection.MODEL_3D && shellState.currentSection != AppSection.MAP_GPS,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.widthIn(max = 310.dp)) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = localizedContext.getString(R.string.app_name),
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = localizedContext.getString(R.string.drawer_title),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = { shellVm.toggleLanguage() },
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("drawer_lang_switch_btn")
                                ) {
                                    Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(localizedContext.getString(R.string.action_switch_lang))
                                }
                            }
                            HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
                            AppSection.entries.forEach { section ->
                                val primaryTitle = if (isEnglish) section.titleEn else section.titleAr
                                val secondaryTitle = if (isEnglish) section.titleAr else section.titleEn
                                NavigationDrawerItem(
                                    icon = { Icon(sectionIcon(section), contentDescription = null) },
                                    label = {
                                        Column {
                                            Text(primaryTitle, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                secondaryTitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    selected = shellState.currentSection == section,
                                    onClick = {
                                        shellVm.navigateTo(section)
                                        if (section == AppSection.PERMISSIONS) mapGpsVm.refreshPermissions()
                                        if (section == AppSection.SECURITY) securityVm.refresh()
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
                                    Icon(
                                        Icons.Default.Menu,
                                        contentDescription = localizedContext.getString(R.string.menu_open)
                                    )
                                }
                            },
                            title = {
                                Column {
                                    Text(
                                        text = if (isEnglish) shellState.currentSection.titleEn else shellState.currentSection.titleAr,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${localizedContext.getString(R.string.app_name)} · ${if (isEnglish) shellState.currentSection.titleAr else shellState.currentSection.titleEn}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            actions = {
                                TextButton(
                                    onClick = { shellVm.toggleLanguage() },
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("topbar_lang_switch_btn")
                                ) {
                                    Text(
                                        text = localizedContext.getString(R.string.action_switch_lang),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                                IconButton(
                                    onClick = { shellVm.navigateTo(AppSection.MODEL_3D) },
                                    modifier = Modifier.testTag("quick_3d_btn")
                                ) {
                                    Icon(
                                        Icons.Default.ViewInAr,
                                        contentDescription = localizedContext.getString(R.string.action_3d),
                                        tint = if (shellState.currentSection == AppSection.MODEL_3D) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { shellVm.navigateTo(AppSection.MAP_GPS) },
                                    modifier = Modifier.testTag("quick_map_btn")
                                ) {
                                    Icon(
                                        Icons.Default.Map,
                                        contentDescription = localizedContext.getString(R.string.action_map),
                                        tint = if (shellState.currentSection == AppSection.MAP_GPS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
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
                        if (shellState.isReady) {
                            val ds = shellVm.dataset
                            when (shellState.currentSection) {
                                AppSection.MODEL_3D -> Scene3DScreen(
                                    dataset = ds,
                                    equipmentRows = regState.equipmentRows,
                                    activeModels3d = regState.activeModels3d,
                                    mapBitmap = shellVm.mapBitmap,
                                    selectedZoneId = shellState.selectedZoneId,
                                    selectedEqIndex = shellState.selectedEquipmentIndex,
                                    onPickZoneOrEq = { z, eq, modal -> shellVm.selectZoneIn3D(z, eq, modal) },
                                    onOpenInterZone = { k -> shellVm.openInterZoneModal(k) },
                                    onOpenPhoto = { albumId, idx -> shellVm.openLightbox(albumId, idx) },
                                    onFocusMap = { z, eq -> shellVm.focusMapZone(z, eq, openModal = false) },
                                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                                    glbState = glbState,
                                    permits = permitsState.permits,
                                    calibratedMetersPerUnit = mapState.transform?.let { kotlin.math.hypot(it.p, it.q) },
                                    onInspectGlbBytes = { glbVm.inspectGlbBytes(it) },
                                    onSaveViewpoint = { zid, name, c -> glbVm.saveViewpoint(zid, name, c.th, c.ph, c.ds, c.tx, c.tz) },
                                    onDeleteViewpoint = { id -> glbVm.deleteViewpoint(id) }
                                )
                                AppSection.MAP_GPS -> Map2DScreen(
                                    dataset = ds,
                                    uiState = uiState,
                                    mapBitmap = shellVm.mapBitmap,
                                    onSelectZoneAndEq = { z, eq, modal -> shellVm.focusMapZone(z, eq, modal) },
                                    onOpenZoneModal = { z -> shellVm.openZoneModal(z) },
                                    onOpenPhoto = { albumId, idx -> shellVm.openLightbox(albumId, idx) },
                                    onToggleGps = { mapGpsVm.toggleGps() },
                                    onToggleCompass = { mapGpsVm.toggleCompass() },
                                    onToggleRecord = { mapGpsVm.toggleRecordTrack() },
                                    onSetFollow = { force -> mapGpsVm.toggleFollowUser(force) },
                                    onClearTrack = { mapGpsVm.clearTrack() },
                                    onAddCalPoint = { wx, wy, lat, lon -> mapGpsVm.addCalibrationPoint(wx, wy, lat, lon) },
                                    onSetSingleCalPoint = { wx, wy, lat, lon -> mapGpsVm.setSingleCalibrationPoint(wx, wy, lat, lon) },
                                    onRemoveCalPoint = { idx -> mapGpsVm.removeCalibrationPoint(idx) },
                                    onResetCalRef = { mapGpsVm.resetCalibrationToReference() },
                                    onClearCal = { mapGpsVm.clearCalibration() },
                                    onAveragedGps = { mapGpsVm.averagedCalibrationGps() },
                                    onRefreshPerms = { mapGpsVm.refreshPermissions() },
                                    onGoPermissions = {
                                        shellVm.navigateTo(AppSection.PERMISSIONS)
                                        mapGpsVm.refreshPermissions()
                                    },
                                    onUpdatePrefs = { p -> mapGpsVm.updateGeoPrefs(p) },
                                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                                )
                                AppSection.PERMISSIONS -> PermissionsSettingsScreen(
                                    uiState = uiState,
                                    onRefreshPerms = { mapGpsVm.refreshPermissions() },
                                    onToggleGps = { mapGpsVm.toggleGps() },
                                    onUpdatePrefs = { p -> mapGpsVm.updateGeoPrefs(p) },
                                    onClearLogs = { mapGpsVm.clearDiagLogs() },
                                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                                )
                                AppSection.AREA_GUIDE -> AreaGuideScreen(
                                    dataset = ds,
                                    equipmentRows = regState.equipmentRows,
                                    englishOf = { shellVm.englishOf(it) },
                                    onOpenZone = { z -> shellVm.openZoneModal(z) },
                                    onOpenInterZone = { k -> shellVm.openInterZoneModal(k) },
                                    onOpenPhoto = { albumId, idx -> shellVm.openLightbox(albumId, idx) }
                                )
                                AppSection.EQUIPMENT -> EquipmentSearchScreen(
                                    dataset = ds,
                                    equipmentRows = regState.equipmentRows,
                                    onJumpMap = { z, eq -> shellVm.focusMapZone(z, eq, openModal = false) },
                                    onOpenZone = { z, eq -> shellVm.openZoneModal(z, eq) },
                                    onOpenPhoto = { albumId, idx -> shellVm.openLightbox(albumId, idx) }
                                )
                                AppSection.REGISTER -> EquipmentRegisterScreen(
                                    dataset = ds,
                                    equipmentRows = regState.equipmentRows,
                                    activeModels3d = regState.activeModels3d,
                                    logs = regState.registerLogs,
                                    isDuplicatePos = { p, o, a -> registerVm.isDuplicatePos(p, o, a) },
                                    onAdd = { p, t, d, a, r -> registerVm.addEquipment(p, t, d, a, r) },
                                    onEdit = { rec, p, t, d, a, r -> registerVm.editEquipment(rec, p, t, d, a, r) },
                                    onToggleDelete = { rec, r -> registerVm.toggleDeleteEquipment(rec, r) },
                                    onUpdateModelDims = { eqIdx, pos, oa, ob, a, b, rot, r ->
                                        registerVm.updateModelDimensions(eqIdx, pos, oa, ob, a, b, rot, r)
                                    },
                                    onRestoreBaseline = { r -> registerVm.restoreRegisterBaseline(r) },
                                    onImportRows = { rows, r -> registerVm.importRegisterRows(rows, r) },
                                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                                )
                                AppSection.AUDIT -> EngineeringAuditScreen(
                                    audit = regState.auditSummary,
                                    onOpenZone = { z -> shellVm.openZoneModal(z) }
                                )
                                AppSection.CHECKLISTS -> ChecklistsScreen(
                                    dataset = ds,
                                    checkedItems = sqState.checkedItems,
                                    englishOf = { shellVm.englishOf(it) },
                                    onToggleCheck = { k -> safetyQuizVm.toggleChecklistItem(k) },
                                    onOpenZone = { z -> shellVm.openZoneModal(z) }
                                )
                                AppSection.PERMITS -> PermitsSafetyScreen(
                                    dataset = ds,
                                    state = permitsState,
                                    onCreatePermit = { type, areaId, title, contractor, source, dur, notes ->
                                        permitsVm.createPermit(type, areaId, title, contractor, source, dur, notes)
                                    },
                                    onToggleChecklist = { pid, k -> permitsVm.togglePermitChecklistItem(pid, k) },
                                    onTransitionPermit = { pid, st, by -> permitsVm.transitionPermit(pid, st, by) },
                                    onDeletePermit = { pid -> permitsVm.deletePermit(pid) },
                                    onRecordGasTest = { a, pNo, o2, lel, h2s, co, tester, dev ->
                                        permitsVm.recordGasTest(a, pNo, o2, lel, h2s, co, tester, dev)
                                    },
                                    onDeleteGasTest = { id -> permitsVm.deleteGasTest(id) },
                                    onSaveJsa = { title, a, pNo, steps, prep, sup, pSig, sSig ->
                                        permitsVm.saveJsa(title, a, pNo, steps, prep, sup, pSig, sSig)
                                    },
                                    onDeleteJsa = { id -> permitsVm.deleteJsa(id) },
                                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                                )
                                AppSection.QR_LABELS -> QrSignageScreen(
                                    dataset = ds,
                                    equipmentRows = regState.equipmentRows,
                                    onOpenZone = { z -> shellVm.openZoneModal(z) },
                                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                                )
                                AppSection.SECURITY -> SecuritySyncScreen(
                                    state = securityState,
                                    onSetupOrUpdatePin = { a, np, cp -> securityVm.setupOrUpdatePin(a, np, cp) },
                                    onUnlockWithPin = { r, a, p -> securityVm.unlockRoleWithPin(r, a, p) },
                                    onUnlockBiometric = { r -> securityVm.unlockRoleViaBiometric(r) },
                                    onLockViewer = { securityVm.lockToViewer() },
                                    onVerifyAudit = { securityVm.verifyAuditChainNow() },
                                    onExportAuditJson = { securityVm.exportAuditChainJson() },
                                    onCreateBackupJson = { pp -> securityVm.createEncryptedBackupEnvelopeJson(pp) },
                                    onRestoreBackup = { env, pp -> securityVm.restoreEncryptedBackup(env, pp) },
                                    onSaveTrustedKey = { k -> securityVm.saveTrustedPublicKey(k) },
                                    onVerifySignedManifest = { m -> securityVm.verifyAndApplySignedManifest(m) },
                                    onSaveSyncUrl = { u -> securityVm.saveSyncUrl(u) },
                                    onRunManualSync = { securityVm.runManualSync() },
                                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                                )
                                AppSection.SAFETY -> SafetyEmergencyScreen(
                                    dataset = ds,
                                    emergencyContacts = permitsState.emergencyContacts,
                                    incidentReports = permitsState.incidentReports,
                                    onUpdateContact = { id, ph -> permitsVm.updateEmergencyContact(id, ph) },
                                    onAddIncident = { a, t, d, r -> permitsVm.addIncidentReport(a, t, d, r) }
                                )
                                AppSection.PAGA -> PaGaTagsScreen(dataset = ds)
                                AppSection.QUIZ -> QuizScreen(
                                    quizState = sqState.quizState,
                                    onAnswer = { zid -> safetyQuizVm.answerQuiz(zid) },
                                    onNext = { safetyQuizVm.nextQuizQuestion() },
                                    onRestart = { safetyQuizVm.startNewQuiz() },
                                    sqState = sqState,
                                    onSelectLevel = { safetyQuizVm.selectQuizLevel(it) },
                                    onTraineeNameChange = { safetyQuizVm.setTraineeName(it) },
                                    onAnswerBank = { safetyQuizVm.answerBankQuestion(it) },
                                    onNextBank = { safetyQuizVm.nextBankQuestion() }
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = !shellState.isReady,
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
                                        text = localizedContext.getString(R.string.app_name),
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White
                                    )
                                    Text(
                                        text = localizedContext.getString(R.string.loading_plant_data),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (shellState.isReady) {
                val ds = shellVm.dataset
                shellState.modalZoneId?.let { zid ->
                    ZoneDetailModal(
                        zoneId = zid,
                        selectedEqIndex = shellState.modalSelectedEqIndex,
                        dataset = ds,
                        equipmentRows = regState.equipmentRows,
                        englishOf = { shellVm.englishOf(it) },
                        onDismiss = { shellVm.closeModals() },
                        onOpenPhoto = { albumId, idx -> shellVm.openLightbox(albumId, idx) },
                        onFocusMap = { z, eq ->
                            shellVm.closeModals()
                            shellVm.focusMapZone(z, eq, openModal = false)
                        },
                        onFocus3D = { z, eq ->
                            shellVm.closeModals()
                            shellVm.selectZoneIn3D(z, eq, openModal = false)
                            shellVm.navigateTo(AppSection.MODEL_3D)
                        }
                    )
                }

                shellState.modalInterZoneKey?.let { key ->
                    ds.interZoneGalleries[key]?.let { gal ->
                        InterZoneGalleryModal(
                            gallery = gal,
                            onDismiss = { shellVm.closeModals() },
                            onOpenPhoto = { idx -> shellVm.openLightbox(key, idx) }
                        )
                    }
                }

                shellState.lightbox?.let { lb ->
                    PhotoLightboxOverlay(
                        lightbox = lb,
                        onIndexChange = { shellVm.setLightboxIndex(it) },
                        onDismiss = { shellVm.closeLightbox() }
                    )
                }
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
        AppSection.PERMITS -> Icons.Default.Assignment
        AppSection.QR_LABELS -> Icons.Default.QrCode2
        AppSection.SECURITY -> Icons.Default.Security
        AppSection.SAFETY -> Icons.Default.HealthAndSafety
        AppSection.PAGA -> Icons.Default.Campaign
        AppSection.QUIZ -> Icons.Default.Quiz
    }
}

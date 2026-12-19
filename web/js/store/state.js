// Centralized application store for DGS ZME PTW Web (Item 9 & Item 10)
import { PlantMath } from '../core/math.js';
import { getLocale } from '../core/i18n.js';
import { loadPersistedStateWithMigration, savePersistedState } from './db.js';

export const SECTIONS = [
  { id: 'm3', icon: '🧊', titleAr: 'المجسم ثلاثي الأبعاد', titleEn: '3D Plant Model' },
  { id: 'mp', icon: '🗺️', titleAr: 'الخريطة والموقع وGPS', titleEn: 'Map, Location & GPS' },
  { id: 'gd', icon: '📖', titleAr: 'دليل المناطق', titleEn: 'Area Guide' },
  { id: 'eq', icon: '⚙️', titleAr: 'المعدات والبحث', titleEn: 'Equipment & Search' },
  { id: 'rg', icon: '📋', titleAr: 'سجل المعدات (تعديل وتصدير)', titleEn: 'Equipment Register' },
  { id: 'audit', icon: '📊', titleAr: 'تدقيق النموذج الهندسي', titleEn: 'Engineering Model Audit' },
  { id: 'ck', icon: '☑️', titleAr: 'قوائم التحقق', titleEn: 'Checklists' },
  { id: 'ptw', icon: '📝', titleAr: 'تصاريح العمل وSIMOPS والغاز', titleEn: 'Permits, SIMOPS & Gas' },
  { id: 'qr', icon: '🔳', titleAr: 'رموز QR والطباعة', titleEn: 'QR Codes & Signage' },
  { id: 'sec', icon: '🔐', titleAr: 'الأمان والتدقيق والمزامنة', titleEn: 'Security, Audit & Sync' },
  { id: 'sf', icon: '🦺', titleAr: 'السلامة والطوارئ', titleEn: 'Safety & Emergency' },
  { id: 'pg', icon: '📢', titleAr: 'وسوم PA/GA', titleEn: 'PA/GA Tags' },
  { id: 'qz', icon: '❓', titleAr: 'اختبار تدريبي', titleEn: 'Training Quiz' }
];

export const appState = {
  dataset: null,
  photos: null,
  validationReport: null,
  mapImage: typeof Image !== 'undefined' ? new Image() : null,
  section: 'm3',
  locale: 'ar',
  // Selection
  selectedZoneId: null,
  selectedEqIndex: null,
  // 3D state
  cam: { th: 0.6, ph: 0.95, ds: 260, tx: 0, tz: 0 },
  vis: {
    zones: true, equipment: true, labels: true, posTags: false, interArea: true,
    photoStructs: false, baseMap: true, grid: false, pipes: false, proposed: false,
    isolate: false, explode: false, measureMode: false,
    sectionPlaneEnabled: false, sectionPlaneY: 8, colorMode: 'CAD', disciplineFilter: 'ALL'
  },
  toolsExpanded: false,
  measurePoints: [],
  hitTargets3D: [],
  glbMappings: [],
  eqLayerMap: {},
  glbManifest: { availableZones: 0, totalZones: 29 },
  savedViewpoints: [],
  // 2D Map & GPS state
  mapView: { x: 2190, y: 1240, scale: 0.3, fitted: false },
  mapSelectedZoneId: 0,
  mapSelectedEqIndex: -1,
  calPanelOpen: false,
  pendingCalWorld: null,
  calibrationPoints: [],
  transform: null,
  gpsWatchId: null,
  gpsOn: false,
  gpsFix: null,
  recentFixes: [],
  followUser: false,
  isRecording: false,
  trackPoints: [],
  compassHeading: null,
  hazardAlertText: null,
  hazardHysteresis: { activeKey: '', pendingKey: '', pendingHits: 0, missCount: 0 },
  hazardConfirmCount: 2,
  hazardClearCount: 3,
  windOverlayEnabled: true,
  windFromDeg: 315,
  windPanelOpen: false,
  wakeLockActive: false,
  geoStatusNote: null,
  gpsExpanded: false,
  // Persisted register & checklists
  overlay: { edited: {}, deleted: [], added: [], modelOverrides: {}, logs: [] },
  equipmentRows: [],
  activeModels3d: [],
  auditSummary: null,
  checkedItems: new Set(),
  // Phase (د): Permits, Gas, JSA, Emergency & Extended Quiz
  permits: [],
  gasTests: [],
  jsaRecords: [],
  emergencyContacts: [],
  incidentReports: [],
  quizAttempts: [],
  quizBank: [],
  quizLevel: 'ZONES',
  traineeName: '',
  // Phase (هـ): Security, Audit Chain, Sync & Signed Updates
  activeRole: 'VIEWER',
  actorName: '',
  auditChain: [],
  securityConfig: null,
  syncConfig: { deviceId: 'web-local', url: '', lastSyncMs: 0 },
  syncConflicts: [],
  remoteDatasetMeta: null,
  // Quiz
  quiz: { questions: [], options: [], idx: 0, score: 0, chosen: null, finished: false },
  // Filters
  guideQuery: '',
  guideType: null,
  eqQuery: '',
  eqArea: null,
  regQuery: '',
  pagaQuery: '',
  mapSearchQuery: '',
  // Lightbox
  lightbox: null
};

export async function loadPersisted() {
  const parsed = await loadPersistedStateWithMigration();
  if (parsed.overlay) {
    appState.overlay = { edited: {}, deleted: [], added: [], modelOverrides: {}, logs: [], ...parsed.overlay };
  }
  if (Array.isArray(parsed.trackPoints)) appState.trackPoints = parsed.trackPoints;
  if (Array.isArray(parsed.checkedItems)) appState.checkedItems = new Set(parsed.checkedItems);
  if (Array.isArray(parsed.permits)) appState.permits = parsed.permits;
  if (Array.isArray(parsed.gasTests)) appState.gasTests = parsed.gasTests;
  if (Array.isArray(parsed.jsaRecords)) appState.jsaRecords = parsed.jsaRecords;
  if (Array.isArray(parsed.emergencyContacts)) appState.emergencyContacts = parsed.emergencyContacts;
  if (Array.isArray(parsed.incidentReports)) appState.incidentReports = parsed.incidentReports;
  if (Array.isArray(parsed.quizAttempts)) appState.quizAttempts = parsed.quizAttempts;
  if (Array.isArray(parsed.auditChain)) appState.auditChain = parsed.auditChain;
  if (parsed.securityConfig) {
    appState.securityConfig = parsed.securityConfig;
    appState.actorName = parsed.securityConfig.actorName || '';
  }
  if (parsed.syncConfig) {
    appState.syncConfig = parsed.syncConfig;
  } else {
    const rnd = (typeof crypto !== 'undefined' && crypto.randomUUID)
      ? crypto.randomUUID().slice(0, 8)
      : Math.random().toString(36).slice(2, 10);
    appState.syncConfig = { deviceId: `web-${rnd}`, url: '', lastSyncMs: 0 };
  }
  if (Array.isArray(parsed.syncConflicts)) appState.syncConflicts = parsed.syncConflicts;
  if (parsed.remoteDatasetMeta) appState.remoteDatasetMeta = parsed.remoteDatasetMeta;
  if (Array.isArray(parsed.savedViewpoints)) appState.savedViewpoints = parsed.savedViewpoints;
  appState.locale = parsed.locale === 'en' ? 'en' : 'ar';

  const cal = Array.isArray(parsed.calibrationPoints) ? parsed.calibrationPoints : [];
  const seeded = parsed.refVersion === 1;
  const isFarOff = cal.length > 0 && cal.every(p =>
    PlantMath.distanceMeters(
      PlantMath.DEFAULT_REFERENCE_POINT.lat,
      PlantMath.DEFAULT_REFERENCE_POINT.lon,
      p.lat,
      p.lon
    ) > 20000
  );
  if (cal.length === 0 || (!seeded && isFarOff)) {
    appState.calibrationPoints = [{ ...PlantMath.DEFAULT_REFERENCE_POINT }];
    appState.transform = PlantMath.solveCalibration(appState.calibrationPoints);
    await savePersisted();
  } else {
    appState.calibrationPoints = cal;
    appState.transform = PlantMath.solveCalibration(cal);
    if (!seeded) await savePersisted();
  }
  return appState.locale;
}

export function savePersisted() {
  return savePersistedState({
    refVersion: 1,
    overlay: appState.overlay,
    calibrationPoints: appState.calibrationPoints,
    trackPoints: appState.trackPoints,
    checkedItems: appState.checkedItems,
    locale: getLocale(),
    permits: appState.permits,
    gasTests: appState.gasTests,
    jsaRecords: appState.jsaRecords,
    emergencyContacts: appState.emergencyContacts,
    incidentReports: appState.incidentReports,
    quizAttempts: appState.quizAttempts,
    auditChain: appState.auditChain,
    securityConfig: appState.securityConfig,
    syncConfig: appState.syncConfig,
    syncConflicts: appState.syncConflicts,
    remoteDatasetMeta: appState.remoteDatasetMeta,
    savedViewpoints: appState.savedViewpoints
  });
}

export function esc(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

export function englishOf(arText) {
  if (!arText || !appState.dataset) return null;
  const norm = arText.replace(/\s+/g, ' ').trim();
  const tr = appState.dataset.translations || {};
  if (tr[norm]) return tr[norm];
  let m = norm.match(/^منطقة\s+(\d+)$/);
  if (m) return `Area ${m[1]}`;
  m = norm.match(/^المنطقة\s+(\d+)$/);
  if (m) return `Area ${m[1]}`;
  m = norm.match(/^(?:ال)?منطقة\s+(\d+)\s*[—–-]\s*(.+)$/);
  if (m) return `Area ${m[1]} — ${tr[m[2].trim()] || m[2].trim()}`;
  return null;
}

export function zoneColor(zoneId) {
  const zp = appState.dataset.zonePolygons[String(zoneId)];
  if (zp) return zp.c;
  const z = appState.dataset.zones.find(x => x.id === zoneId);
  return z && appState.dataset.types[z.type] ? appState.dataset.types[z.type][0] : '#607D8B';
}

export function relatedInterGalleries(zoneId) {
  const out = [];
  for (const [key, gal] of Object.entries(appState.photos?.interZoneGalleries || {})) {
    const nums = (gal.relation || '').match(/\d+/g) || [];
    if (nums.some(n => Number(n) === zoneId)) out.push({ key, ...gal });
  }
  return out;
}

export function rebuildRegisterAndAudit() {
  const ds = appState.dataset;
  const ov = appState.overlay;
  const linkedSet = new Set(ds.models3d.filter(m => m.eqIndex >= 0).map(m => m.eqIndex));
  const delSet = new Set(ov.deleted || []);
  const rows = [];

  for (const orig of ds.equipment) {
    const ed = ov.edited[String(orig.index)];
    const cur = ed ? { ...orig, ...ed } : { ...orig };
    const isModified = !!ed && (ed.pos !== orig.pos || ed.tag !== orig.tag || ed.desc !== orig.desc || ed.areaId !== orig.areaId);
    rows.push({
      ...cur,
      index: orig.index,
      isAdded: false,
      addedIdx: -1,
      isDeleted: delSet.has(orig.index),
      isModified,
      hasModel: linkedSet.has(orig.index)
    });
  }
  (ov.added || []).forEach((a, idx) => {
    rows.push({ ...a, index: -1, isAdded: true, addedIdx: idx, isDeleted: false, isModified: false, hasModel: false });
  });

  const activeModels = ds.models3d.map(m => {
    const mo = m.eqIndex >= 0 ? ov.modelOverrides[String(m.eqIndex)] : null;
    return mo ? { ...m, a: mo.a, b: mo.b, rot: mo.rot } : m;
  });

  appState.equipmentRows = rows;
  appState.activeModels3d = activeModels;
  appState.auditSummary = PlantMath.buildAudit(ds, rows.filter(r => !r.isDeleted), activeModels);
}

export function buildNewQuiz() {
  const pool = appState.dataset.zones.slice().sort(() => Math.random() - 0.5).slice(0, 10);
  const options = pool.map(q => {
    const others = appState.dataset.zones.filter(z => z.id !== q.id).sort(() => Math.random() - 0.5).slice(0, 3);
    return [q, ...others].sort(() => Math.random() - 0.5);
  });
  appState.quiz = { questions: pool, options, idx: 0, score: 0, chosen: null, finished: false };
}

export function downloadTextFile(filename, content, mime) {
  const blob = new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

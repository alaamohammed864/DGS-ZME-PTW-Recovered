// IndexedDB storage engine replacing localStorage, with automatic one-time migration (Item 10)
const DB_NAME = 'dgs_zme_ptw_db';
const DB_VERSION = 1;
const STORE_KV = 'kv';
const LEGACY_STORAGE_KEY = 'dgs_zme_ptw_web_v1';

let dbPromise = null;

function openDb() {
  if (dbPromise) return dbPromise;
  dbPromise = new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      resolve(null);
      return;
    }
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_KV)) {
        db.createObjectStore(STORE_KV);
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
  return dbPromise;
}

export async function idbGet(key) {
  const db = await openDb();
  if (!db) return null;
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_KV, 'readonly');
    const req = tx.objectStore(STORE_KV).get(key);
    req.onsuccess = () => resolve(req.result ?? null);
    req.onerror = () => reject(req.error);
  });
}

export async function idbSet(key, value) {
  const db = await openDb();
  if (!db) return;
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_KV, 'readwrite');
    tx.objectStore(STORE_KV).put(value, key);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

/**
 * Loads persisted state from IndexedDB. On first boot, automatically migrates
 * any legacy data stored under localStorage['dgs_zme_ptw_web_v1'].
 */
export async function loadPersistedStateWithMigration() {
  const migratedFlag = await idbGet('migrated_from_ls_v1');
  if (!migratedFlag) {
    try {
      const raw = typeof localStorage !== 'undefined' ? localStorage.getItem(LEGACY_STORAGE_KEY) : null;
      if (raw) {
        const legacy = JSON.parse(raw) || {};
        if (legacy.overlay) await idbSet('overlay', legacy.overlay);
        if (Array.isArray(legacy.calibrationPoints)) await idbSet('calibrationPoints', legacy.calibrationPoints);
        if (Array.isArray(legacy.trackPoints)) await idbSet('trackPoints', legacy.trackPoints);
        if (Array.isArray(legacy.checkedItems)) await idbSet('checkedItems', legacy.checkedItems);
        if (legacy.refVersion) await idbSet('refVersion', legacy.refVersion);
      }
    } catch (_) {
      // Ignore malformed legacy localStorage data
    }
    await idbSet('migrated_from_ls_v1', true);
  }

  const [
    overlay, calibrationPoints, trackPoints, checkedItems, refVersion, locale,
    permits, gasTests, jsaRecords, emergencyContacts, incidentReports, quizAttempts,
    auditChain, securityConfig, syncConfig, syncConflicts, remoteDatasetMeta, savedViewpoints
  ] = await Promise.all([
    idbGet('overlay'),
    idbGet('calibrationPoints'),
    idbGet('trackPoints'),
    idbGet('checkedItems'),
    idbGet('refVersion'),
    idbGet('locale'),
    idbGet('permits'),
    idbGet('gasTests'),
    idbGet('jsaRecords'),
    idbGet('emergencyContacts'),
    idbGet('incidentReports'),
    idbGet('quizAttempts'),
    idbGet('auditChain'),
    idbGet('securityConfig'),
    idbGet('syncConfig'),
    idbGet('syncConflicts'),
    idbGet('remoteDatasetMeta'),
    idbGet('savedViewpoints')
  ]);

  return {
    overlay: overlay || null,
    calibrationPoints: Array.isArray(calibrationPoints) ? calibrationPoints : [],
    trackPoints: Array.isArray(trackPoints) ? trackPoints : [],
    checkedItems: Array.isArray(checkedItems) ? checkedItems : [],
    refVersion: refVersion ?? 0,
    locale: locale === 'en' ? 'en' : 'ar',
    permits: Array.isArray(permits) ? permits : [],
    gasTests: Array.isArray(gasTests) ? gasTests : [],
    jsaRecords: Array.isArray(jsaRecords) ? jsaRecords : [],
    emergencyContacts: Array.isArray(emergencyContacts) ? emergencyContacts : null,
    incidentReports: Array.isArray(incidentReports) ? incidentReports : [],
    quizAttempts: Array.isArray(quizAttempts) ? quizAttempts : [],
    auditChain: Array.isArray(auditChain) ? auditChain : [],
    securityConfig: securityConfig || null,
    syncConfig: syncConfig || null,
    syncConflicts: Array.isArray(syncConflicts) ? syncConflicts : [],
    remoteDatasetMeta: remoteDatasetMeta || null,
    savedViewpoints: Array.isArray(savedViewpoints) ? savedViewpoints : []
  };
}

export async function savePersistedState({
  overlay, calibrationPoints, trackPoints, checkedItems, refVersion = 1, locale = 'ar',
  permits, gasTests, jsaRecords, emergencyContacts, incidentReports, quizAttempts,
  auditChain, securityConfig, syncConfig, syncConflicts, remoteDatasetMeta, savedViewpoints
}) {
  try {
    const writes = [
      idbSet('refVersion', refVersion),
      idbSet('overlay', overlay),
      idbSet('calibrationPoints', calibrationPoints),
      idbSet('trackPoints', trackPoints),
      idbSet('checkedItems', Array.from(checkedItems || [])),
      idbSet('locale', locale)
    ];
    if (Array.isArray(permits)) writes.push(idbSet('permits', permits));
    if (Array.isArray(gasTests)) writes.push(idbSet('gasTests', gasTests));
    if (Array.isArray(jsaRecords)) writes.push(idbSet('jsaRecords', jsaRecords));
    if (Array.isArray(emergencyContacts)) writes.push(idbSet('emergencyContacts', emergencyContacts));
    if (Array.isArray(incidentReports)) writes.push(idbSet('incidentReports', incidentReports));
    if (Array.isArray(quizAttempts)) writes.push(idbSet('quizAttempts', quizAttempts));
    if (Array.isArray(auditChain)) writes.push(idbSet('auditChain', auditChain));
    if (securityConfig !== undefined) writes.push(idbSet('securityConfig', securityConfig));
    if (syncConfig !== undefined) writes.push(idbSet('syncConfig', syncConfig));
    if (Array.isArray(syncConflicts)) writes.push(idbSet('syncConflicts', syncConflicts));
    if (remoteDatasetMeta !== undefined) writes.push(idbSet('remoteDatasetMeta', remoteDatasetMeta));
    if (Array.isArray(savedViewpoints)) writes.push(idbSet('savedViewpoints', savedViewpoints));
    await Promise.all(writes);
  } catch (_) {
    // Fallback safety: do not crash UI if IndexedDB quota is exceeded
  }
}

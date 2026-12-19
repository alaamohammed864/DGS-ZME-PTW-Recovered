// GPS, geofence hazard checks, and Helmert calibration controller (Item 9)
import { PlantMath } from './math.js';
import { diagnostics } from './diagnostics.js';
import { appState, savePersisted } from '../store/state.js';

let _showToast = () => {};
let _renderSection = () => {};
let _updateGpsUi = () => {};

export function bindGpsCallbacks({ showToast, renderSection, updateGpsUiInPlace }) {
  _showToast = showToast;
  _renderSection = renderSection;
  _updateGpsUi = updateGpsUiInPlace;
}

export function onNewGpsPosition(pos) {
  const c = pos.coords;
  const now = Date.now();
  const rawFix = {
    lat: c.latitude,
    lon: c.longitude,
    acc: c.accuracy || 25,
    heading: c.heading,
    speed: c.speed,
    timeMs: pos.timestamp || now,
    rxTimeMs: now,
    provider: c.accuracy && c.accuracy <= 25 ? 'GPS عالي الدقة' : 'تحديد الشبكة / المتصفح'
  };

  const prev = appState.gpsFix;
  if (prev && (now - prev.rxTimeMs) < 12000 && prev.acc <= 25 && rawFix.acc > Math.max(45, prev.acc * 2.5)) {
    return;
  }

  const upgradingPrecision = prev && prev.acc > 45 && rawFix.acc <= 25;
  if (prev && !upgradingPrecision && (now - prev.rxTimeMs) < 30000) {
    const dt = Math.max(0.5, (rawFix.timeMs - prev.timeMs) / 1000);
    const dd = PlantMath.distanceMeters(prev.lat, prev.lon, rawFix.lat, rawFix.lon);
    if (dd / dt > 55 && dd > 3 * Math.max(rawFix.acc, prev.acc)) {
      return;
    }
  }

  appState.recentFixes.push(rawFix);
  appState.recentFixes = appState.recentFixes.filter(f => f.rxTimeMs >= now - 25000);

  let fix = rawFix;
  if (prev && (now - prev.rxTimeMs) <= 5000 && prev.acc <= 30 && rawFix.acc <= 30) {
    const dd = PlantMath.distanceMeters(prev.lat, prev.lon, rawFix.lat, rawFix.lon);
    if (dd <= Math.max(18, rawFix.acc * 1.5)) {
      const wNew = 1 / Math.max(4, rawFix.acc * rawFix.acc);
      const wPrev = 1 / Math.max(4, prev.acc * prev.acc);
      const alpha = Math.max(0.35, Math.min(1, wNew / (wNew + wPrev * 0.65)));
      fix = {
        ...rawFix,
        lat: prev.lat + alpha * (rawFix.lat - prev.lat),
        lon: prev.lon + alpha * (rawFix.lon - prev.lon)
      };
    }
  }

  if (appState.transform) {
    const [wx, wy] = PlantMath.toWorld(fix.lat, fix.lon, appState.transform);
    fix.wx = wx; fix.wy = wy;
  }
  appState.gpsFix = fix;
  appState.geoStatusNote = null;
  if (appState.isRecording && fix.acc <= 60) {
    const last = appState.trackPoints[appState.trackPoints.length - 1];
    if (!last || PlantMath.distanceMeters(last.lat, last.lon, fix.lat, fix.lon) >= 4) {
      appState.trackPoints.push({ timeMs: fix.timeMs, lat: fix.lat, lon: fix.lon, accMeters: Math.round(fix.acc) });
      savePersisted();
    }
  }
  if (appState.followUser && fix.wx != null && fix.wy != null && PlantMath.isInsidePlantBounds(fix.wx, fix.wy)) {
    appState.mapView.x = fix.wx;
    appState.mapView.y = fix.wy;
    if (appState.mapView.scale < 0.75) appState.mapView.scale = 0.75;
  }
  checkHazardZone(fix);
  if (appState.section === 'mp') {
    _updateGpsUi();
    if (window._redrawMap2D) window._redrawMap2D();
  }
}

export function checkHazardZone(fix) {
  if (!appState.transform || fix.wx == null || fix.wy == null || !PlantMath.isInsidePlantBounds(fix.wx, fix.wy)) {
    appState.hazardHysteresis = { activeKey: '', pendingKey: '', pendingHits: 0, missCount: 0 };
    appState.hazardAlertText = null;
    return;
  }
  let candidateKey = '';
  let candidateMsg = null;
  for (const [hzIdStr, msg] of Object.entries(appState.dataset.hazards || {})) {
    const zp = appState.dataset.zonePolygons[hzIdStr];
    if (!zp) continue;
    if (PlantMath.pointInPolygon(fix.wx, fix.wy, PlantMath.mapPolygon(zp))) {
      candidateKey = `${hzIdStr}:2`;
      candidateMsg = `تنبيه: ${msg}`;
      break;
    }
  }
  const prevKey = appState.hazardHysteresis?.activeKey || '';
  const next = PlantMath.stepHazardHysteresis(
    appState.hazardHysteresis || { activeKey: '', pendingKey: '', pendingHits: 0, missCount: 0 },
    candidateKey,
    appState.hazardConfirmCount || 2,
    appState.hazardClearCount || 3
  );
  appState.hazardHysteresis = next;
  if (next.activeKey && next.activeKey !== prevKey && candidateMsg) {
    appState.hazardAlertText = candidateMsg;
    diagnostics.warn('Hazard', candidateMsg);
  } else if (!next.activeKey && prevKey) {
    appState.hazardAlertText = null;
  }
}

let _wakeLockSentinel = null;
export async function requestScreenWakeLock() {
  if (typeof navigator === 'undefined' || !('wakeLock' in navigator)) {
    appState.wakeLockActive = false;
    return false;
  }
  try {
    _wakeLockSentinel = await navigator.wakeLock.request('screen');
    appState.wakeLockActive = true;
    _wakeLockSentinel.addEventListener('release', () => {
      appState.wakeLockActive = false;
    });
    diagnostics.info('WakeLock', 'Screen wake lock acquired for track recording');
    return true;
  } catch (err) {
    appState.wakeLockActive = false;
    diagnostics.warn('WakeLock', `Could not acquire wake lock: ${err.message}`);
    return false;
  }
}

export async function releaseScreenWakeLock() {
  if (_wakeLockSentinel) {
    try { await _wakeLockSentinel.release(); } catch (_) {}
    _wakeLockSentinel = null;
  }
  appState.wakeLockActive = false;
}

export function startGeolocationWatch(highAccuracy = true) {
  if (appState.gpsWatchId != null) {
    navigator.geolocation.clearWatch(appState.gpsWatchId);
    appState.gpsWatchId = null;
  }
  appState.gpsWatchId = navigator.geolocation.watchPosition(
    onNewGpsPosition,
    err => {
      if (err.code === 3 && highAccuracy && appState.gpsOn) {
        startGeolocationWatch(false);
        return;
      }
      appState.geoStatusNote = err.code === 1
        ? 'تم رفض إذن الموقع — فعّل إذن الموقع في المتصفح ثم أعد المحاولة'
        : `تعذّر GPS: ${err.message}`;
      diagnostics.warn('GPS', `code=${err.code} highAcc=${highAccuracy} msg=${err.message}`);
      _showToast(appState.geoStatusNote);
      if (appState.section === 'mp') _updateGpsUi();
    },
    {
      enableHighAccuracy: highAccuracy,
      maximumAge: highAccuracy ? 3000 : 8000,
      timeout: highAccuracy ? 15000 : 20000
    }
  );
}

export function toggleGps() {
  if (!navigator.geolocation) {
    _showToast('المتصفح لا يدعم خدمة تحديد الموقع Geolocation');
    return;
  }
  if (appState.gpsOn) {
    navigator.geolocation.clearWatch(appState.gpsWatchId);
    appState.gpsWatchId = null;
    appState.gpsOn = false;
    appState.isRecording = false;
    releaseScreenWakeLock();
    _renderSection();
  } else {
    appState.gpsOn = true;
    startGeolocationWatch(true);
    _renderSection();
  }
}

export function reprojectCurrentFix() {
  if (!appState.gpsFix) return;
  if (appState.transform) {
    const [wx, wy] = PlantMath.toWorld(appState.gpsFix.lat, appState.gpsFix.lon, appState.transform);
    appState.gpsFix.wx = wx;
    appState.gpsFix.wy = wy;
  } else {
    appState.gpsFix.wx = null;
    appState.gpsFix.wy = null;
  }
  checkHazardZone(appState.gpsFix);
}

export function setSingleCalibrationPoint(wx, wy, lat, lon, label = null) {
  appState.calibrationPoints = [{ wx, wy, lat, lon, ...(label ? { label } : {}) }];
  appState.transform = PlantMath.solveCalibration(appState.calibrationPoints);
  appState.geoStatusNote = null;
  reprojectCurrentFix();
  savePersisted();
  _showToast('تمت معايرة الخريطة على موقعك الحالي');
}

export function resetCalibrationToReference() {
  appState.calibrationPoints = [{ ...PlantMath.DEFAULT_REFERENCE_POINT }];
  appState.transform = PlantMath.solveCalibration(appState.calibrationPoints);
  appState.geoStatusNote = null;
  reprojectCurrentFix();
  savePersisted();
  _showToast('تم ضبط المرجع على جملون / بناية الاستراحة');
}

export function addCalibrationPoint(wx, wy, lat, lon) {
  const near = appState.calibrationPoints.some(p => PlantMath.distanceMeters(p.lat, p.lon, lat, lon) < 15);
  appState.calibrationPoints.push({ wx, wy, lat, lon });
  appState.transform = PlantMath.solveCalibration(appState.calibrationPoints);
  appState.geoStatusNote = near && appState.calibrationPoints.length >= 2
    ? '⚠ النقاط متقاربة (<15 م) — تم تطبيق مقياس المخطط. أضف نقطة أبعد (≥50 م) لدقة كاملة.'
    : null;
  reprojectCurrentFix();
  savePersisted();
}

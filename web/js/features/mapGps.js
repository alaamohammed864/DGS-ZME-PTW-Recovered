// 2D Plant Map, GPS telemetry, calibration, and GPX track export feature (Item 9)
import { PlantMath } from '../core/math.js';
import {
  addCalibrationPoint,
  releaseScreenWakeLock,
  reprojectCurrentFix,
  requestScreenWakeLock,
  resetCalibrationToReference,
  toggleGps
} from '../core/gps.js';
import { appState, downloadTextFile, esc, savePersisted, zoneColor } from '../store/state.js';
import { openFormModal, openZoneModal } from '../ui/modals.js';
import { focusMapZone, setResizeObserver, showToast } from '../ui/shell.js';

export function updateGpsUiInPlace() {
  const el = document.getElementById('mp-gps-telemetry');
  if (!el) return;
  const fix = appState.gpsFix;
  const tf = appState.transform;
  const hasFix = !!fix;
  const inBounds = fix && fix.wx != null && fix.wy != null && PlantMath.isInsidePlantBounds(fix.wx, fix.wy);
  let zoneTxt = 'الموقع: الخريطة غير معايرة';
  let zoneCol = 'var(--danger)';
  if (!tf) {
    zoneTxt = 'الموقع: الخريطة غير معايرة';
  } else if (!fix || fix.wx == null || fix.wy == null) {
    zoneTxt = appState.gpsOn ? 'في انتظار إحداثيات GPS...' : 'المعايرة جاهزة (نقطة الاستراحة المرجعية) — شغّل GPS للتتبع المباشر';
    zoneCol = appState.gpsOn ? 'var(--text-muted)' : 'var(--ok)';
  } else if (!inBounds) {
    const distRefM = PlantMath.distanceMeters(
      fix.lat, fix.lon,
      PlantMath.DEFAULT_REFERENCE_POINT.lat,
      PlantMath.DEFAULT_REFERENCE_POINT.lon
    );
    zoneTxt = `الموقع خارج حدود مخطط المحطة (يبعد ${Math.round(distRefM)} م عن الاستراحة)`;
  } else {
    const distRefM = PlantMath.distanceMeters(
      fix.lat, fix.lon,
      PlantMath.DEFAULT_REFERENCE_POINT.lat,
      PlantMath.DEFAULT_REFERENCE_POINT.lon
    );
    if (distRefM <= 35) {
      zoneTxt = `موقعك الحالي: قرب جملون / بناية الاستراحة — المنطقة 1 (${Math.round(distRefM)} م)`;
    } else {
      const z = PlantMath.zoneAt(fix.wx, fix.wy, appState.dataset.zonePolygons);
      const zName = appState.dataset.zones.find(x => x.id === z)?.nameAr || '';
      zoneTxt = z > 0 ? `موقعك الحالي: المنطقة ${z} — ${zName}` : 'داخل نطاق المحطة (خارج حدود المناطق)';
    }
    zoneCol = 'var(--ok)';
  }
  const utmStr = fix ? (() => {
    const u = PlantMath.toUtm(fix.lat, fix.lon);
    return `UTM ${u.zone}N ${Math.round(u.easting)}E ${Math.round(u.northing)}N`;
  })() : '';
  const conf = fix ? PlantMath.gpsConfidence(fix.acc, Math.max(0, Date.now() - (fix.timeMs || Date.now()))) : null;
  const confCol = conf
    ? (conf.level === 'EXCELLENT' ? '#15803D' : conf.level === 'GOOD' ? '#0284C7' : conf.level === 'FAIR' ? '#D97706' : 'var(--danger)')
    : 'var(--text-muted)';
  const muster = (inBounds && fix && fix.wx != null && fix.wy != null)
    ? PlantMath.nearestMusterPoint(fix.wx, fix.wy, tf)
    : null;
  const downwind = (inBounds && fix && appState.windOverlayEnabled && fix.wx != null && fix.wy != null)
    ? PlantMath.isDownwindOfFlare(fix.wx, fix.wy, appState.windFromDeg, tf)
    : false;

  el.innerHTML = `
    <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;flex-wrap:wrap;">
      <div>
        <b style="font-size:13px;">بيانات الموقع المباشر (GPS)</b>
        <span class="card-sub"> · ${appState.gpsOn ? 'يعمل' : 'متوقف'}${fix ? ` (${esc(fix.provider)})` : ''}</span>
      </div>
      ${fix ? `<span class="mono" style="font-size:12px;">${fix.lat.toFixed(7)}, ${fix.lon.toFixed(7)} (±${Math.round(fix.acc)}م)${utmStr ? ` · ${utmStr}` : ''}</span>` : '<span class="card-sub">لا توجد قراءة بعد</span>'}
    </div>
    ${conf ? `
      <div style="display:flex;align-items:center;gap:8px;margin-top:4px;">
        <div style="flex:1;height:6px;background:rgba(148,163,184,0.3);border-radius:4px;overflow:hidden;">
          <div style="width:${conf.scorePercent}%;height:100%;background:${confCol};"></div>
        </div>
        <span style="font-size:11px;font-weight:700;color:${confCol};">ثقة الإشارة: ${esc(conf.labelAr)}</span>
      </div>
      ${conf.isWeakOrStale ? '<div style="font-size:11px;color:var(--danger);font-weight:600;margin-top:2px;">⚠ إشارة GPS ضعيفة أو متوقفة — لا تعتمد حدود المنطقة لإصدار التصاريح.</div>' : ''}
    ` : ''}
    <div style="font-size:12px;font-weight:700;color:${zoneCol};margin-top:4px;">${esc(zoneTxt)}</div>
    ${muster ? `<div style="font-size:11px;font-weight:700;color:#15803D;margin-top:2px;">أقرب نقطة تجمع (${esc(muster.point.id)} - تخطيطي): ${Math.round(muster.distanceMeters)} م · اتجاه ${Math.round(muster.bearingDeg)}° (${esc(muster.cardinalAr)})</div>` : ''}
    ${downwind ? '<div style="font-size:11px;font-weight:700;color:var(--danger);margin-top:2px;">⚠ أنت في اتجاه الريح من المشاعل (Zone 26) — راقب الغاز والإشعاع الحراري!</div>' : ''}
    ${(!tf || (hasFix && !inBounds)) ? `
      <div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:6px;">
        <button id="mp-inline-cal-open" class="btn btn-outline btn-sm" type="button">تحديد نقطتي على الخريطة</button>
        <button id="mp-inline-cal-ref" class="btn btn-sm" type="button">معايرة بمرجع الاستراحة</button>
      </div>
    ` : ''}
  `;
  const b1 = el.querySelector('#mp-inline-cal-open');
  if (b1) b1.onclick = () => { appState.calPanelOpen = true; renderMapSection(document.getElementById('main-content')); };
  const b2 = el.querySelector('#mp-inline-cal-ref');
  if (b2) b2.onclick = () => {
    resetCalibrationToReference();
    appState.mapView.x = PlantMath.DEFAULT_REFERENCE_POINT.wx;
    appState.mapView.y = PlantMath.DEFAULT_REFERENCE_POINT.wy;
    renderMapSection(document.getElementById('main-content'));
  };
}

export function renderMapSection(root) {
  const ds = appState.dataset;
  const selZone = appState.mapSelectedZoneId > 0 ? ds.zones.find(z => z.id === appState.mapSelectedZoneId) : null;
  const selEq = appState.mapSelectedEqIndex >= 0 ? appState.equipmentRows.find(e => e.index === appState.mapSelectedEqIndex) : null;

  root.innerHTML = `
    <div class="viewport-shell">
      <div class="toolbar-bar">
        <div class="search-box">
          <span class="search-icon">🔍</span>
          <input id="mp-search" class="search-input" type="search" placeholder="ابحث عن منطقة، رقم POS أو Tag..." value="${esc(appState.mapSearchQuery)}" />
          <button id="mp-search-clr" class="search-clear ${appState.mapSearchQuery ? '' : 'hidden'}" type="button">✕</button>
        </div>
        <div id="mp-search-results" class="search-dropdown hidden"></div>
        <div class="chip-row">
          <button id="mp-gps-btn" class="chip-btn ${appState.gpsOn ? 'active' : ''}" type="button">${appState.gpsOn ? 'إيقاف GPS' : 'تشغيل GPS'}</button>
          <button id="mp-cal-btn" class="chip-btn ${appState.calPanelOpen ? 'active' : ''}" type="button">معايرة (${appState.calibrationPoints.length})</button>
          <button id="mp-rec-btn" class="chip-btn ${appState.isRecording ? 'active' : ''}" type="button">${appState.isRecording ? 'إيقاف التسجيل' : 'تسجيل مسار'}</button>
          ${appState.trackPoints.length > 1 ? `
            <button id="mp-gpx-btn" class="chip-btn" type="button">تصدير GPX (${appState.trackPoints.length})</button>
            <button id="mp-clr-trk" class="chip-btn" type="button">مسح المسار</button>
          ` : ''}
          <button id="mp-wind-btn" class="chip-btn ${appState.windPanelOpen || appState.windOverlayEnabled ? 'active' : ''}" type="button">${appState.windOverlayEnabled ? `رياح ${Math.round(appState.windFromDeg)}°` : 'الرياح'}</button>
        </div>
      </div>
      ${appState.isRecording ? `<div class="banner-warn" style="background:rgba(2,132,199,0.12);border-color:rgba(2,132,199,0.35);color:#0369A1;">ℹ️ متصفح الويب يوقف GPS عند قفل الشاشة؛ ${appState.wakeLockActive ? 'تم تفعيل منع إطفاء الشاشة (Wake Lock).' : 'أبقِ الشاشة مضاءة أثناء التسجيل (أو استخدم تطبيق أندرويد للتتبع الخلفي).'}</div>` : ''}
      ${appState.hazardAlertText ? `<div class="banner-warn">⚠️ ${esc(appState.hazardAlertText)}</div>` : ''}
      ${appState.windPanelOpen ? `
        <div class="sub-panel">
          <div class="chip-row">
            <button id="mp-wind-toggle" class="chip-btn ${appState.windOverlayEnabled ? 'active' : ''}" type="button">${appState.windOverlayEnabled ? 'مخروط الرياح: مفعّل' : 'مخروط الرياح: مطفأ'}</button>
            ${[['NW 315°', 315], ['N 0°', 0], ['NE 45°', 45], ['E 90°', 90], ['SE 135°', 135], ['S 180°', 180], ['W 270°', 270]].map(([lbl, deg]) =>
              `<button class="chip-btn mp-wind-dir ${Math.abs(appState.windFromDeg - deg) < 1 ? 'active' : ''}" data-deg="${deg}" type="button">${lbl}</button>`
            ).join('')}
          </div>
        </div>
      ` : ''}
      ${appState.calPanelOpen ? (() => {
        const analysis = PlantMath.analyzeCalibration(appState.calibrationPoints);
        const outCount = analysis.outlierIndices.length;
        return `
        <div class="sub-panel">
          <div style="font-weight:700;">
            ${appState.pendingCalWorld
              ? `تم تحديد نقطة على الخريطة (${Math.round(appState.pendingCalWorld[0])}, ${Math.round(appState.pendingCalWorld[1])}). اختر طريقة الإدخال:`
              : 'المس موقعك الفعلي على الخريطة ثم اضغط «استخدام GPS الحالي» أو أدخل Lat/Lon يدوياً (نقطة الاستراحة مفعّلة افتراضياً، ويمكن إضافة نقطة ثانية ≥50 م لزيادة الدقة).'}
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap;">
            ${!appState.pendingCalWorld ? `<button id="mp-ref-cal" class="btn btn-outline btn-sm" type="button">📍 استعادة مرجع الاستراحة (30.41317, 47.60917)</button>` : ''}
            ${appState.pendingCalWorld ? `
              <button id="mp-cal-use-gps" class="btn btn-sm" type="button">استخدام GPS الحالي</button>
              <button id="mp-cal-manual" class="btn btn-outline btn-sm" type="button">إدخال Lat / Lon يدوياً</button>
            ` : ''}
          </div>
          ${appState.transform ? `<div style="color:${outCount > 0 ? 'var(--danger)' : 'var(--ok)'};font-weight:700;font-size:12px;">${
            appState.calibrationPoints.length <= 1
              ? 'حالة المعايرة: نشطة ✓ (مرجع الاستراحة بمقياس المخطط)'
              : outCount > 0
                ? `حالة المعايرة: تحذير (${outCount} نقطة شاذة) · RMS ≈ ${analysis.rmsMeters.toFixed(1)} م (أقصى ${analysis.maxMeters.toFixed(1)} م)`
                : `حالة المعايرة: نشطة ✓ · RMS ≈ ${analysis.rmsMeters.toFixed(1)} م (أقصى ${analysis.maxMeters.toFixed(1)} م)`
          }</div>` : ''}
          ${appState.geoStatusNote ? `<div style="color:var(--danger);font-size:12px;">${esc(appState.geoStatusNote)}</div>` : ''}
          ${appState.calibrationPoints.length ? `
            <div class="chip-row">
              ${appState.calibrationPoints.map((cp, idx) => {
                const isOut = analysis.outlierIndices.includes(idx);
                const rM = analysis.residuals[idx]?.residualMeters;
                return `<button class="chip-btn mp-del-cal" data-idx="${idx}" style="${isOut ? 'border-color:var(--danger);color:var(--danger);' : ''}" type="button">${cp.label ? esc(cp.label) : `نقطة ${idx + 1}`} (${cp.lat.toFixed(5)}, ${cp.lon.toFixed(5)})${appState.calibrationPoints.length >= 2 && rM != null ? ` · ±${rM.toFixed(1)}م` : ''}${isOut ? ' ⚠شاذة' : ''} ✕</button>`;
              }).join('')}
              <button id="mp-cal-clear" class="chip-btn" style="color:var(--danger);" type="button">مسح الكل</button>
            </div>
          ` : ''}
        </div>`;
      })() : ''}
      <div class="canvas-wrap">
        <canvas id="map2d-canvas"></canvas>
        <div class="map-fab-col">
          <button id="mp-zin" class="fab-btn" type="button" title="تكبير">+</button>
          <button id="mp-zout" class="fab-btn" type="button" title="تصغير">−</button>
          <button id="mp-fit" class="fab-btn" type="button" title="احتواء الكل">⤢</button>
          <button id="mp-follow" class="fab-btn ${appState.followUser ? 'active' : ''}" type="button" title="موقعي">◎</button>
        </div>
      </div>
      ${selZone ? `
        <div class="bottom-strip">
          <span class="zone-circle" style="width:32px;height:32px;font-size:13px;background:${zoneColor(selZone.id)};color:${PlantMath.isDarkHex(zoneColor(selZone.id)) ? '#FFF' : '#111'};">${selZone.id}</span>
          <div class="bottom-strip-info">
            <div style="font-weight:800;font-size:13px;">${selEq ? `POS ${esc(selEq.pos)} — ${esc(selEq.tag)}` : `المنطقة ${selZone.id} — ${esc(selZone.nameAr)}`}</div>
            <div class="card-sub">${esc(selEq ? selEq.desc : selZone.summaryAr)}</div>
          </div>
          <button id="mp-det-btn" class="btn btn-sm" type="button">التفاصيل</button>
        </div>
      ` : ''}
      <div id="mp-gps-telemetry" class="gps-telemetry"></div>
    </div>
  `;

  updateGpsUiInPlace();
  const canvas = document.getElementById('map2d-canvas');
  const ctx = canvas.getContext('2d');

  const draw = () => {
    const rect = canvas.getBoundingClientRect();
    const w = Math.max(1, Math.round(rect.width)), h = Math.max(1, Math.round(rect.height));
    if (!appState.mapView.fitted && w > 10 && h > 10) {
      appState.mapView.scale = Math.max(0.05, Math.min(w / 1700, h / 2250));
      appState.mapView.x = 2190; appState.mapView.y = 1240;
      appState.mapView.fitted = true;
    }
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    if (canvas.width !== w * dpr || canvas.height !== h * dpr) {
      canvas.width = w * dpr; canvas.height = h * dpr;
    }
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    Map2DEngine.draw2DMap(ctx, w, h, {
      dataset: appState.dataset,
      mapImage: appState.mapImage,
      viewX: appState.mapView.x,
      viewY: appState.mapView.y,
      viewScale: appState.mapView.scale,
      selectedZoneId: appState.mapSelectedZoneId,
      selectedEqIndex: appState.mapSelectedEqIndex,
      activeModels3d: appState.activeModels3d,
      calibrationPoints: appState.calibrationPoints,
      pendingCalWorld: appState.pendingCalWorld,
      transform: appState.transform,
      trackPoints: appState.trackPoints,
      gpsFix: appState.gpsFix,
      compassHeading: appState.compassHeading,
      windOverlayEnabled: appState.windOverlayEnabled,
      windFromDeg: appState.windFromDeg
    });
  };
  window._redrawMap2D = draw;
  if (!appState.mapImage.complete) appState.mapImage.addEventListener('load', draw, { once: true });
  if (typeof ResizeObserver !== 'undefined') {
    const obs = new ResizeObserver(() => requestAnimationFrame(draw));
    obs.observe(canvas.parentElement);
    setResizeObserver(obs);
  }
  requestAnimationFrame(draw);

  const searchInput = root.querySelector('#mp-search');
  const clrBtn = root.querySelector('#mp-search-clr');
  const dd = root.querySelector('#mp-search-results');
  const updateSearchDropdown = () => {
    const q = appState.mapSearchQuery.trim();
    if (clrBtn) clrBtn.classList.toggle('hidden', !appState.mapSearchQuery);
    if (!q) { dd.classList.add('hidden'); dd.innerHTML = ''; return; }
    const zHits = ds.zones.filter(z => String(z.id) === q || z.nameAr.includes(q) || z.summaryAr.includes(q)).slice(0, 6);
    const eqHits = appState.equipmentRows.filter(e => !e.isDeleted && (e.pos.toLowerCase().includes(q.toLowerCase()) || e.tag.toLowerCase().includes(q.toLowerCase()) || e.desc.toLowerCase().includes(q.toLowerCase()))).slice(0, 12);
    if (!zHits.length && !eqHits.length) { dd.classList.add('hidden'); return; }
    dd.classList.remove('hidden');
    dd.innerHTML = zHits.map(z => `<button class="search-hit mp-hit-z" data-z="${z.id}" type="button"><b style="color:var(--primary);">منطقة ${z.id}</b><span>${esc(z.nameAr)}</span></button>`).join('') +
      eqHits.map(e => `<button class="search-hit mp-hit-eq" data-z="${e.areaId}" data-eq="${e.index}" type="button"><b class="mono" style="color:var(--primary);">${esc(e.pos)}</b><span style="font-size:12px;">${esc(e.tag)} — ${esc(e.desc)}</span></button>`).join('');
    dd.querySelectorAll('.mp-hit-z').forEach(b => b.onclick = () => { appState.mapSearchQuery = ''; focusMapZone(Number(b.dataset.z), -1, false); });
    dd.querySelectorAll('.mp-hit-eq').forEach(b => b.onclick = () => { appState.mapSearchQuery = ''; focusMapZone(Number(b.dataset.z), Number(b.dataset.eq), false); });
  };
  searchInput.addEventListener('input', e => { appState.mapSearchQuery = e.target.value; updateSearchDropdown(); });
  if (clrBtn) clrBtn.onclick = () => { appState.mapSearchQuery = ''; searchInput.value = ''; updateSearchDropdown(); searchInput.focus(); };

  root.querySelector('#mp-gps-btn').onclick = toggleGps;
  root.querySelector('#mp-cal-btn').onclick = () => { appState.calPanelOpen = !appState.calPanelOpen; renderMapSection(root); };
  root.querySelector('#mp-wind-btn')?.addEventListener('click', () => {
    appState.windPanelOpen = !appState.windPanelOpen;
    renderMapSection(root);
  });
  root.querySelector('#mp-wind-toggle')?.addEventListener('click', () => {
    appState.windOverlayEnabled = !appState.windOverlayEnabled;
    renderMapSection(root);
  });
  root.querySelectorAll('.mp-wind-dir').forEach(b => b.addEventListener('click', () => {
    appState.windOverlayEnabled = true;
    appState.windFromDeg = Number(b.dataset.deg);
    renderMapSection(root);
  }));
  root.querySelector('#mp-rec-btn').onclick = async () => {
    appState.isRecording = !appState.isRecording;
    if (appState.isRecording) {
      await requestScreenWakeLock();
      if (!appState.gpsOn) toggleGps();
      else renderMapSection(root);
    } else {
      await releaseScreenWakeLock();
      renderMapSection(root);
    }
  };
  const gpxBtn = root.querySelector('#mp-gpx-btn');
  if (gpxBtn) gpxBtn.onclick = () => {
    const xml = PlantMath.buildGpxXml(appState.trackPoints);
    downloadTextFile('PTW_Track.gpx', xml, 'application/gpx+xml');
    showToast('تم تنزيل ملف GPX');
  };
  const clrTrk = root.querySelector('#mp-clr-trk');
  if (clrTrk) clrTrk.onclick = () => { appState.trackPoints = []; savePersisted(); renderMapSection(root); };
  if (selZone) root.querySelector('#mp-det-btn').onclick = () => openZoneModal(selZone.id, selEq ? selEq.index : null);

  root.querySelector('#mp-zin').onclick = () => { appState.mapView.scale = Math.min(4, appState.mapView.scale * 1.35); draw(); };
  root.querySelector('#mp-zout').onclick = () => { appState.mapView.scale = Math.max(0.05, appState.mapView.scale / 1.35); draw(); };
  root.querySelector('#mp-fit').onclick = () => { appState.mapView.fitted = false; draw(); };
  root.querySelector('#mp-follow').onclick = () => {
    if (!appState.transform) resetCalibrationToReference();
    if (!appState.gpsOn) {
      appState.followUser = true;
      toggleGps();
      showToast('تم تفعيل تتبع موقعك — في انتظار قراءة GPS');
      return;
    }
    if (!appState.gpsFix) {
      appState.followUser = true;
      showToast('تم تفعيل تتبع موقعك — في انتظار قراءة GPS');
      renderMapSection(root);
    } else if (appState.gpsFix.wx != null && PlantMath.isInsidePlantBounds(appState.gpsFix.wx, appState.gpsFix.wy)) {
      appState.followUser = !appState.followUser;
      if (appState.followUser) {
        appState.mapView.x = appState.gpsFix.wx;
        appState.mapView.y = appState.gpsFix.wy;
        appState.mapView.scale = Math.max(appState.mapView.scale, 0.75);
      }
      renderMapSection(root);
    } else {
      appState.calPanelOpen = true;
      showToast('إحداثيات GPS الحالية خارج حدود المخطط — أعد معايرة الخريطة');
      renderMapSection(root);
    }
  };

  const refCal = root.querySelector('#mp-ref-cal');
  if (refCal) refCal.onclick = () => {
    resetCalibrationToReference();
    appState.mapView.x = PlantMath.DEFAULT_REFERENCE_POINT.wx;
    appState.mapView.y = PlantMath.DEFAULT_REFERENCE_POINT.wy;
    appState.mapView.scale = Math.max(appState.mapView.scale, 0.75);
    appState.calPanelOpen = false;
    renderMapSection(root);
  };
  const uGps = root.querySelector('#mp-cal-use-gps');
  if (uGps) uGps.onclick = () => {
    if (!appState.gpsFix) { showToast('شغّل GPS وانتظر قراءة صالحة أو استخدم الإدخال اليدوي'); return; }
    const [wx, wy] = appState.pendingCalWorld;
    addCalibrationPoint(wx, wy, appState.gpsFix.lat, appState.gpsFix.lon);
    appState.pendingCalWorld = null;
    renderMapSection(root);
  };
  const manCal = root.querySelector('#mp-cal-manual');
  if (manCal) manCal.onclick = () => {
    openFormModal(`
      <h3>إدخال إحداثيات المعايرة</h3>
      <p class="card-sub">أدخل خط العرض وخط الطول مفصولين بفاصلة أو مسافة (مثال: 30.381234, 47.601234)</p>
      <div class="field-group"><label>Lat, Lon</label><input id="cal-latlon" class="field-input mono" placeholder="Lat, Lon" /></div>
      <div id="cal-err" style="color:var(--danger);font-size:12px;"></div>
      <div style="display:flex;gap:8px;justify-content:flex-end;">
        <button id="cal-cancel" class="btn btn-outline btn-sm" type="button">إلغاء</button>
        <button id="cal-add" class="btn btn-sm" type="button">إضافة</button>
      </div>
    `, (card, close) => {
      card.querySelector('#cal-cancel').onclick = close;
      card.querySelector('#cal-add').onclick = () => {
        const raw = card.querySelector('#cal-latlon').value.replace(/[٠-٩]/g, d => '٠١٢٣٤٥٦٧٨٩'.indexOf(d)).replace(/[،؛]/g, ',').trim();
        const parts = raw.split(/[,\s]+/).filter(Boolean);
        const lat = parseFloat(parts[0]), lon = parseFloat(parts[1]);
        if (isNaN(lat) || isNaN(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
          card.querySelector('#cal-err').textContent = 'صيغة غير صحيحة — أدخل رقمين: خط العرض ثم خط الطول';
          return;
        }
        const [wx, wy] = appState.pendingCalWorld;
        addCalibrationPoint(wx, wy, lat, lon);
        appState.pendingCalWorld = null;
        close();
        renderMapSection(root);
      };
    });
  };
  root.querySelectorAll('.mp-del-cal').forEach(b => b.onclick = () => {
    appState.calibrationPoints.splice(Number(b.dataset.idx), 1);
    appState.transform = PlantMath.solveCalibration(appState.calibrationPoints);
    reprojectCurrentFix();
    savePersisted();
    renderMapSection(root);
  });
  const calClr = root.querySelector('#mp-cal-clear');
  if (calClr) calClr.onclick = () => {
    appState.calibrationPoints = [];
    appState.transform = null;
    appState.geoStatusNote = null;
    reprojectCurrentFix();
    savePersisted();
    renderMapSection(root);
  };

  const pointers = new Map();
  let moved = false, downPt = null, prevPinch = null;
  canvas.addEventListener('pointerdown', e => {
    canvas.setPointerCapture(e.pointerId);
    pointers.set(e.pointerId, { x: e.clientX, y: e.clientY });
    if (pointers.size === 1) { moved = false; downPt = { x: e.clientX, y: e.clientY }; }
    prevPinch = null;
  });
  canvas.addEventListener('pointermove', e => {
    if (!pointers.has(e.pointerId)) return;
    const prev = pointers.get(e.pointerId);
    pointers.set(e.pointerId, { x: e.clientX, y: e.clientY });
    if (pointers.size === 2) {
      const pts = Array.from(pointers.values());
      const d = Math.hypot(pts[0].x - pts[1].x, pts[0].y - pts[1].y);
      if (prevPinch != null && prevPinch > 5) {
        appState.mapView.scale = Math.max(0.05, Math.min(4, appState.mapView.scale * (d / prevPinch)));
        draw();
      }
      prevPinch = d; moved = true;
    } else if (pointers.size === 1) {
      if (downPt && Math.hypot(e.clientX - downPt.x, e.clientY - downPt.y) > 6) moved = true;
      appState.mapView.x -= (e.clientX - prev.x) / appState.mapView.scale;
      appState.mapView.y -= (e.clientY - prev.y) / appState.mapView.scale;
      draw();
    }
  });
  canvas.addEventListener('wheel', e => {
    e.preventDefault();
    appState.mapView.scale = Math.max(0.05, Math.min(4, appState.mapView.scale * (e.deltaY < 0 ? 1.15 : 0.87)));
    draw();
  }, { passive: false });
  canvas.addEventListener('pointerup', e => {
    pointers.delete(e.pointerId);
    if (pointers.size === 0 && !moved) {
      const rect = canvas.getBoundingClientRect();
      const wx = appState.mapView.x + ((e.clientX - rect.left) - rect.width / 2) / appState.mapView.scale;
      const wy = appState.mapView.y + ((e.clientY - rect.top) - rect.height / 2) / appState.mapView.scale;
      if (appState.calPanelOpen) {
        appState.pendingCalWorld = [wx, wy];
        renderMapSection(root);
        return;
      }
      let bestEq = -1, bestD = 26 / appState.mapView.scale;
      for (const m of appState.activeModels3d) {
        if (m.eqIndex < 0) continue;
        const d = Math.hypot(wx - (2190 + 10 * m.x), wy - (1240 + 10 * m.z));
        if (d < bestD) { bestD = d; bestEq = m.eqIndex; }
      }
      if (bestEq >= 0) {
        const rec = appState.equipmentRows.find(r => r.index === bestEq);
        if (rec) {
          appState.mapSelectedZoneId = rec.areaId;
          appState.mapSelectedEqIndex = bestEq;
          renderMapSection(root);
          return;
        }
      }
      const z = PlantMath.zoneAt(wx, wy, ds.zonePolygons);
      if (z > 0) {
        appState.mapSelectedZoneId = z;
        appState.mapSelectedEqIndex = -1;
        renderMapSection(root);
      }
    }
  });
}

// Main Web Application Controller for DGS ZME PTW
(function () {
  const STORAGE_KEY = 'dgs_zme_ptw_web_v1';

  const SECTIONS = [
    { id: 'm3', icon: '🧊', titleAr: 'المجسم ثلاثي الأبعاد', titleEn: '3D Plant Model' },
    { id: 'mp', icon: '🗺️', titleAr: 'الخريطة والموقع وGPS', titleEn: 'Map, Location & GPS' },
    { id: 'gd', icon: '📖', titleAr: 'دليل المناطق', titleEn: 'Area Guide' },
    { id: 'eq', icon: '⚙️', titleAr: 'المعدات والبحث', titleEn: 'Equipment & Search' },
    { id: 'rg', icon: '📋', titleAr: 'سجل المعدات (تعديل وتصدير)', titleEn: 'Equipment Register' },
    { id: 'audit', icon: '📊', titleAr: 'تدقيق النموذج الهندسي', titleEn: 'Engineering Model Audit' },
    { id: 'ck', icon: '☑️', titleAr: 'قوائم التحقق', titleEn: 'Checklists' },
    { id: 'sf', icon: '🦺', titleAr: 'السلامة والطوارئ', titleEn: 'Safety & Emergency' },
    { id: 'pg', icon: '📢', titleAr: 'وسوم PA/GA', titleEn: 'PA/GA Tags' },
    { id: 'qz', icon: '❓', titleAr: 'اختبار تدريبي', titleEn: 'Training Quiz' }
  ];

  const appState = {
    dataset: null,
    photos: null,
    mapImage: new Image(),
    section: 'm3',
    // Selection
    selectedZoneId: null,
    selectedEqIndex: null,
    // 3D state
    cam: { th: 0.6, ph: 0.95, ds: 260, tx: 0, tz: 0 },
    vis: {
      zones: true, equipment: true, labels: true, posTags: false, interArea: true,
      photoStructs: false, baseMap: true, grid: false, pipes: false, proposed: false,
      isolate: false, explode: false, measureMode: false
    },
    toolsExpanded: false,
    measurePoints: [],
    hitTargets3D: [],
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
    geoStatusNote: null,
    gpsExpanded: false,
    // Persisted register & checklists
    overlay: { edited: {}, deleted: [], added: [], modelOverrides: {}, logs: [] },
    equipmentRows: [],
    activeModels3d: [],
    auditSummary: null,
    checkedItems: new Set(),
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

  function loadPersisted() {
    let parsed = {};
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (raw) parsed = JSON.parse(raw) || {};
    } catch (_) {}
    if (parsed.overlay) appState.overlay = { edited: {}, deleted: [], added: [], modelOverrides: {}, logs: [], ...parsed.overlay };
    if (Array.isArray(parsed.trackPoints)) appState.trackPoints = parsed.trackPoints;
    if (Array.isArray(parsed.checkedItems)) appState.checkedItems = new Set(parsed.checkedItems);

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
      savePersisted();
    } else {
      appState.calibrationPoints = cal;
      appState.transform = PlantMath.solveCalibration(cal);
      if (!seeded) savePersisted();
    }
  }

  function savePersisted() {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify({
        refVersion: 1,
        overlay: appState.overlay,
        calibrationPoints: appState.calibrationPoints,
        trackPoints: appState.trackPoints,
        checkedItems: Array.from(appState.checkedItems)
      }));
    } catch (_) {}
  }

  function esc(str) {
    return String(str ?? '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function englishOf(arText) {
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

  function zoneColor(zoneId) {
    const zp = appState.dataset.zonePolygons[String(zoneId)];
    if (zp) return zp.c;
    const z = appState.dataset.zones.find(x => x.id === zoneId);
    return z && appState.dataset.types[z.type] ? appState.dataset.types[z.type][0] : '#607D8B';
  }

  function relatedInterGalleries(zoneId) {
    const out = [];
    for (const [key, gal] of Object.entries(appState.photos.interZoneGalleries || {})) {
      const nums = (gal.relation || '').match(/\d+/g) || [];
      if (nums.some(n => Number(n) === zoneId)) out.push({ key, ...gal });
    }
    return out;
  }

  function rebuildRegisterAndAudit() {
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

  function buildNewQuiz() {
    const pool = appState.dataset.zones.slice().sort(() => Math.random() - 0.5).slice(0, 10);
    const options = pool.map(q => {
      const others = appState.dataset.zones.filter(z => z.id !== q.id).sort(() => Math.random() - 0.5).slice(0, 3);
      return [q, ...others].sort(() => Math.random() - 0.5);
    });
    appState.quiz = { questions: pool, options, idx: 0, score: 0, chosen: null, finished: false };
  }

  let toastTimer = null;
  function showToast(msg) {
    const box = document.getElementById('toast-box');
    box.textContent = msg;
    box.classList.remove('hidden');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => box.classList.add('hidden'), 2800);
  }

  function renderDrawer() {
    const nav = document.getElementById('drawer-nav');
    nav.innerHTML = SECTIONS.map(s => `
      <button class="nav-item ${appState.section === s.id ? 'active' : ''}" data-sec="${s.id}" type="button">
        <span class="nav-icon">${s.icon}</span>
        <div class="nav-labels">
          <div class="ar">${esc(s.titleAr)}</div>
          <div class="en">${esc(s.titleEn)}</div>
        </div>
      </button>
    `).join('');
    nav.querySelectorAll('.nav-item').forEach(btn => {
      btn.addEventListener('click', () => {
        navigateTo(btn.dataset.sec);
        closeDrawer();
      });
    });

    const cur = SECTIONS.find(s => s.id === appState.section) || SECTIONS[0];
    document.getElementById('topbar-title-ar').textContent = cur.titleAr;
    document.getElementById('topbar-title-en').textContent = `DGS ZME PTW · ${cur.titleEn}`;
    document.getElementById('quick-3d-btn').classList.toggle('active', appState.section === 'm3');
    document.getElementById('quick-map-btn').classList.toggle('active', appState.section === 'mp');
  }

  function openDrawer() {
    document.getElementById('nav-drawer').classList.add('open');
    document.getElementById('drawer-backdrop').classList.remove('hidden');
  }

  function closeDrawer() {
    document.getElementById('nav-drawer').classList.remove('open');
    document.getElementById('drawer-backdrop').classList.add('hidden');
  }

  function navigateTo(secId) {
    appState.section = secId;
    renderDrawer();
    renderSection();
    if (secId === 'mp' && !appState.gpsOn && navigator.geolocation && navigator.permissions?.query) {
      navigator.permissions.query({ name: 'geolocation' }).then(st => {
        if (st.state === 'granted' && !appState.gpsOn) toggleGps();
      }).catch(() => {});
    }
  }

  function focusMapZone(zoneId, eqIndex = -1, openModal = false) {
    appState.mapSelectedZoneId = zoneId;
    appState.mapSelectedEqIndex = eqIndex;
    if (zoneId > 0) {
      const zp = appState.dataset.zonePolygons[String(zoneId)];
      if (eqIndex >= 0) {
        const m = appState.activeModels3d.find(x => x.eqIndex === eqIndex);
        if (m) {
          appState.mapView.x = 2190 + 10 * m.x;
          appState.mapView.y = 1240 + 10 * m.z;
          appState.mapView.scale = Math.max(appState.mapView.scale, 0.85);
          appState.mapView.fitted = true;
        }
      } else if (zp) {
        appState.mapView.x = 2190 + 10 * zp.l[0];
        appState.mapView.y = 1240 + 10 * zp.l[1];
        appState.mapView.fitted = true;
      }
    }
    navigateTo('mp');
    if (openModal && zoneId > 0) openZoneModal(zoneId, eqIndex >= 0 ? eqIndex : null);
  }

  // --- Photo Lightbox ---
  let lbScale = 1, lbX = 0, lbY = 0;
  function openLightbox(albumId, idx = 0) {
    const zp = appState.photos.zonePhotos[String(albumId)];
    const ig = appState.photos.interZoneGalleries[albumId];
    const photos = zp || (ig ? ig.photos : null);
    if (!photos || photos.length === 0) return;
    const z = appState.dataset.zones.find(x => x.id === Number(albumId));
    const title = z ? `المنطقة ${z.id} — ${z.nameAr}` : (ig ? ig.title : '');
    appState.lightbox = { albumId, title, photos, index: Math.max(0, Math.min(photos.length - 1, idx)) };
    updateLightbox();
    document.getElementById('lightbox-overlay').classList.remove('hidden');
  }

  function closeLightbox() {
    appState.lightbox = null;
    document.getElementById('lightbox-overlay').classList.add('hidden');
  }

  function updateLightbox() {
    const lb = appState.lightbox;
    if (!lb) return;
    lbScale = 1; lbX = 0; lbY = 0;
    const cur = lb.photos[lb.index];
    document.getElementById('lb-title').textContent = lb.title;
    document.getElementById('lb-sub').textContent = `${lb.index + 1} / ${lb.photos.length} • ${cur.f}`;
    const img = document.getElementById('lb-img');
    img.src = `assets/photos/full/${cur.f}.webp`;
    img.style.transform = 'translate(0px, 0px) scale(1)';
    document.getElementById('lb-zoom-reset').classList.add('hidden');
    document.getElementById('lb-caption').innerHTML = `
      <div>${esc(cur.c || 'بدون تعليق عربي')}</div>
      ${cur.en ? `<div style="opacity:.78;font-size:12px;margin-top:2px;">${esc(cur.en)}</div>` : ''}
    `;
  }

  function bindLightboxEvents() {
    const img = document.getElementById('lb-img');
    const stage = document.getElementById('lb-stage');
    const resetBtn = document.getElementById('lb-zoom-reset');
    const apply = () => {
      img.style.transform = `translate(${lbX}px, ${lbY}px) scale(${lbScale})`;
      resetBtn.classList.toggle('hidden', lbScale <= 1.05);
    };
    document.getElementById('lb-close').onclick = closeLightbox;
    document.getElementById('lb-prev').onclick = () => {
      if (!appState.lightbox) return;
      const n = appState.lightbox.photos.length;
      appState.lightbox.index = (appState.lightbox.index - 1 + n) % n;
      updateLightbox();
    };
    document.getElementById('lb-next').onclick = () => {
      if (!appState.lightbox) return;
      const n = appState.lightbox.photos.length;
      appState.lightbox.index = (appState.lightbox.index + 1) % n;
      updateLightbox();
    };
    resetBtn.onclick = () => { lbScale = 1; lbX = 0; lbY = 0; apply(); };
    stage.ondblclick = () => {
      if (lbScale > 1.1) { lbScale = 1; lbX = 0; lbY = 0; } else { lbScale = 2.4; }
      apply();
    };
    stage.addEventListener('wheel', e => {
      e.preventDefault();
      lbScale = Math.max(1, Math.min(5, lbScale * (e.deltaY < 0 ? 1.15 : 0.87)));
      if (lbScale <= 1.02) { lbScale = 1; lbX = 0; lbY = 0; }
      apply();
    }, { passive: false });

    let drag = null;
    stage.addEventListener('pointerdown', e => {
      if (e.target.closest('button')) return;
      drag = { x: e.clientX, y: e.clientY, startX: lbX, startY: lbY };
    });
    stage.addEventListener('pointermove', e => {
      if (!drag || lbScale <= 1.05) return;
      lbX = drag.startX + (e.clientX - drag.x);
      lbY = drag.startY + (e.clientY - drag.y);
      apply();
    });
    stage.addEventListener('pointerup', e => {
      if (drag && lbScale <= 1.05 && appState.lightbox && appState.lightbox.photos.length > 1) {
        const dx = e.clientX - drag.x;
        if (dx > 80) document.getElementById('lb-prev').click();
        else if (dx < -80) document.getElementById('lb-next').click();
      }
      drag = null;
    });
  }

  // --- Zone & Inter-Zone Modals ---
  function openZoneModal(zoneId, selectedEqIndex = null) {
    const ds = appState.dataset;
    const z = ds.zones.find(x => x.id === zoneId);
    if (!z) return;
    const typeInfo = ds.types[z.type];
    const zCol = zoneColor(zoneId);
    const txtCol = PlantMath.isDarkHex(zCol) ? '#FFFFFF' : '#111111';
    const photos = appState.photos.zonePhotos[String(zoneId)] || [];
    const relGals = relatedInterGalleries(zoneId);
    const survey = ds.zoneSurvey[String(zoneId)] || [];
    const desc = ds.zoneDesc[String(zoneId)];
    const eqs = appState.equipmentRows.filter(r => !r.isDeleted && r.areaId === zoneId);
    const precautions = ds.checklists[z.type] || [];
    const areaRefs = ds.areaRef[String(zoneId)] || [];
    const hazard = ds.hazards[String(zoneId)];

    const modal = document.getElementById('detail-modal');
    const card = document.getElementById('detail-modal-card');
    card.innerHTML = `
      <div class="modal-header">
        <span class="zone-circle" style="background:${zCol};color:${txtCol};">${z.id}</span>
        <div style="flex:1;min-width:0;">
          <div style="font-weight:800;font-size:15px;">المنطقة ${z.id} — ${esc(z.nameAr)}</div>
          <div class="card-sub">${esc(englishOf(`المنطقة ${z.id} — ${z.nameAr}`) || '')}</div>
        </div>
        <button id="dm-close" class="icon-btn" type="button">✕</button>
      </div>
      <div class="modal-body">
        <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
          ${typeInfo ? `<span class="badge" style="border:1px solid ${typeInfo[0]};background:${typeInfo[0]}22;">${esc(typeInfo[1])}</span>` : ''}
          <span style="flex:1;"></span>
          <button id="dm-3d" class="btn btn-outline btn-sm" type="button">🧊 عرض 3D</button>
          <button id="dm-map" class="btn btn-sm" type="button">🗺️ الخريطة</button>
        </div>
        ${hazard ? `<div class="card" style="background:var(--danger-soft);border-color:var(--danger);color:#7F1D1D;font-weight:700;">⚠️ ${esc(hazard)}</div>` : ''}
        <div class="card">
          <div>${esc(z.summaryAr)}</div>
          ${englishOf(z.summaryAr) ? `<div class="card-sub" style="margin-top:4px;">${esc(englishOf(z.summaryAr))}</div>` : ''}
        </div>
        <div class="card">
          <div class="card-header" style="margin-bottom:8px;">
            <span class="card-title">📸 صور المنطقة الميدانية (${photos.length})</span>
            ${photos.length ? `<button id="dm-all-photos" class="btn btn-outline btn-sm" type="button">عرض الكل</button>` : ''}
          </div>
          ${photos.length === 0 ? `<div class="card-sub">لا توجد صور ميدانية مخصصة لهذه المنطقة (المناطق غير المصورة: 2، 15، 25، 28، 29).</div>` : `
            <div class="photo-grid-3">
              ${photos.map((p, idx) => `
                <button class="photo-thumb-btn dm-photo" data-album="${zoneId}" data-idx="${idx}" type="button">
                  <img src="assets/photos/thumb/${esc(p.f)}.webp" loading="lazy" alt="${esc(p.c || '')}" />
                  <span class="photo-idx-tag">${idx + 1}</span>
                </button>
              `).join('')}
            </div>
          `}
        </div>
        ${relGals.map(g => `
          <div class="card" style="border-color:rgba(217,119,6,0.45);">
            <div class="card-header" style="margin-bottom:8px;">
              <div>
                <div class="card-title">صور الترابط: ${esc(g.title)}</div>
                <div class="card-sub">${esc(g.relation)} (${g.photos.length} صور)</div>
              </div>
              <button class="btn btn-outline btn-sm dm-photo" data-album="${esc(g.key)}" data-idx="0" type="button">فتح</button>
            </div>
            <div class="photo-grid-3">
              ${g.photos.slice(0, 3).map((p, idx) => `
                <button class="photo-thumb-btn dm-photo" data-album="${esc(g.key)}" data-idx="${idx}" type="button">
                  <img src="assets/photos/thumb/${esc(p.f)}.webp" loading="lazy" alt="" />
                </button>
              `).join('')}
            </div>
          </div>
        `).join('')}
        ${survey.length ? `
          <details class="card" open>
            <summary>ترتيب المباني والمنشآت (${survey.length}) <span>▾</span></summary>
            ${survey.map((s, i) => `<div style="padding:3px 0;"><b class="mono" style="color:var(--primary);">${i + 1}.</b> ${esc(s)}</div>`).join('')}
          </details>
        ` : ''}
        ${desc ? `
          <details class="card" open>
            <summary>الوصف الميداني التفصيلي <span>▾</span></summary>
            <div>${esc(desc)}</div>
          </details>
        ` : ''}
        <details class="card" open>
          <summary>المعدات المسجلة (${eqs.length}) <span>▾</span></summary>
          ${eqs.length === 0 ? '<div class="card-sub">لا توجد معدات مرقمة في سجل المنطقة.</div>' : eqs.map(eq => `
            <div class="list-row" style="${selectedEqIndex === eq.index ? 'background:var(--primary-soft);padding:8px;border-radius:8px;' : ''}">
              <span class="badge badge-primary mono">${esc(eq.pos)}</span>
              <div style="flex:1;min-width:0;">
                <div class="mono" style="font-weight:700;font-size:13px;">${esc(eq.tag)}</div>
                <div class="card-sub">${esc(eq.desc)}</div>
              </div>
              <button class="btn btn-outline btn-sm dm-eq-map" data-eq="${eq.index}" type="button">📍</button>
            </div>
          `).join('')}
        </details>
        ${precautions.length ? `
          <details class="card">
            <summary>اشتراطات تصريح العمل (${precautions.length}) <span>▾</span></summary>
            ${precautions.map(p => `<div style="padding:3px 0;">• ${esc(p)}</div>`).join('')}
          </details>
        ` : ''}
        <details class="card">
          <summary>تقييم المخاطر والضوابط (OSHA / NEBOSH) <span>▾</span></summary>
          ${areaRefs.length ? `<div style="margin-bottom:8px;"><b>ملاحظات هندسية:</b>${areaRefs.map(n => `<div>• ${esc(n)}</div>`).join('')}</div>` : ''}
          ${ds.riskSteps.map(st => `<div style="margin-bottom:6px;"><b>${esc(st.title)}</b><div class="card-sub">${esc(st.text)}</div></div>`).join('')}
        </details>
      </div>
    `;
    modal.classList.remove('hidden');
    card.querySelector('#dm-close').onclick = () => modal.classList.add('hidden');
    card.querySelector('#dm-3d').onclick = () => {
      modal.classList.add('hidden');
      appState.selectedZoneId = zoneId;
      appState.selectedEqIndex = selectedEqIndex;
      navigateTo('m3');
    };
    card.querySelector('#dm-map').onclick = () => {
      modal.classList.add('hidden');
      focusMapZone(zoneId, selectedEqIndex ?? -1, false);
    };
    const allBtn = card.querySelector('#dm-all-photos');
    if (allBtn) allBtn.onclick = () => openLightbox(String(zoneId), 0);
    card.querySelectorAll('.dm-photo').forEach(b => {
      b.onclick = () => openLightbox(b.dataset.album, Number(b.dataset.idx));
    });
    card.querySelectorAll('.dm-eq-map').forEach(b => {
      b.onclick = () => {
        modal.classList.add('hidden');
        focusMapZone(zoneId, Number(b.dataset.eq), false);
      };
    });
  }

  function openInterZoneModal(key) {
    const gal = appState.photos.interZoneGalleries[key];
    if (!gal) return;
    const modal = document.getElementById('detail-modal');
    const card = document.getElementById('detail-modal-card');
    card.innerHTML = `
      <div class="modal-header">
        <div style="flex:1;">
          <div style="font-weight:800;">${esc(gal.title)}</div>
          <div class="card-sub">${esc(gal.relation)}</div>
        </div>
        <button id="dm-close" class="icon-btn" type="button">✕</button>
      </div>
      <div class="modal-body">
        <div class="photo-grid-3">
          ${gal.photos.map((p, idx) => `
            <button class="photo-thumb-btn dm-photo" data-idx="${idx}" type="button">
              <img src="assets/photos/thumb/${esc(p.f)}.webp" loading="lazy" alt="${esc(p.c || '')}" />
              <span class="photo-idx-tag">${idx + 1}</span>
            </button>
          `).join('')}
        </div>
      </div>
    `;
    modal.classList.remove('hidden');
    card.querySelector('#dm-close').onclick = () => modal.classList.add('hidden');
    card.querySelectorAll('.dm-photo').forEach(b => {
      b.onclick = () => openLightbox(key, Number(b.dataset.idx));
    });
  }

  function openFormModal(html, onBind) {
    const modal = document.getElementById('form-modal');
    const card = document.getElementById('form-modal-card');
    card.innerHTML = html;
    modal.classList.remove('hidden');
    onBind(card, () => modal.classList.add('hidden'));
  }

  // --- GPS & Calibration Helpers ---
  function onNewGpsPosition(pos) {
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
    // Ignore degraded coarse spikes when a recent accurate fix is available
    if (prev && (now - prev.rxTimeMs) < 12000 && prev.acc <= 25 && rawFix.acc > Math.max(45, prev.acc * 2.5)) {
      return;
    }

    // Reject impossible velocity jumps unless upgrading from an imprecise initial fix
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

    // Smooth minor stationary jitter without lagging real motion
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
      updateGpsUiInPlace();
      if (window._redrawMap2D) window._redrawMap2D();
    }
  }

  function checkHazardZone(fix) {
    if (!appState.transform || fix.wx == null || fix.wy == null || !PlantMath.isInsidePlantBounds(fix.wx, fix.wy)) {
      appState.hazardAlertText = null;
      return;
    }
    let alert = null;
    for (const [hzIdStr, msg] of Object.entries(appState.dataset.hazards || {})) {
      const zp = appState.dataset.zonePolygons[hzIdStr];
      if (!zp) continue;
      if (PlantMath.pointInPolygon(fix.wx, fix.wy, PlantMath.mapPolygon(zp))) {
        alert = `تنبيه: ${msg}`;
        break;
      }
    }
    appState.hazardAlertText = alert;
  }

  function startGeolocationWatch(highAccuracy = true) {
    if (appState.gpsWatchId != null) {
      navigator.geolocation.clearWatch(appState.gpsWatchId);
      appState.gpsWatchId = null;
    }
    appState.gpsWatchId = navigator.geolocation.watchPosition(
      onNewGpsPosition,
      err => {
        // Inside metal buildings/hangars high-accuracy satellite lock may time out; fallback cleanly
        if (err.code === 3 && highAccuracy && appState.gpsOn) {
          startGeolocationWatch(false);
          return;
        }
        appState.geoStatusNote = err.code === 1
          ? 'تم رفض إذن الموقع — فعّل إذن الموقع في المتصفح ثم أعد المحاولة'
          : `تعذّر GPS: ${err.message}`;
        showToast(appState.geoStatusNote);
        if (appState.section === 'mp') updateGpsUiInPlace();
      },
      {
        enableHighAccuracy: highAccuracy,
        maximumAge: highAccuracy ? 3000 : 8000,
        timeout: highAccuracy ? 15000 : 20000
      }
    );
  }

  function toggleGps() {
    if (!navigator.geolocation) {
      showToast('المتصفح لا يدعم خدمة تحديد الموقع Geolocation');
      return;
    }
    if (appState.gpsOn) {
      navigator.geolocation.clearWatch(appState.gpsWatchId);
      appState.gpsWatchId = null;
      appState.gpsOn = false;
      appState.isRecording = false;
      renderSection();
    } else {
      appState.gpsOn = true;
      startGeolocationWatch(true);
      renderSection();
    }
  }

  function reprojectCurrentFix() {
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

  function setSingleCalibrationPoint(wx, wy, lat, lon, label = null) {
    appState.calibrationPoints = [{ wx, wy, lat, lon, ...(label ? { label } : {}) }];
    appState.transform = PlantMath.solveCalibration(appState.calibrationPoints);
    appState.geoStatusNote = null;
    reprojectCurrentFix();
    savePersisted();
    showToast('تمت معايرة الخريطة على موقعك الحالي');
  }

  function resetCalibrationToReference() {
    appState.calibrationPoints = [{ ...PlantMath.DEFAULT_REFERENCE_POINT }];
    appState.transform = PlantMath.solveCalibration(appState.calibrationPoints);
    appState.geoStatusNote = null;
    reprojectCurrentFix();
    savePersisted();
    showToast('تم ضبط المرجع على جملون / بناية الاستراحة');
  }

  function addCalibrationPoint(wx, wy, lat, lon) {
    const near = appState.calibrationPoints.some(p => PlantMath.distanceMeters(p.lat, p.lon, lat, lon) < 15);
    appState.calibrationPoints.push({ wx, wy, lat, lon });
    appState.transform = PlantMath.solveCalibration(appState.calibrationPoints);
    appState.geoStatusNote = near && appState.calibrationPoints.length >= 2
      ? '⚠ النقاط متقاربة (<15 م) — تم تطبيق مقياس المخطط. أضف نقطة أبعد (≥50 م) لدقة كاملة.'
      : null;
    reprojectCurrentFix();
    savePersisted();
  }

  let activeResizeObserver = null;

  // --- Section Renderers ---
  function renderSection() {
    const root = document.getElementById('main-content');
    if (activeResizeObserver) {
      activeResizeObserver.disconnect();
      activeResizeObserver = null;
    }
    window._redrawMap2D = null;
    if (appState.section === 'm3') render3DSection(root);
    else if (appState.section === 'mp') renderMapSection(root);
    else if (appState.section === 'gd') renderGuideSection(root);
    else if (appState.section === 'eq') renderEquipmentSection(root);
    else if (appState.section === 'rg') renderRegisterSection(root);
    else if (appState.section === 'audit') renderAuditSection(root);
    else if (appState.section === 'ck') renderChecklistsSection(root);
    else if (appState.section === 'sf') renderSafetySection(root);
    else if (appState.section === 'pg') renderPaGaSection(root);
    else if (appState.section === 'qz') renderQuizSection(root);
  }

  // 1. 3D Model Section
  function render3DSection(root) {
    const cam = appState.cam, vis = appState.vis;
    const selZone = appState.selectedZoneId != null ? appState.dataset.zones.find(z => z.id === appState.selectedZoneId) : null;
    const selEq = appState.selectedEqIndex != null ? appState.equipmentRows.find(e => e.index === appState.selectedEqIndex) : null;

    root.innerHTML = `
      <div class="viewport-shell">
        <div class="toolbar-bar">
          <div class="chip-row">
            <button id="m3-zin" class="chip-btn" type="button">+</button>
            <button id="m3-zout" class="chip-btn" type="button">-</button>
            <button id="m3-iso" class="chip-btn" type="button">أيزومتري / Iso</button>
            <button id="m3-top" class="chip-btn" type="button">علوي / Top</button>
            <button id="m3-front" class="chip-btn" type="button">أمامي / Front</button>
            <button id="m3-side" class="chip-btn" type="button">جانبي / Side</button>
            <button id="m3-tools" class="chip-btn ${appState.toolsExpanded ? 'active' : ''}" type="button">
              ${appState.toolsExpanded ? 'إخفاء الأدوات' : 'الأدوات والطبقات'}
            </button>
          </div>
          ${appState.toolsExpanded ? `
            <div class="chip-row">
              ${[
                ['zones', 'المناطق / Zones'], ['equipment', 'المعدات / Equip'], ['labels', 'الأرقام / Labels'],
                ['posTags', 'POS'], ['interArea', 'روابط / Inter'], ['photoStructs', 'هياكل الصور'],
                ['baseMap', 'الخريطة / Map'], ['grid', 'الشبكة / Grid'], ['pipes', 'الأنابيب / Pipes'],
                ['proposed', 'المقترحات / Props'], ['isolate', 'عزل / Isolate'], ['explode', 'تفكيك / Explode'],
                ['measureMode', 'قياس / Measure']
              ].map(([k, lbl]) => `<button class="chip-btn m3-vis ${vis[k] ? 'active' : ''}" data-k="${k}" type="button">${lbl}</button>`).join('')}
              ${(appState.measurePoints.length || vis.measureMode) ? `<button id="m3-clear-meas" class="chip-btn" type="button">مسح القياس</button>` : ''}
            </div>
          ` : ''}
        </div>
        <div class="canvas-wrap">
          <canvas id="scene3d-canvas"></canvas>
          <div class="hud-box hud-top-start">
            <div style="text-align:center;">
              <div id="m3-compass" style="font-size:16px;color:var(--primary);transform:rotate(${(cam.th * 180) / Math.PI}deg);">▲</div>
              <b style="font-size:11px;">N</b>
            </div>
            <div id="m3-scale" class="mono" style="font-size:11px;">~20 م</div>
          </div>
          <div id="m3-coords" class="hud-box hud-top-end mono">X ${cam.tx.toFixed(1)} · Z ${cam.tz.toFixed(1)}</div>
          ${vis.measureMode ? `<div id="m3-meas-hud" class="hud-bottom-bar"></div>` : ''}
        </div>
        ${selZone ? `
          <div class="bottom-strip">
            <div class="bottom-strip-info">
              <div style="font-weight:800;font-size:14px;">${selEq ? `POS ${esc(selEq.pos)} — ${esc(selEq.tag)}` : `المنطقة ${selZone.id} — ${esc(selZone.nameAr)}`}</div>
              <div class="card-sub">${esc(selEq ? selEq.desc : selZone.summaryAr)}</div>
            </div>
            <button id="m3-open-map" class="btn btn-outline btn-sm" type="button">خريطة</button>
            <button id="m3-open-det" class="btn btn-sm" type="button">التفاصيل</button>
          </div>
        ` : ''}
      </div>
    `;

    const canvas = document.getElementById('scene3d-canvas');
    const ctx = canvas.getContext('2d');
    let sceneData = Scene3DEngine.buildScene(
      appState.dataset, appState.activeModels3d, appState.equipmentRows,
      appState.selectedZoneId, appState.selectedEqIndex, vis.isolate, vis.explode
    );

    const draw = () => {
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const rect = canvas.getBoundingClientRect();
      const w = Math.max(1, Math.round(rect.width)), h = Math.max(1, Math.round(rect.height));
      if (canvas.width !== w * dpr || canvas.height !== h * dpr) {
        canvas.width = w * dpr; canvas.height = h * dpr;
      }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      Scene3DEngine.render3D(ctx, w, h, sceneData, cam, vis, appState.mapImage, appState.measurePoints, appState.hitTargets3D);
      document.getElementById('m3-compass').style.transform = `rotate(${(cam.th * 180) / Math.PI}deg)`;
      document.getElementById('m3-coords').textContent = `X ${cam.tx.toFixed(1)} · Z ${cam.tz.toFixed(1)}`;
      const ppm = h / (2 * cam.ds * Math.tan((20 * Math.PI) / 180));
      const mStep = [1, 2, 5, 10, 20, 50, 100, 200, 500].filter(v => v * ppm <= 120).pop() || 1;
      document.getElementById('m3-scale').textContent = `~${mStep} م`;
      if (vis.measureMode) {
        const mh = document.getElementById('m3-meas-hud');
        if (mh) {
          let dist = 0;
          for (let i = 1; i < appState.measurePoints.length; i++) {
            const a = appState.measurePoints[i - 1], b = appState.measurePoints[i];
            dist += Math.hypot(b[0] - a[0], b[1] - a[1]);
          }
          mh.textContent = appState.measurePoints.length === 0
            ? 'المس نقاطاً على الأرض لقياس المسافة والمساحة'
            : `المسافة: ${dist.toFixed(1)} (نقاط: ${appState.measurePoints.length})`;
        }
      }
    };

    if (!appState.mapImage.complete) appState.mapImage.addEventListener('load', draw, { once: true });
    if (typeof ResizeObserver !== 'undefined') {
      activeResizeObserver = new ResizeObserver(() => requestAnimationFrame(draw));
      activeResizeObserver.observe(canvas.parentElement);
    }
    requestAnimationFrame(draw);

    // Controls
    root.querySelector('#m3-zin').onclick = () => { cam.ds = Math.max(15, cam.ds * 0.8); draw(); };
    root.querySelector('#m3-zout').onclick = () => { cam.ds = Math.min(600, cam.ds * 1.25); draw(); };
    root.querySelector('#m3-iso').onclick = () => { Object.assign(cam, { th: 0.6, ph: 0.95, ds: 260, tx: 0, tz: 0 }); draw(); };
    root.querySelector('#m3-top').onclick = () => { Object.assign(cam, { th: 0, ph: 0.05, ds: 300, tx: 0, tz: 0 }); draw(); };
    root.querySelector('#m3-front').onclick = () => { Object.assign(cam, { th: 0, ph: 1.45, ds: 260, tx: 0, tz: 0 }); draw(); };
    root.querySelector('#m3-side').onclick = () => { Object.assign(cam, { th: Math.PI / 2, ph: 1.45, ds: 260, tx: 0, tz: 0 }); draw(); };
    root.querySelector('#m3-tools').onclick = () => { appState.toolsExpanded = !appState.toolsExpanded; render3DSection(root); };
    const cm = root.querySelector('#m3-clear-meas');
    if (cm) cm.onclick = () => { appState.measurePoints = []; draw(); };
    root.querySelectorAll('.m3-vis').forEach(btn => {
      btn.onclick = () => {
        const k = btn.dataset.k;
        if (k === 'explode' && !vis.explode && appState.selectedZoneId == null && appState.selectedEqIndex == null) {
          showToast('اختر معدة أو منطقة أولاً للتفكيك');
          return;
        }
        vis[k] = !vis[k];
        render3DSection(root);
      };
    });
    if (selZone) {
      root.querySelector('#m3-open-map').onclick = () => focusMapZone(selZone.id, selEq ? selEq.index : -1, false);
      root.querySelector('#m3-open-det').onclick = () => openZoneModal(selZone.id, selEq ? selEq.index : null);
    }

    // Pointer gestures on 3D canvas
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
          cam.ds = Math.max(15, Math.min(600, cam.ds / (d / prevPinch)));
          draw();
        }
        prevPinch = d; moved = true;
      } else if (pointers.size === 1) {
        const dx = e.clientX - prev.x, dy = e.clientY - prev.y;
        if (downPt && Math.hypot(e.clientX - downPt.x, e.clientY - downPt.y) > 6) moved = true;
        if (e.shiftKey || e.buttons === 2) {
          const k = cam.ds * 0.0012;
          cam.tx = Math.max(-120, Math.min(120, cam.tx - (dx * Math.cos(cam.th) + dy * Math.sin(cam.th)) * k));
          cam.tz = Math.max(-140, Math.min(140, cam.tz - (-dx * Math.sin(cam.th) + dy * Math.cos(cam.th)) * k));
        } else {
          cam.th -= dx * 0.006;
          cam.ph = Math.max(0.05, Math.min(1.5, cam.ph - dy * 0.005));
        }
        draw();
      }
    });
    canvas.addEventListener('contextmenu', e => e.preventDefault());
    canvas.addEventListener('wheel', e => {
      e.preventDefault();
      cam.ds = Math.max(15, Math.min(600, cam.ds * (e.deltaY > 0 ? 1.12 : 0.89)));
      draw();
    }, { passive: false });
    canvas.addEventListener('pointerup', e => {
      pointers.delete(e.pointerId);
      if (pointers.size === 0 && !moved) {
        const rect = canvas.getBoundingClientRect();
        const px = e.clientX - rect.left, py = e.clientY - rect.top;
        if (vis.measureMode) {
          const proj = Scene3DEngine.createProjection(cam, rect.width, rect.height);
          const gh = proj.groundHit(px, py);
          if (gh) { appState.measurePoints.push(gh); draw(); }
          return;
        }
        let best = null;
        for (const ht of appState.hitTargets3D) {
          if (Math.hypot(px - ht.cx, py - ht.cy) <= ht.radius) {
            if (!best || ht.depth < best.depth) best = ht;
          }
        }
        if (best) {
          if (best.interZoneKey) openInterZoneModal(best.interZoneKey);
          else if (best.zoneId > 0) {
            appState.selectedZoneId = best.zoneId;
            appState.selectedEqIndex = best.eqIndex >= 0 ? best.eqIndex : null;
            render3DSection(root);
            openZoneModal(best.zoneId, appState.selectedEqIndex);
          }
        } else {
          const proj = Scene3DEngine.createProjection(cam, rect.width, rect.height);
          const gh = proj.groundHit(px, py);
          if (gh) {
            const hit = Object.values(appState.dataset.zonePolygons)
              .slice()
              .sort((a, b) => PlantMath.polygonArea(a.p) - PlantMath.polygonArea(b.p))
              .find(zp => PlantMath.pointInPolygon(gh[0], gh[1], zp.p));
            if (hit) {
              appState.selectedZoneId = hit.id;
              appState.selectedEqIndex = null;
              render3DSection(root);
              openZoneModal(hit.id, null);
            }
          }
        }
      }
    });
  }

  // 2. 2D Map & GPS Section
  function updateGpsUiInPlace() {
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
    el.innerHTML = `
      <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;flex-wrap:wrap;">
        <div>
          <b style="font-size:13px;">بيانات الموقع المباشر (GPS)</b>
          <span class="card-sub"> · ${appState.gpsOn ? 'يعمل' : 'متوقف'}${fix ? ` (${esc(fix.provider)})` : ''}</span>
        </div>
        ${fix ? `<span class="mono" style="font-size:12px;">${fix.lat.toFixed(7)}, ${fix.lon.toFixed(7)} (±${Math.round(fix.acc)}م)</span>` : '<span class="card-sub">لا توجد قراءة بعد</span>'}
      </div>
      <div style="font-size:12px;font-weight:700;color:${zoneCol};margin-top:4px;">${esc(zoneTxt)}</div>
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

  function renderMapSection(root) {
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
          </div>
        </div>
        ${appState.hazardAlertText ? `<div class="banner-warn">⚠️ ${esc(appState.hazardAlertText)}</div>` : ''}
        ${appState.calPanelOpen ? `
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
            ${appState.transform ? `<div style="color:var(--ok);font-weight:700;font-size:12px;">حالة المعايرة: نشطة ✓ (${appState.calibrationPoints.length <= 1 ? 'مرجع الاستراحة بمقياس المخطط' : `خطأ RMS ≈ ${appState.transform.errorMeters.toFixed(1)} م`})</div>` : ''}
            ${appState.geoStatusNote ? `<div style="color:var(--danger);font-size:12px;">${esc(appState.geoStatusNote)}</div>` : ''}
            ${appState.calibrationPoints.length ? `
              <div class="chip-row">
                ${appState.calibrationPoints.map((cp, idx) => `<button class="chip-btn mp-del-cal" data-idx="${idx}" type="button">${cp.label ? esc(cp.label) : `نقطة ${idx + 1}`} (${cp.lat.toFixed(5)}, ${cp.lon.toFixed(5)}) ✕</button>`).join('')}
                <button id="mp-cal-clear" class="chip-btn" style="color:var(--danger);" type="button">مسح الكل</button>
              </div>
            ` : ''}
          </div>
        ` : ''}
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
        compassHeading: appState.compassHeading
      });
    };
    window._redrawMap2D = draw;
    if (!appState.mapImage.complete) appState.mapImage.addEventListener('load', draw, { once: true });
    if (typeof ResizeObserver !== 'undefined') {
      activeResizeObserver = new ResizeObserver(() => requestAnimationFrame(draw));
      activeResizeObserver.observe(canvas.parentElement);
    }
    requestAnimationFrame(draw);

    // Search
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

    // Buttons
    root.querySelector('#mp-gps-btn').onclick = toggleGps;
    root.querySelector('#mp-cal-btn').onclick = () => { appState.calPanelOpen = !appState.calPanelOpen; renderMapSection(root); };
    root.querySelector('#mp-rec-btn').onclick = () => {
      appState.isRecording = !appState.isRecording;
      if (appState.isRecording && !appState.gpsOn) toggleGps();
      else renderMapSection(root);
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
      if (!appState.transform) {
        resetCalibrationToReference();
      }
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

    // Calibration sub-panel actions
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

    // Canvas pan / zoom / tap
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

  // 3. Area Guide
  function renderGuideSection(root) {
    const ds = appState.dataset;
    const eqCountByZone = {};
    appState.equipmentRows.filter(r => !r.isDeleted).forEach(r => { eqCountByZone[r.areaId] = (eqCountByZone[r.areaId] || 0) + 1; });

    root.innerHTML = `
      <div class="scroll-page">
        <div class="page-inner">
          <div class="search-box">
            <span class="search-icon">🔍</span>
            <input id="gd-search" class="search-input" type="search" placeholder="ابحث عن منطقة بالرقم أو الاسم أو الوظيفة..." value="${esc(appState.guideQuery)}" />
          </div>
          <div class="chip-row">
            <button class="chip-btn gd-type ${!appState.guideType ? 'active' : ''}" data-t="" type="button">الكل (${ds.zones.length})</button>
            ${Object.entries(ds.types).map(([code, [col, lbl]]) => `
              <button class="chip-btn gd-type ${appState.guideType === code ? 'active' : ''}" data-t="${code}" type="button">
                <span class="dot" style="background:${col};"></span>${esc(lbl)}
              </button>
            `).join('')}
          </div>
          <div id="gd-list" style="display:flex;flex-direction:column;gap:12px;"></div>
        </div>
      </div>
    `;

    const listEl = root.querySelector('#gd-list');
    const renderList = () => {
      const q = appState.guideQuery.trim();
      const filtered = ds.zones.filter(z => {
        const tm = !appState.guideType || z.type === appState.guideType;
        const qm = !q || String(z.id) === q || z.nameAr.includes(q) || z.summaryAr.includes(q);
        return tm && qm;
      });
      const showInter = !q && !appState.guideType;
      listEl.innerHTML = `
        ${showInter ? `
          <div style="font-weight:800;color:var(--primary);font-size:14px;">معارض الترابط بين المناطق / Inter-Area Galleries</div>
          ${Object.entries(appState.photos.interZoneGalleries || {}).map(([k, g]) => `
            <div class="card gd-inter" data-k="${esc(k)}" style="cursor:pointer;border-color:rgba(217,119,6,0.4);">
              <div class="card-header" style="margin-bottom:8px;">
                <div>
                  <div class="card-title">📸 ${esc(g.title)}</div>
                  <div class="card-sub">${esc(g.relation)}</div>
                </div>
                <span class="badge badge-primary">${g.photos.length} صور</span>
              </div>
              ${renderPhotoStripHtml(g.photos, k)}
            </div>
          `).join('')}
        ` : ''}
        ${filtered.length === 0 ? `<div class="card card-sub">لا توجد مناطق مطابقة للبحث.</div>` : filtered.map(z => {
          const zCol = zoneColor(z.id);
          const txtCol = PlantMath.isDarkHex(zCol) ? '#FFFFFF' : '#111111';
          const photos = appState.photos.zonePhotos[String(z.id)] || [];
          const rels = relatedInterGalleries(z.id);
          const tInfo = ds.types[z.type];
          return `
            <div class="card gd-zone" data-z="${z.id}" style="cursor:pointer;">
              <div style="display:flex;gap:12px;align-items:center;margin-bottom:${photos.length || rels.length ? '8px' : '0'};">
                <span class="zone-circle" style="background:${zCol};color:${txtCol};">${z.id}</span>
                <div style="flex:1;min-width:0;">
                  <div class="card-title">${esc(z.nameAr)}</div>
                  <div class="card-sub">${esc(z.summaryAr)}</div>
                  <div style="display:flex;gap:8px;flex-wrap:wrap;font-size:11px;margin-top:4px;">
                    ${tInfo ? `<span style="color:var(--primary);font-weight:700;">${esc(tInfo[1])}</span>` : ''}
                    <span style="color:var(--text-muted);">• ${eqCountByZone[z.id] || 0} معدة</span>
                    ${photos.length ? `<span style="color:var(--ok);font-weight:700;">• ${photos.length} صور</span>` : '<span style="color:var(--text-muted);">• بلا صور ميدانية</span>'}
                  </div>
                </div>
              </div>
              ${photos.length ? renderPhotoStripHtml(photos, String(z.id)) : (rels.length ? renderPhotoStripHtml(rels[0].photos, rels[0].key) : '')}
            </div>
          `;
        }).join('')}
      `;
      listEl.querySelectorAll('.gd-inter').forEach(c => c.onclick = e => {
        if (e.target.closest('.photo-thumb-btn')) return;
        openInterZoneModal(c.dataset.k);
      });
      listEl.querySelectorAll('.gd-zone').forEach(c => c.onclick = e => {
        if (e.target.closest('.photo-thumb-btn')) return;
        openZoneModal(Number(c.dataset.z));
      });
      listEl.querySelectorAll('.photo-thumb-btn').forEach(b => b.onclick = e => {
        e.stopPropagation();
        openLightbox(b.dataset.album, Number(b.dataset.idx));
      });
    };

    renderList();
    root.querySelector('#gd-search').addEventListener('input', e => { appState.guideQuery = e.target.value; renderList(); });
    root.querySelectorAll('.gd-type').forEach(b => b.onclick = () => {
      appState.guideType = b.dataset.t || null;
      root.querySelectorAll('.gd-type').forEach(x => x.classList.toggle('active', (x.dataset.t || null) === appState.guideType));
      renderList();
    });
  }

  function renderPhotoStripHtml(photos, albumId) {
    const shown = photos.slice(0, 4);
    const extra = photos.length - shown.length;
    return `
      <div class="photo-strip">
        ${shown.map((p, idx) => `
          <button class="photo-thumb-btn" data-album="${esc(albumId)}" data-idx="${idx}" type="button">
            <img src="assets/photos/thumb/${esc(p.f)}.webp" loading="lazy" alt="" />
            ${idx === shown.length - 1 && extra > 0 ? `<span class="photo-more-overlay">+${extra}</span>` : ''}
          </button>
        `).join('')}
      </div>
    `;
  }

  // 4. Equipment Search
  function renderEquipmentSection(root) {
    const ds = appState.dataset;
    root.innerHTML = `
      <div class="toolbar-bar">
        <div class="search-box">
          <span class="search-icon">🔍</span>
          <input id="eq-search" class="search-input" type="search" placeholder="ابحث بـ POS أو Tag أو الوصف..." value="${esc(appState.eqQuery)}" />
        </div>
        <div class="chip-row">
          <button class="chip-btn eq-area ${!appState.eqArea ? 'active' : ''}" data-a="" type="button">كل المناطق (${appState.equipmentRows.filter(r => !r.isDeleted).length})</button>
          ${ds.zones.map(z => `<button class="chip-btn eq-area ${appState.eqArea === z.id ? 'active' : ''}" data-a="${z.id}" type="button">م ${z.id}</button>`).join('')}
        </div>
      </div>
      <div class="scroll-page">
        <div id="eq-list" class="page-inner"></div>
      </div>
    `;

    const listEl = root.querySelector('#eq-list');
    const renderList = () => {
      const q = appState.eqQuery.trim().toLowerCase();
      const active = appState.equipmentRows.filter(r =>
        !r.isDeleted &&
        (!appState.eqArea || r.areaId === appState.eqArea) &&
        (!q || r.pos.toLowerCase().includes(q) || r.tag.toLowerCase().includes(q) || r.desc.toLowerCase().includes(q) || String(r.areaId) === q)
      );
      listEl.innerHTML = active.length === 0
        ? `<div class="card card-sub">لا توجد معدات مطابقة للبحث.</div>`
        : active.map(eq => {
          const zName = ds.zones.find(z => z.id === eq.areaId)?.nameAr || '';
          return `
            <div class="card">
              <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;margin-bottom:6px;">
                <span class="badge badge-primary mono">POS ${esc(eq.pos)}</span>
                <b class="mono" style="flex:1;">${esc(eq.tag)}</b>
                <span class="badge ${eq.hasModel ? 'badge-ok' : ''}">${eq.hasModel ? 'مجسّمة 3D' : 'سجل فقط'}</span>
              </div>
              <div style="margin-bottom:8px;">${esc(eq.desc)}</div>
              <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;flex-wrap:wrap;">
                <span class="card-sub">المنطقة ${eq.areaId} — ${esc(zName)}</span>
                <div style="display:flex;gap:6px;">
                  <button class="btn btn-outline btn-sm eq-card" data-z="${eq.areaId}" data-eq="${eq.index}" type="button">البطاقة</button>
                  <button class="btn btn-sm eq-map" data-z="${eq.areaId}" data-eq="${eq.index}" type="button">الخريطة</button>
                </div>
              </div>
            </div>
          `;
        }).join('');
      listEl.querySelectorAll('.eq-card').forEach(b => b.onclick = () => openZoneModal(Number(b.dataset.z), Number(b.dataset.eq)));
      listEl.querySelectorAll('.eq-map').forEach(b => b.onclick = () => focusMapZone(Number(b.dataset.z), Number(b.dataset.eq), false));
    };

    renderList();
    root.querySelector('#eq-search').addEventListener('input', e => { appState.eqQuery = e.target.value; renderList(); });
    root.querySelectorAll('.eq-area').forEach(b => b.onclick = () => {
      appState.eqArea = b.dataset.a ? Number(b.dataset.a) : null;
      root.querySelectorAll('.eq-area').forEach(x => x.classList.toggle('active', (x.dataset.a ? Number(x.dataset.a) : null) === appState.eqArea));
      renderList();
    });
  }

  // 5. Equipment Register
  function renderRegisterSection(root) {
    const activeCount = appState.equipmentRows.filter(r => !r.isDeleted).length;

    root.innerHTML = `
      <div class="scroll-page">
        <div class="page-inner">
          <div class="card" style="display:flex;flex-direction:column;gap:8px;">
            <div class="card-title">سجل المعدات والتعديلات (${activeCount} نشط / ${appState.equipmentRows.length} إجمالي)</div>
            <div class="card-sub">كل تعديل أو إضافة أو حذف يتطلب ذكر السبب ويُحفظ محلياً في المتصفح (localStorage).</div>
            <div class="chip-row">
              <button id="rg-add" class="btn btn-sm" type="button">+ إضافة معدة</button>
              <button id="rg-csv" class="btn btn-outline btn-sm" type="button">تصدير CSV</button>
              <label class="btn btn-outline btn-sm" style="cursor:pointer;">استيراد CSV<input id="rg-import" type="file" accept=".csv,text/csv" style="display:none;" /></label>
              <button id="rg-restore" class="btn btn-outline btn-sm" type="button">استعادة الأصل</button>
            </div>
            <div class="search-box">
              <span class="search-icon">🔍</span>
              <input id="rg-search" class="search-input" type="search" placeholder="تصفية السجل..." value="${esc(appState.regQuery)}" />
            </div>
          </div>
          <details class="card">
            <summary>سجل التغييرات (${appState.overlay.logs.length}) <span>▾</span></summary>
            ${appState.overlay.logs.length === 0 ? '<div class="card-sub">لا توجد تعديلات مسجلة بعد.</div>' :
              appState.overlay.logs.slice().reverse().slice(0, 50).map(l => `
                <div style="padding:6px 0;border-bottom:1px solid var(--border-light);">
                  <div><b style="color:var(--primary);">${esc(l.action)}</b> · <span class="mono">POS ${esc(l.pos)}</span> · <span class="card-sub">${esc(l.timestamp)}</span></div>
                  <div style="font-size:13px;">${esc(l.detail)} — السبب: ${esc(l.reason)}</div>
                </div>
              `).join('')}
          </details>
          <div id="rg-list" style="display:flex;flex-direction:column;gap:12px;"></div>
        </div>
      </div>
    `;

    const listEl = root.querySelector('#rg-list');
    const renderList = () => {
      const q = appState.regQuery.trim().toLowerCase();
      const filtered = appState.equipmentRows.filter(r => !q || r.pos.toLowerCase().includes(q) || r.tag.toLowerCase().includes(q) || r.desc.toLowerCase().includes(q) || String(r.areaId) === q);
      listEl.innerHTML = filtered.length === 0
        ? `<div class="card card-sub">لا توجد صفوف مطابقة للتصفية.</div>`
        : filtered.map(eq => `
          <div class="card" style="${eq.isDeleted ? 'background:rgba(254,226,226,0.35);' : ''}">
            <div style="display:flex;align-items:center;gap:8px;margin-bottom:4px;">
              <b class="mono" style="color:var(--primary);${eq.isDeleted ? 'text-decoration:line-through;' : ''}">${esc(eq.pos)}</b>
              <b class="mono" style="flex:1;${eq.isDeleted ? 'text-decoration:line-through;' : ''}">${esc(eq.tag)}</b>
              <span class="badge">${eq.isDeleted ? 'ملغاة' : eq.isAdded ? 'مضافة' : eq.isModified ? 'معدّلة' : 'أصلية'}</span>
            </div>
            <div style="font-size:13px;margin-bottom:8px;">${esc(eq.desc)} • منطقة ${eq.areaId}</div>
            <div style="display:flex;gap:8px;flex-wrap:wrap;">
              <button class="btn btn-outline btn-sm rg-edit" data-idx="${eq.index}" data-aidx="${eq.addedIdx}" type="button">تعديل</button>
              <button class="btn btn-outline btn-sm rg-del" data-idx="${eq.index}" data-aidx="${eq.addedIdx}" type="button">${eq.isDeleted ? 'استرجاع' : 'حذف'}</button>
            </div>
          </div>
        `).join('');
      listEl.querySelectorAll('.rg-edit').forEach(b => b.onclick = () => {
        const eq = findEq(Number(b.dataset.idx), Number(b.dataset.aidx));
        if (eq) openEditEqDialog(eq);
      });
      listEl.querySelectorAll('.rg-del').forEach(b => b.onclick = () => {
        const eq = findEq(Number(b.dataset.idx), Number(b.dataset.aidx));
        if (!eq) return;
        openReasonDialog(eq.isDeleted ? `استرجاع المعدة ${eq.pos}` : `حذف المعدة ${eq.pos}`, `${eq.tag} — ${eq.desc}`, eq.isDeleted ? 'استرجاع' : 'تأكيد الحذف', reason => {
          if (eq.isAdded) {
            appState.overlay.added.splice(eq.addedIdx, 1);
            appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'حذف', pos: eq.pos, detail: 'حذف معدة مضافة', reason });
          } else if (eq.isDeleted) {
            appState.overlay.deleted = appState.overlay.deleted.filter(x => x !== eq.index);
            appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'استرجاع', pos: eq.pos, detail: 'إلغاء الحذف', reason });
          } else {
            appState.overlay.deleted.push(eq.index);
            appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'حذف', pos: eq.pos, detail: 'إلغاء في السجل', reason });
          }
          savePersisted(); rebuildRegisterAndAudit(); renderRegisterSection(root);
        });
      });
    };

    renderList();
    root.querySelector('#rg-search').addEventListener('input', e => { appState.regQuery = e.target.value; renderList(); });
    root.querySelector('#rg-add').onclick = () => openEditEqDialog(null);
    root.querySelector('#rg-csv').onclick = () => {
      downloadTextFile('PTW_Equipment_Register.csv', PlantMath.buildRegisterCsv(appState.equipmentRows), 'text/csv;charset=utf-8');
      showToast('تم تنزيل سجل المعدات CSV');
    };
    root.querySelector('#rg-import').onchange = async e => {
      const file = e.target.files[0];
      if (!file) return;
      const text = await file.text();
      const rows = PlantMath.parseCsv(text);
      if (rows.length < 2) { showToast('الملف فارغ أو غير صالح'); return; }
      openReasonDialog('استيراد بيانات المعدات', `تمت قراءة ${rows.length - 1} صف. أدخل سبب الاستيراد.`, 'تطبيق', reason => {
        importCsvRows(rows, reason);
      });
    };
    root.querySelector('#rg-restore').onclick = () => openReasonDialog('استعادة السجل الأصلي', 'سيتم إلغاء جميع التعديلات وإرجاع السجل الافتراضي.', 'استعادة', reason => {
      const logs = [...appState.overlay.logs, { timestamp: new Date().toISOString(), action: 'استعادة الأصل', pos: '-', detail: 'إلغاء كل التعديلات', reason }];
      appState.overlay = { edited: {}, deleted: [], added: [], modelOverrides: {}, logs };
      savePersisted(); rebuildRegisterAndAudit(); renderRegisterSection(root);
      showToast('تمت استعادة السجل الأصلي');
    });
  }

  function findEq(idx, aidx) {
    return aidx >= 0 ? appState.equipmentRows.find(r => r.isAdded && r.addedIdx === aidx) : appState.equipmentRows.find(r => !r.isAdded && r.index === idx);
  }

  function openReasonDialog(title, subtitle, confirmLabel, onConfirm) {
    openFormModal(`
      <h3>${esc(title)}</h3>
      <div class="card-sub">${esc(subtitle)}</div>
      <div class="field-group"><label>سبب التغيير (إلزامي)</label><textarea id="rs-txt" class="field-input" rows="2"></textarea></div>
      <div style="display:flex;gap:8px;justify-content:flex-end;">
        <button id="rs-cancel" class="btn btn-outline btn-sm" type="button">إلغاء</button>
        <button id="rs-ok" class="btn btn-sm" type="button">${esc(confirmLabel)}</button>
      </div>
    `, (card, close) => {
      card.querySelector('#rs-cancel').onclick = close;
      card.querySelector('#rs-ok').onclick = () => {
        const r = card.querySelector('#rs-txt').value.trim();
        if (!r) return;
        close();
        onConfirm(r);
      };
    });
  }

  function openEditEqDialog(initial) {
    const zMax = appState.dataset.zones.length;
    openFormModal(`
      <h3>${initial ? `تعديل المعدة ${esc(initial.pos)}` : 'إضافة معدة جديدة'}</h3>
      <div class="field-group"><label>رقم الموضع POS</label><input id="ed-pos" class="field-input mono" value="${esc(initial?.pos || '')}" /></div>
      <div class="field-group"><label>الوسم Tag</label><input id="ed-tag" class="field-input mono" value="${esc(initial?.tag || '')}" /></div>
      <div class="field-group"><label>الوصف Description</label><input id="ed-desc" class="field-input" value="${esc(initial?.desc || '')}" /></div>
      <div class="field-group"><label>رقم المنطقة (1 - ${zMax})</label><input id="ed-area" class="field-input mono" type="number" min="1" max="${zMax}" value="${initial?.areaId || 1}" /></div>
      <div class="field-group"><label>سبب التعديل (إلزامي)</label><input id="ed-reason" class="field-input" /></div>
      <div id="ed-err" style="color:var(--danger);font-size:12px;"></div>
      <div style="display:flex;gap:8px;justify-content:flex-end;">
        <button id="ed-cancel" class="btn btn-outline btn-sm" type="button">إلغاء</button>
        <button id="ed-save" class="btn btn-sm" type="button">حفظ</button>
      </div>
    `, (card, close) => {
      card.querySelector('#ed-cancel').onclick = close;
      card.querySelector('#ed-save').onclick = () => {
        const pos = card.querySelector('#ed-pos').value.trim();
        const tag = card.querySelector('#ed-tag').value.trim();
        const desc = card.querySelector('#ed-desc').value.trim();
        const areaId = parseInt(card.querySelector('#ed-area').value, 10);
        const reason = card.querySelector('#ed-reason').value.trim();
        const err = card.querySelector('#ed-err');
        if (!pos || !tag) { err.textContent = 'رقم الموضع والوسم مطلوبان'; return; }
        if (isNaN(areaId) || areaId < 1 || areaId > zMax) { err.textContent = `رقم المنطقة يجب أن يكون بين 1 و ${zMax}`; return; }
        if (!reason) { err.textContent = 'سبب التعديل إلزامي'; return; }
        if (initial) {
          if (initial.isAdded) appState.overlay.added[initial.addedIdx] = { pos, tag, desc, areaId };
          else appState.overlay.edited[String(initial.index)] = { pos, tag, desc, areaId };
          appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'تعديل', pos, detail: `${tag} — ${desc} — منطقة ${areaId}`, reason });
        } else {
          appState.overlay.added.push({ pos, tag, desc, areaId });
          appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'إضافة', pos, detail: `${tag} — ${desc} — منطقة ${areaId}`, reason });
        }
        savePersisted(); rebuildRegisterAndAudit(); close(); renderRegisterSection(document.getElementById('main-content'));
        showToast('تم حفظ التعديل');
      };
    });
  }

  function importCsvRows(rawRows, reason) {
    const header = rawRows[0].map(c => c.trim().toLowerCase());
    const cPos = header.findIndex(h => ['pos', 'pos.', 'item', 'رقم pos', 'الموضع'].includes(h));
    const cTag = header.findIndex(h => ['tag', 'tag no', 'tag no.', 'الوسم'].includes(h));
    const cDesc = header.findIndex(h => ['description', 'desc', 'الوصف'].includes(h));
    const cArea = header.findIndex(h => ['area', 'zone', 'م', 'المنطقة'].includes(h));
    if (cPos < 0 || cTag < 0 || cArea < 0) { showToast('تعذّر العثور على أعمدة POS وTag وArea'); return; }
    const origByPos = new Map(appState.dataset.equipment.map(e => [e.pos, e]));
    let nEdit = 0, nAdd = 0;
    for (let i = 1; i < rawRows.length; i++) {
      const r = rawRows[i];
      const pos = (r[cPos] || '').trim(), tag = (r[cTag] || '').trim();
      const desc = cDesc >= 0 ? (r[cDesc] || '').trim() : '';
      const areaId = parseInt((r[cArea] || '').trim(), 10);
      if (!pos || !tag || isNaN(areaId) || areaId < 1 || areaId > 29) continue;
      const orig = origByPos.get(pos);
      if (orig) { appState.overlay.edited[String(orig.index)] = { pos, tag, desc: desc || orig.desc, areaId }; nEdit++; }
      else { appState.overlay.added.push({ pos, tag, desc, areaId }); nAdd++; }
    }
    appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'استيراد ملف', pos: '-', detail: `تعديل ${nEdit} · إضافة ${nAdd}`, reason });
    savePersisted(); rebuildRegisterAndAudit(); renderRegisterSection(document.getElementById('main-content'));
    showToast(`استيراد: تعديل ${nEdit} · إضافة ${nAdd}`);
  }

  // 6. Audit Section
  function renderAuditSection(root) {
    const a = appState.auditSummary;
    root.innerHTML = `
      <div class="scroll-page">
        <div class="page-inner">
          <div style="font-weight:800;font-size:16px;">تدقيق النموذج الهندسي وسجل المعدات / Engineering Model Audit</div>
          <div class="kpi-grid">
            <div class="kpi-card"><div class="card-sub">إجمالي المعدات</div><div class="kpi-val">${a.totalRecords}</div></div>
            <div class="kpi-card"><div class="card-sub">مرتبطة بـ 3D</div><div class="kpi-val" style="color:var(--ok);">${a.linkedCount} (${a.coveragePercent}%)</div></div>
            <div class="kpi-card"><div class="card-sub">بلا مجسم</div><div class="kpi-val" style="color:var(--primary);">${a.missingItems.length}</div></div>
            <div class="kpi-card"><div class="card-sub">وسوم مكررة</div><div class="kpi-val">${a.duplicateTags.length}</div></div>
            <div class="kpi-card"><div class="card-sub">BY OTHERS</div><div class="kpi-val">${a.byOthersCount}</div></div>
            <div class="kpi-card"><div class="card-sub">تداخل SAT (0.6 م)</div><div class="kpi-val" style="color:${a.overlapCount > 0 ? 'var(--danger)' : 'var(--ok)'};">${a.overlapCount}</div></div>
          </div>
          <details class="card" open>
            <summary>مصفوفة المناطق (${a.areaRows.length}) <span>▾</span></summary>
            ${a.areaRows.map(r => `
              <div class="list-row au-z" data-z="${r.id}" style="cursor:pointer;">
                <b class="mono" style="color:var(--primary);width:26px;">${r.id}</b>
                <div style="flex:1;">
                  <div>${esc(r.nameAr)}</div>
                  ${r.notes.length ? `<div class="card-sub">${esc(r.notes[0])}</div>` : ''}
                </div>
                <span class="mono badge">${r.linked}/${r.items}</span>
              </div>
            `).join('')}
          </details>
          <details class="card">
            <summary>معدات بلا مجسم ثلاثي الأبعاد (${a.missingItems.length}) <span>▾</span></summary>
            ${a.missingItems.map(eq => `<div class="list-row"><b class="mono" style="color:var(--primary);">${esc(eq.pos)}</b><span>${esc(eq.tag)} — ${esc(eq.desc)} (م ${eq.areaId})</span></div>`).join('')}
          </details>
        </div>
      </div>
    `;
    root.querySelectorAll('.au-z').forEach(r => r.onclick = () => openZoneModal(Number(r.dataset.z)));
  }

  // 7. Checklists
  function renderChecklistsSection(root) {
    const ds = appState.dataset;
    root.innerHTML = `
      <div class="scroll-page">
        <div class="page-inner">
          ${Object.entries(ds.types).map(([code, [col, labelAr]]) => {
            const list = ds.checklists[code] || [];
            const zones = ds.zones.filter(z => z.type === code);
            return `
              <div class="card">
                <div style="display:flex;align-items:center;gap:8px;margin-bottom:8px;">
                  <span class="dot" style="background:${col};width:14px;height:14px;border-radius:4px;"></span>
                  <div class="card-title">${esc(labelAr)}</div>
                </div>
                <div class="chip-row" style="margin-bottom:8px;">
                  ${zones.map(z => `<button class="chip-btn ck-z" data-z="${z.id}" type="button"><span class="dot" style="background:${zoneColor(z.id)};"></span>${z.id} ${esc(z.nameAr)}</button>`).join('')}
                </div>
                ${list.map((txt, idx) => {
                  const key = `${code}_${idx}`;
                  return `
                    <label class="check-row">
                      <input class="ck-box" data-k="${key}" type="checkbox" ${appState.checkedItems.has(key) ? 'checked' : ''} />
                      <span>${esc(txt)}</span>
                    </label>
                  `;
                }).join('')}
              </div>
            `;
          }).join('')}
        </div>
      </div>
    `;
    root.querySelectorAll('.ck-z').forEach(b => b.onclick = () => openZoneModal(Number(b.dataset.z)));
    root.querySelectorAll('.ck-box').forEach(cb => cb.onchange = () => {
      if (cb.checked) appState.checkedItems.add(cb.dataset.k);
      else appState.checkedItems.delete(cb.dataset.k);
      savePersisted();
    });
  }

  // 8. Safety & Emergency
  function renderSafetySection(root) {
    const ds = appState.dataset;
    const planNotes = [
      'عرض مسارات الهروب الخارجية متر واحد على الأقل.',
      'طفايات: مسحوق جاف عجلات 50 كغ وأخرى 12 كغ (A,B,C) بغطاء حماية جوية.',
      'طفايات 12 كغ مسحوق جاف مع 5 كغ CO2 بغطاء حماية جوية في المواضع المحددة.',
      'لافتتا P1 وP2 تُركّبان مع لوحة الإجراءات الإلزامية.',
      'المخطط يخص مسارات الهروب ومعدات السلامة فقط.'
    ];
    const prePermit = [
      'حدّد أقرب نقطة تجمع ومسار هروب لموقع العمل واذكرهما للفريق.',
      'حدّد أقرب طفاية ونقطة إنذار ودش طوارئ.',
      'راجع اتجاه الرياح السائدة (كم الرياح) لاختيار موضع التجمع.',
      'احترم لافتات التحذير في المنطقة (حرارة المشاعل، كيماويات، جهد عالٍ).'
    ];
    root.innerHTML = `
      <div class="scroll-page">
        <div class="page-inner">
          <div class="card" style="background:var(--surface-tint);">مأخوذ من مفتاح مخطط مسارات الهروب ومعدات السلامة (وثيقة معتمدة للإنشاء).</div>
          <div class="card">
            <div class="card-title" style="margin-bottom:8px;">رموز السلامة ومعدات الطوارئ (${ds.safetySigns.length})</div>
            ${ds.safetySigns.map(s => `
              <div class="list-row">
                <span class="badge badge-primary mono">${esc(s.code)}</span>
                <span style="flex:1;">${esc(s.descAr)}</span>
                <b class="mono">${esc(s.count)}</b>
              </div>
            `).join('')}
          </div>
          <details class="card" open><summary>ملاحظات المخطط <span>▾</span></summary>${planNotes.map(n => `<div>• ${esc(n)}</div>`).join('')}</details>
          <details class="card" open><summary>قبل البدء بأي تصريح <span>▾</span></summary>${prePermit.map(n => `<div>• ${esc(n)}</div>`).join('')}</details>
        </div>
      </div>
    `;
  }

  // 9. PA/GA Tags
  function renderPaGaSection(root) {
    root.innerHTML = `
      <div class="toolbar-bar">
        <div class="card-title">النداء العام والإنذار PA/GA (${appState.dataset.pagaTags.length} وسم)</div>
        <div class="search-box">
          <span class="search-icon">🔍</span>
          <input id="pg-search" class="search-input" type="search" placeholder="ابحث عن وسم PA/GA..." value="${esc(appState.pagaQuery)}" />
        </div>
      </div>
      <div class="scroll-page">
        <div id="pg-list" class="page-inner"></div>
      </div>
    `;
    const listEl = root.querySelector('#pg-list');
    const renderList = () => {
      const q = appState.pagaQuery.trim().toLowerCase();
      const list = appState.dataset.pagaTags.filter(t => !q || t.tag.toLowerCase().includes(q) || t.typeAr.toLowerCase().includes(q) || t.typeEn.toLowerCase().includes(q));
      listEl.innerHTML = list.length === 0
        ? `<div class="card card-sub">لا توجد وسوم مطابقة للبحث.</div>`
        : list.map(t => `
          <div class="card" style="display:flex;align-items:center;justify-content:space-between;gap:10px;">
            <b class="mono">${/speaker/i.test(t.typeEn) ? '📢' : '🚨'} ${esc(t.tag)}</b>
            <div style="text-align:left;">
              <div>${esc(t.typeAr)}</div>
              <div class="card-sub">${esc(t.typeEn)}</div>
            </div>
          </div>
        `).join('');
    };
    renderList();
    root.querySelector('#pg-search').addEventListener('input', e => { appState.pagaQuery = e.target.value; renderList(); });
  }

  // 10. Training Quiz
  function renderQuizSection(root) {
    const qz = appState.quiz;
    if (qz.finished) {
      root.innerHTML = `
        <div class="scroll-page">
          <div class="page-inner">
            <div class="card" style="text-align:center;padding:24px;">
              <div class="card-title">النتيجة النهائية / Final Score</div>
              <div class="mono" style="font-size:32px;font-weight:800;color:var(--primary);margin:12px 0;">${qz.score} / ${qz.questions.length}</div>
              <button id="qz-restart" class="btn" type="button">إعادة الاختبار / Restart Quiz</button>
            </div>
          </div>
        </div>
      `;
      root.querySelector('#qz-restart').onclick = () => { buildNewQuiz(); renderQuizSection(root); };
      return;
    }
    const q = qz.questions[qz.idx];
    const opts = qz.options[qz.idx];
    root.innerHTML = `
      <div class="scroll-page">
        <div class="page-inner">
          <div style="font-weight:800;color:var(--primary);">السؤال ${qz.idx + 1} من ${qz.questions.length} • النتيجة: ${qz.score}</div>
          <div class="card">
            <div class="card-sub">أي رقم منطقة يتطابق مع الوصف التالي؟</div>
            <div class="card-title" style="margin:6px 0;">${esc(q.nameAr)}</div>
            <div>${esc(q.summaryAr)}</div>
          </div>
          ${opts.map(opt => {
            let style = '';
            if (qz.chosen != null) {
              if (opt.id === q.id) style = 'background:var(--ok-soft);border-color:var(--ok);';
              else if (opt.id === qz.chosen) style = 'background:var(--danger-soft);border-color:var(--danger);';
            }
            return `<button class="btn btn-outline qz-opt" data-id="${opt.id}" ${qz.chosen != null ? 'disabled' : ''} style="width:100%;${style}" type="button">المنطقة ${opt.id} — ${esc(opt.nameAr)}</button>`;
          }).join('')}
          ${qz.chosen != null ? `<button id="qz-next" class="btn" style="width:100%;" type="button">${qz.idx + 1 >= qz.questions.length ? 'عرض النتيجة' : 'السؤال التالي / Next'}</button>` : ''}
        </div>
      </div>
    `;
    root.querySelectorAll('.qz-opt').forEach(b => b.onclick = () => {
      if (qz.chosen != null) return;
      const id = Number(b.dataset.id);
      qz.chosen = id;
      if (id === q.id) qz.score++;
      renderQuizSection(root);
    });
    const nxt = root.querySelector('#qz-next');
    if (nxt) nxt.onclick = () => {
      qz.idx++;
      qz.chosen = null;
      if (qz.idx >= qz.questions.length) qz.finished = true;
      renderQuizSection(root);
    };
  }

  function downloadTextFile(filename, content, mime) {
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

  async function init() {
    loadPersisted();
    document.getElementById('menu-open-btn').onclick = openDrawer;
    document.getElementById('drawer-close-btn').onclick = closeDrawer;
    document.getElementById('drawer-backdrop').onclick = closeDrawer;
    document.getElementById('quick-3d-btn').onclick = () => navigateTo('m3');
    document.getElementById('quick-map-btn').onclick = () => navigateTo('mp');
    document.getElementById('detail-modal').onclick = e => { if (e.target.id === 'detail-modal') e.target.classList.add('hidden'); };
    document.getElementById('form-modal').onclick = e => { if (e.target.id === 'form-modal') e.target.classList.add('hidden'); };
    bindLightboxEvents();
    window.addEventListener('keydown', e => {
      if (e.key === 'Escape') {
        if (appState.lightbox) { closeLightbox(); return; }
        const fm = document.getElementById('form-modal');
        if (!fm.classList.contains('hidden')) { fm.classList.add('hidden'); return; }
        const dm = document.getElementById('detail-modal');
        if (!dm.classList.contains('hidden')) { dm.classList.add('hidden'); return; }
        closeDrawer();
      } else if (appState.lightbox) {
        if (e.key === 'ArrowLeft') document.getElementById('lb-next').click();
        else if (e.key === 'ArrowRight') document.getElementById('lb-prev').click();
      }
    });

    try {
      const [plantRes, photosRes] = await Promise.all([
        fetch('assets/plant_data.json'),
        fetch('assets/photos.json')
      ]);
      const plantData = await plantRes.json();
      const photosData = await photosRes.json();

      // Normalize zonePolygons entries to include numeric id
      for (const [k, zp] of Object.entries(plantData.zonePolygons || {})) {
        zp.id = Number(k);
      }

      appState.dataset = plantData;
      appState.photos = photosData;
      appState.mapImage.src = 'assets/plant_map.png';

      rebuildRegisterAndAudit();
      buildNewQuiz();
      renderDrawer();
      renderSection();
      document.getElementById('loading-overlay').classList.add('hidden');
    } catch (err) {
      document.getElementById('loading-overlay').innerHTML = `<div class="loading-card"><h2>تعذّر تحميل بيانات المحطة</h2><p>${esc(err.message)}</p></div>`;
    }
  }

  window.addEventListener('DOMContentLoaded', init);
})();

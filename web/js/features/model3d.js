// 3D Plant Model interactive section (Item 9)
import { PlantMath } from '../core/math.js';
import {
  COLOR_MODES,
  detectAutoQualityTier,
  DISCIPLINE_LAYERS,
  inspectGlbBuffer,
  permitStatusColorHex,
  QUALITY_TIERS,
  riskColorHex,
  worldUnitsToMeters
} from '../core/glbEngine.js';
import { appState, esc, savePersisted } from '../store/state.js';
import { openInterZoneModal, openZoneModal } from '../ui/modals.js';
import { focusMapZone, setResizeObserver, showToast } from '../ui/shell.js';

let tourTimer = null;

export function render3DSection(root) {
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
        ${appState.toolsExpanded ? (() => {
          const qTier = QUALITY_TIERS[detectAutoQualityTier()];
          const vps = appState.selectedZoneId != null
            ? (appState.savedViewpoints || []).filter(v => v.zoneId === appState.selectedZoneId)
            : (appState.savedViewpoints || []);
          return `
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
          <div class="chip-row">
            ${COLOR_MODES.map(cm => `<button class="chip-btn m3-cm ${vis.colorMode === cm.code ? 'active' : ''}" data-cm="${cm.code}" type="button">${cm.labelAr}</button>`).join('')}
            <button id="m3-cut-toggle" class="chip-btn ${vis.sectionPlaneEnabled ? 'active' : ''}" type="button">قصّ أفقي / Cut</button>
            <label class="chip-btn" style="cursor:pointer;">
              فحص GLB (${appState.glbManifest.availableZones}/${appState.glbManifest.totalZones})
              <input id="m3-glb-file" type="file" accept=".glb" style="display:none;" />
            </label>
            <span class="chip-btn" style="pointer-events:none;font-weight:700;">جودة: ${qTier.labelAr}</span>
          </div>
          <div class="chip-row">
            ${DISCIPLINE_LAYERS.map(ly => `<button class="chip-btn m3-lyr ${vis.disciplineFilter === ly.code ? 'active' : ''}" data-lyr="${ly.code}" type="button">${ly.labelAr}</button>`).join('')}
          </div>
          ${vis.sectionPlaneEnabled ? `
            <div class="chip-row" style="align-items:center;">
              <span style="font-size:12px;">ارتفاع القصّ: <b id="m3-cut-val">${Number(vis.sectionPlaneY).toFixed(1)} م</b></span>
              <input id="m3-cut-slider" type="range" min="1" max="20" step="0.5" value="${vis.sectionPlaneY}" style="flex:1;max-width:260px;" />
            </div>
          ` : ''}
          <div class="chip-row" style="align-items:center;">
            <input id="m3-vp-name" class="input" placeholder="اسم زاوية المشاهدة" style="max-width:160px;min-height:36px;padding:4px 8px;" />
            <button id="m3-vp-save" class="chip-btn" type="button">حفظ الزاوية</button>
            <button id="m3-vp-tour" class="chip-btn ${tourTimer ? 'active' : ''}" type="button">${tourTimer ? 'إيقاف الجولة' : `تشغيل الجولة (${vps.length})`}</button>
            ${vps.map(v => `<button class="chip-btn m3-vp-jump" data-vp="${esc(v.id)}" type="button">${esc(v.name)} (Z${v.zoneId})</button>`).join('')}
          </div>
          `;
        })() : ''}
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
  const sceneData = Scene3DEngine.buildScene(
    appState.dataset, appState.activeModels3d, appState.equipmentRows,
    appState.selectedZoneId, appState.selectedEqIndex, vis.isolate, vis.explode
  );

  const draw = () => {
    const qTier = QUALITY_TIERS[detectAutoQualityTier()];
    const dpr = Math.min(window.devicePixelRatio || 1, qTier.dprCap);
    const rect = canvas.getBoundingClientRect();
    const w = Math.max(1, Math.round(rect.width)), h = Math.max(1, Math.round(rect.height));
    if (canvas.width !== w * dpr || canvas.height !== h * dpr) {
      canvas.width = w * dpr; canvas.height = h * dpr;
    }
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    const colorOverrides = {};
    if (vis.colorMode === 'RISK') {
      for (const z of appState.dataset.zones) {
        colorOverrides[z.id] = riskColorHex(z.id, appState.dataset.hazards?.[String(z.id)]);
      }
    } else if (vis.colorMode === 'PERMIT') {
      for (const z of appState.dataset.zones) {
        const list = (appState.permits || []).filter(p => p.areaId === z.id);
        const picked = list.find(p => p.status === 'ACTIVE') || list.find(p => p.status === 'APPROVED') || list.find(p => p.status === 'DRAFT') || list[0];
        colorOverrides[z.id] = permitStatusColorHex(picked?.status);
      }
    }
    Scene3DEngine.render3D(ctx, w, h, sceneData, cam, vis, appState.mapImage, appState.measurePoints, appState.hitTargets3D, colorOverrides, appState.eqLayerMap);
    const cmp = document.getElementById('m3-compass');
    const crd = document.getElementById('m3-coords');
    const scl = document.getElementById('m3-scale');
    if (cmp) cmp.style.transform = `rotate(${(cam.th * 180) / Math.PI}deg)`;
    if (crd) crd.textContent = `X ${cam.tx.toFixed(1)} · Z ${cam.tz.toFixed(1)}`;
    const ppm = h / (2 * cam.ds * Math.tan((20 * Math.PI) / 180));
    const mStep = [1, 2, 5, 10, 20, 50, 100, 200, 500].filter(v => v * ppm <= 120).pop() || 1;
    if (scl) scl.textContent = `~${mStep} م`;
    if (vis.measureMode) {
      const mh = document.getElementById('m3-meas-hud');
      if (mh) {
        let dist = 0;
        for (let i = 1; i < appState.measurePoints.length; i++) {
          const a = appState.measurePoints[i - 1], b = appState.measurePoints[i];
          dist += Math.hypot(b[0] - a[0], b[1] - a[1]);
        }
        const calScale = appState.transform ? Math.hypot(appState.transform.p, appState.transform.q) : null;
        const meters = worldUnitsToMeters(dist, calScale);
        const note = calScale ? 'م (معاير)' : 'م (تقديري)';
        mh.textContent = appState.measurePoints.length === 0
          ? 'المس نقاطاً على الأرض لقياس المسافة بالمتر والمساحة'
          : `المسافة: ${meters.toFixed(1)} ${note} (نقاط: ${appState.measurePoints.length})`;
      }
    }
  };

  if (!appState.mapImage.complete) appState.mapImage.addEventListener('load', draw, { once: true });
  if (typeof ResizeObserver !== 'undefined') {
    const obs = new ResizeObserver(() => requestAnimationFrame(draw));
    obs.observe(canvas.parentElement);
    setResizeObserver(obs);
  }
  requestAnimationFrame(draw);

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
  root.querySelectorAll('.m3-cm').forEach(btn => {
    btn.onclick = () => { vis.colorMode = btn.dataset.cm; render3DSection(root); };
  });
  root.querySelectorAll('.m3-lyr').forEach(btn => {
    btn.onclick = () => { vis.disciplineFilter = btn.dataset.lyr; render3DSection(root); };
  });
  const cutTog = root.querySelector('#m3-cut-toggle');
  if (cutTog) cutTog.onclick = () => { vis.sectionPlaneEnabled = !vis.sectionPlaneEnabled; render3DSection(root); };
  const cutSl = root.querySelector('#m3-cut-slider');
  if (cutSl) cutSl.oninput = () => {
    vis.sectionPlaneY = Number(cutSl.value);
    const lbl = root.querySelector('#m3-cut-val');
    if (lbl) lbl.textContent = `${vis.sectionPlaneY.toFixed(1)} م`;
    draw();
  };
  const glbInput = root.querySelector('#m3-glb-file');
  if (glbInput) glbInput.onchange = async e => {
    const file = e.target.files?.[0];
    if (!file) return;
    const buf = await file.arrayBuffer();
    const insp = inspectGlbBuffer(buf, appState.glbMappings);
    if (insp.valid) {
      const comp = [insp.hasDraco ? 'Draco' : '', insp.hasMeshopt ? 'meshopt' : ''].filter(Boolean).join(' ') || 'غير مضغوط';
      showToast(`GLB صالح ✓ | عقد: ${insp.nodeNames.length} | مجسمات: ${insp.meshCount} | مرتبط بـ ${insp.matchedEquipmentIndices.length}/169 معدة | ${comp}`);
    } else {
      showToast(`GLB غير صالح: ${insp.error}`);
    }
  };
  const vpSave = root.querySelector('#m3-vp-save');
  if (vpSave) vpSave.onclick = async () => {
    const zid = appState.selectedZoneId ?? 1;
    const name = root.querySelector('#m3-vp-name')?.value.trim() || `زاوية ${zid}`;
    const vp = { id: `vp_${zid}_${Date.now()}`, zoneId: zid, name, th: cam.th, ph: cam.ph, ds: cam.ds, tx: cam.tx, tz: cam.tz, createdAtMs: Date.now() };
    appState.savedViewpoints = [...(appState.savedViewpoints || []), vp];
    await savePersisted();
    showToast(`تم حفظ نقطة المشاهدة للمنطقة ${zid}`);
    render3DSection(root);
  };
  const vpTour = root.querySelector('#m3-vp-tour');
  if (vpTour) vpTour.onclick = () => {
    if (tourTimer) { clearInterval(tourTimer); tourTimer = null; render3DSection(root); return; }
    const vps = appState.selectedZoneId != null
      ? (appState.savedViewpoints || []).filter(v => v.zoneId === appState.selectedZoneId)
      : (appState.savedViewpoints || []);
    if (vps.length === 0) { showToast('لا توجد نقاط مشاهدة محفوظة للتجول'); return; }
    let idx = 0;
    const step = () => {
      const v = vps[idx % vps.length];
      Object.assign(cam, { th: v.th, ph: v.ph, ds: v.ds, tx: v.tx, tz: v.tz });
      draw();
      showToast(`جولة: ${v.name} (منطقة ${v.zoneId})`);
      idx++;
    };
    step();
    tourTimer = setInterval(step, 2800);
    render3DSection(root);
  };
  root.querySelectorAll('.m3-vp-jump').forEach(btn => {
    btn.onclick = () => {
      const v = (appState.savedViewpoints || []).find(x => x.id === btn.dataset.vp);
      if (v) { Object.assign(cam, { th: v.th, ph: v.ph, ds: v.ds, tx: v.tx, tz: v.tz }); draw(); }
    };
  });
  if (selZone) {
    root.querySelector('#m3-open-map').onclick = () => focusMapZone(selZone.id, selEq ? selEq.index : -1, false);
    root.querySelector('#m3-open-det').onclick = () => openZoneModal(selZone.id, selEq ? selEq.index : null);
  }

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

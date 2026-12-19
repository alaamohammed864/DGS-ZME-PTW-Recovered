// Zone detail modal (with Share deep link #/zone/<id>), inter-zone gallery modal, and form dialogs
import { PlantMath } from '../core/math.js';
import { t } from '../core/i18n.js';
import { clearZoneHash, setZoneHash, shareZoneLink } from '../core/router.js';
import { printZoneReport } from '../core/pdfReport.js';
import { appState, englishOf, esc, relatedInterGalleries, zoneColor } from '../store/state.js';
import { openLightbox } from './lightbox.js';
import { focusMapZone, navigateTo, showToast } from './shell.js';

export function closeDetailModal() {
  const modal = document.getElementById('detail-modal');
  if (modal && !modal.classList.contains('hidden')) {
    modal.classList.add('hidden');
    clearZoneHash(appState.section);
  }
}

export function openZoneModal(zoneId, selectedEqIndex = null) {
  const ds = appState.dataset;
  const z = ds.zones.find(x => x.id === zoneId);
  if (!z) {
    showToast(t('zoneNotFound', { id: zoneId }));
    return;
  }
  setZoneHash(zoneId);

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
      <button id="dm-pdf" class="btn btn-outline btn-sm" type="button" title="تقرير PDF">PDF</button>
      <button id="dm-share" class="btn btn-outline btn-sm" type="button" title="${esc(t('shareZone'))}">${esc(t('shareZone'))}</button>
      <button id="dm-close" class="icon-btn" type="button" aria-label="${esc(t('menuClose'))}">✕</button>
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
  card.querySelector('#dm-close').onclick = closeDetailModal;
  card.querySelector('#dm-pdf').onclick = () => printZoneReport(ds, z, eqs);
  card.querySelector('#dm-share').onclick = async () => {
    const title = `DGS ZME PTW — المنطقة ${z.id} (${z.nameAr})`;
    const res = await shareZoneLink(z.id, title);
    if (res.method === 'clipboard') showToast(t('shareZoneCopied', { url: res.url }));
    else if (!res.ok) showToast(t('shareZoneFailed', { url: res.url }));
  };
  card.querySelector('#dm-3d').onclick = () => {
    closeDetailModal();
    appState.selectedZoneId = zoneId;
    appState.selectedEqIndex = selectedEqIndex;
    navigateTo('m3');
  };
  card.querySelector('#dm-map').onclick = () => {
    closeDetailModal();
    focusMapZone(zoneId, selectedEqIndex ?? -1, false);
  };
  const allBtn = card.querySelector('#dm-all-photos');
  if (allBtn) allBtn.onclick = () => openLightbox(String(zoneId), 0);
  card.querySelectorAll('.dm-photo').forEach(b => {
    b.onclick = () => openLightbox(b.dataset.album, Number(b.dataset.idx));
  });
  card.querySelectorAll('.dm-eq-map').forEach(b => {
    b.onclick = () => {
      closeDetailModal();
      focusMapZone(zoneId, Number(b.dataset.eq), false);
    };
  });
}

export function openInterZoneModal(key) {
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

export function openFormModal(html, onBind) {
  const modal = document.getElementById('form-modal');
  const card = document.getElementById('form-modal-card');
  card.innerHTML = html;
  modal.classList.remove('hidden');
  onBind(card, () => modal.classList.add('hidden'));
}

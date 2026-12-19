// Area Guide feature with inter-area galleries and photo strips (Item 9)
import { PlantMath } from '../core/math.js';
import { appState, esc, relatedInterGalleries, zoneColor } from '../store/state.js';
import { openLightbox } from '../ui/lightbox.js';
import { openInterZoneModal, openZoneModal } from '../ui/modals.js';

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

export function renderGuideSection(root) {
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

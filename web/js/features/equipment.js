// Equipment Search feature (Item 9)
import { appState, esc } from '../store/state.js';
import { openZoneModal } from '../ui/modals.js';
import { focusMapZone } from '../ui/shell.js';

export function renderEquipmentSection(root) {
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

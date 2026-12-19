// Checklists feature persisted in IndexedDB (Item 9 & Item 10)
import { appState, esc, savePersisted, zoneColor } from '../store/state.js';
import { openZoneModal } from '../ui/modals.js';

export function renderChecklistsSection(root) {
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

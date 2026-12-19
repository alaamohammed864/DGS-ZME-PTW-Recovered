// Dynamic permit-type & zone-category checklists persisted in IndexedDB (Items 9, 10, 32)
import { appState, esc, savePersisted, zoneColor } from '../store/state.js';
import { checklistForType, PERMIT_TYPES } from '../core/safetyEngine.js';
import { openZoneModal } from '../ui/modals.js';

let selectedPermitType = 'HOT_WORK';

export function renderChecklistsSection(root) {
  const ds = appState.dataset;
  const dynamicItems = checklistForType(selectedPermitType);

  root.innerHTML = `
    <div class="scroll-page">
      <div class="page-inner">
        <div class="card" style="background:var(--surface-tint);">
          <div class="card-title" style="margin-bottom:8px;">قوائم التحقق الديناميكية حسب نوع التصريح</div>
          <div class="chip-row" style="margin-bottom:8px;">
            ${PERMIT_TYPES.map(pt => `<button class="chip-btn ck-pt ${selectedPermitType === pt.code ? 'active' : ''}" data-pt="${pt.code}" type="button">${esc(pt.labelAr)}</button>`).join('')}
          </div>
          ${dynamicItems.map(it => {
            const key = `ptw_${it.key}`;
            return `
              <label class="check-row">
                <input class="ck-box" data-k="${key}" type="checkbox" ${appState.checkedItems.has(key) ? 'checked' : ''} />
                <span>${esc(it.textAr)}<br/><small style="color:var(--muted);">${esc(it.textEn)}</small></span>
              </label>
            `;
          }).join('')}
        </div>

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
  root.querySelectorAll('.ck-pt').forEach(b => b.onclick = () => {
    selectedPermitType = b.dataset.pt;
    renderChecklistsSection(root);
  });
  root.querySelectorAll('.ck-z').forEach(b => b.onclick = () => openZoneModal(Number(b.dataset.z)));
  root.querySelectorAll('.ck-box').forEach(cb => cb.onchange = () => {
    if (cb.checked) appState.checkedItems.add(cb.dataset.k);
    else appState.checkedItems.delete(cb.dataset.k);
    savePersisted();
  });
}

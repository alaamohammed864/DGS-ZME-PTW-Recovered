// Engineering Model Audit feature (Item 9)
import { appState, esc } from '../store/state.js';
import { openZoneModal } from '../ui/modals.js';

export function renderAuditSection(root) {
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

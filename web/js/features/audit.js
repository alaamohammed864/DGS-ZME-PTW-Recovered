// Engineering Model Audit & Diagnostics feature (Item 9 & Item 48)
import { appState, esc } from '../store/state.js';
import { diagnostics, downloadDiagnosticsFile } from '../core/diagnostics.js';
import { openZoneModal } from '../ui/modals.js';
import { showToast } from '../ui/shell.js';

export function renderAuditSection(root) {
  const a = appState.auditSummary;
  const lastCrash = diagnostics.getLastCrash();
  const entries = diagnostics.getEntries();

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
        <details class="card" ${lastCrash ? 'open' : ''}>
          <summary>سجل التشخيص والأعطال (${entries.length}) <span>▾</span></summary>
          ${lastCrash ? `
            <div style="margin:8px 0;padding:10px;border-radius:8px;background:rgba(220,38,38,0.12);border:1px solid rgba(220,38,38,0.35);">
              <div style="font-weight:700;font-size:12px;color:var(--danger);">آخر عطل مسجّل (${esc(lastCrash.timestampUtc)})</div>
              <div class="mono" style="font-size:11px;word-break:break-word;">${esc(lastCrash.type)}: ${esc(lastCrash.message)}</div>
            </div>
          ` : ''}
          <div style="display:flex;flex-wrap:wrap;gap:8px;margin:8px 0;">
            <button id="diag-export-json" class="btn primary" type="button">تصدير JSON</button>
            <button id="diag-export-txt" class="btn" type="button">تصدير TXT</button>
            <button id="diag-copy-btn" class="btn" type="button">نسخ التقرير</button>
            <button id="diag-clear-btn" class="btn" type="button">مسح السجل</button>
          </div>
          ${entries.length === 0
            ? '<div class="card-sub">لا توجد أحداث مسجّلة.</div>'
            : `<div class="mono" style="font-size:11px;max-height:220px;overflow:auto;white-space:pre-wrap;line-height:1.45;">${entries.slice().reverse().slice(0, 60).map(e => esc(`[${e.ts}] [${e.level}/${e.tag}] ${e.msg}`)).join('\n')}</div>`}
        </details>
      </div>
    </div>
  `;
  root.querySelectorAll('.au-z').forEach(r => r.onclick = () => openZoneModal(Number(r.dataset.z)));
  root.querySelector('#diag-export-json')?.addEventListener('click', () => {
    downloadDiagnosticsFile('json');
    showToast('تم تنزيل تقرير التشخيص (JSON)');
  });
  root.querySelector('#diag-export-txt')?.addEventListener('click', () => {
    downloadDiagnosticsFile('txt');
    showToast('تم تنزيل تقرير التشخيص (TXT)');
  });
  root.querySelector('#diag-copy-btn')?.addEventListener('click', async () => {
    try {
      await navigator.clipboard.writeText(diagnostics.buildTextReport());
      showToast('تم نسخ تقرير التشخيص');
    } catch (_) {
      showToast('تعذّر النسخ — استخدم زر التصدير');
    }
  });
  root.querySelector('#diag-clear-btn')?.addEventListener('click', () => {
    diagnostics.clear();
    renderAuditSection(root);
    showToast('تم مسح سجل التشخيص');
  });
}

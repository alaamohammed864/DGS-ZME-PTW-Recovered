// Scannable offline QR codes grid & printable signage sheet for Web (Phase د: Item 34)
import { appState, esc } from '../store/state.js';
import { qrToSvg } from '../core/qrEncoder.js';
import { printQrSignageSheet } from '../core/pdfReport.js';
import { openZoneModal } from '../ui/modals.js';

let qrMode = 'zones';

export function renderQrSection(root) {
  const ds = appState.dataset;
  const activeEq = appState.equipmentRows.filter(r => !r.isDeleted).slice(0, 60);

  root.innerHTML = `
    <div class="scroll-page">
      <div class="page-inner">
        <div class="card" style="display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap;">
          <div>
            <div class="card-title">رموز QR والطباعة الميدانية</div>
            <div class="card-sub">امسح الرمز لفتح بطاقة المنطقة مباشرة (#/zone/&lt;id&gt;).</div>
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap;">
            <button id="qr-mode-z" class="chip-btn ${qrMode === 'zones' ? 'active' : ''}" type="button">المناطق (${ds.zones.length})</button>
            <button id="qr-mode-e" class="chip-btn ${qrMode === 'eq' ? 'active' : ''}" type="button">المعدات (${activeEq.length})</button>
            <button id="qr-print-btn" class="btn" type="button">طباعة اللوحات (PDF)</button>
          </div>
        </div>
        <div style="display:grid;grid-template-columns:repeat(auto-fill,minmax(170px,1fr));gap:10px;">
          ${qrMode === 'zones'
            ? ds.zones.map(z => {
                const payload = `${location.origin}${location.pathname}#/zone/${z.id}`;
                return `
                  <div class="card qr-open" data-z="${z.id}" style="text-align:center;cursor:pointer;">
                    <div>${qrToSvg(payload, 128)}</div>
                    <div style="font-weight:800;margin-top:6px;">المنطقة ${esc(z.id)}</div>
                    <div class="card-sub" style="font-size:11px;">${esc(z.nameAr)}</div>
                  </div>
                `;
              }).join('')
            : activeEq.map(eq => {
                const payload = `${location.origin}${location.pathname}#/zone/${eq.areaId}`;
                return `
                  <div class="card qr-open" data-z="${eq.areaId}" style="text-align:center;cursor:pointer;">
                    <div>${qrToSvg(payload, 118)}</div>
                    <div class="mono" style="font-weight:700;font-size:12px;margin-top:6px;">${esc(eq.tag.slice(0, 18))}</div>
                    <div class="card-sub" style="font-size:11px;">POS ${esc(eq.pos)} · منطقة ${esc(eq.areaId)}</div>
                  </div>
                `;
              }).join('')}
        </div>
      </div>
    </div>
  `;

  root.querySelector('#qr-mode-z').onclick = () => { qrMode = 'zones'; renderQrSection(root); };
  root.querySelector('#qr-mode-e').onclick = () => { qrMode = 'eq'; renderQrSection(root); };
  root.querySelector('#qr-print-btn').onclick = () => printQrSignageSheet(ds.zones);
  root.querySelectorAll('.qr-open').forEach(el => {
    el.onclick = () => openZoneModal(Number(el.dataset.z));
  });
}

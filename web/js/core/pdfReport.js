// Printable A4 HTML/PDF report builder (XSS-safe: all dynamic values escaped)
// Uses browser Print / Save-as-PDF dialog with zero external CDN dependencies.
import { esc } from '../store/state.js';
import { checklistForType, permitStatusInfo, permitTypeInfo } from './safetyEngine.js';
import { qrToSvg } from './qrEncoder.js';

function openPrintWindow(title, bodyHtml, landscape = false) {
  const win = window.open('', '_blank', 'width=960,height=780');
  if (!win) return false;
  const pageRule = landscape ? '@page { size: A4 landscape; margin: 12mm; }' : '@page { size: A4 portrait; margin: 12mm; }';
  win.document.write(`<!doctype html>
<html lang="ar" dir="rtl">
<head>
  <meta charset="utf-8" />
  <title>${esc(title)}</title>
  <style>
    ${pageRule}
    body { font-family: system-ui, -apple-system, 'Segoe UI', Tahoma, sans-serif; color:#0f172a; margin:0; padding:16px; }
    .header { background:#0c1729; color:#fff; padding:14px 18px; border-bottom:4px solid #ea580c; border-radius:8px 8px 0 0; display:flex; align-items:center; justify-content:space-between; gap:12px; }
    .brand { display:flex; align-items:center; gap:12px; }
    .logo { width:40px; height:40px; border-radius:8px; background:#ea580c; color:#fff; font-weight:800; display:flex; align-items:center; justify-content:center; font-size:12px; }
    .sub { color:#cbd5e1; font-size:12px; margin-top:2px; }
    .card { border:1px solid #cbd5e1; border-radius:8px; padding:12px; margin-top:12px; break-inside:avoid; }
    table { width:100%; border-collapse:collapse; margin-top:8px; font-size:12px; }
    th, td { border:1px solid #cbd5e1; padding:6px 8px; text-align:start; }
    th { background:#f1f5f9; }
    .mono { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
    .warn { color:#b91c1c; background:#fee2e2; border:1px solid #ef4444; border-radius:6px; padding:8px; margin-top:8px; }
    .sig-row { display:grid; grid-template-columns:1fr 1fr; gap:16px; margin-top:10px; }
    .sig-box { border:1px solid #94a3b8; border-radius:6px; padding:8px; min-height:92px; }
    .sig-box img { max-width:100%; max-height:70px; display:block; margin:4px auto; }
    .qr-grid { display:grid; grid-template-columns:repeat(2, 1fr); gap:14px; margin-top:12px; }
    .qr-card { border:1.5px solid #cbd5e1; border-radius:10px; padding:14px; text-align:center; break-inside:avoid; }
    .cert { border:4px solid #d97706; border-radius:16px; padding:32px; text-align:center; }
    .print-bar { margin-bottom:12px; text-align:center; }
    @media print { .print-bar { display:none; } body { padding:0; } }
  </style>
</head>
<body>
  <div class="print-bar">
    <button onclick="window.print()" style="padding:10px 22px;font-size:14px;font-weight:700;cursor:pointer;">طباعة / حفظ كـ PDF</button>
  </div>
  ${bodyHtml}
</body>
</html>`);
  win.document.close();
  return true;
}

export function printZoneReport(dataset, zone, eqList) {
  const hashUrl = `${location.origin}${location.pathname}#/zone/${zone.id}`;
  const checklist = dataset.checklists[zone.type] || [];
  const hazard = dataset.hazards?.[String(zone.id)] || '';
  const body = `
    <div class="header">
      <div class="brand">
        <div class="logo">PTW</div>
        <div>
          <div style="font-size:18px;font-weight:800;">تقرير المنطقة ${esc(zone.id)} — ${esc(zone.nameAr)}</div>
          <div class="sub">DGS ZME PTW · ${esc(new Date().toLocaleString())}</div>
        </div>
      </div>
      <div>${qrToSvg(hashUrl, 74)}</div>
    </div>
    ${hazard ? `<div class="warn"><strong>تحذير خطر:</strong> ${esc(hazard)}</div>` : ''}
    <div class="card">
      <strong>قائمة التحقق الأساسية (${esc(zone.type.toUpperCase())})</strong>
      <ul>${checklist.map(c => `<li>☐ ${esc(c)}</li>`).join('')}</ul>
    </div>
    <div class="card">
      <strong>المعدات المسجلة (${eqList.length})</strong>
      <table>
        <thead><tr><th>POS</th><th>Tag</th><th>Description</th></tr></thead>
        <tbody>${eqList.slice(0, 40).map(e => `<tr><td class="mono">${esc(e.pos)}</td><td class="mono">${esc(e.tag)}</td><td>${esc(e.desc)}</td></tr>`).join('')}</tbody>
      </table>
    </div>
  `;
  return openPrintWindow(`Zone ${zone.id} Report`, body, false);
}

export function printPermitReport(permit, gasTests = [], simops = [], jsa = null) {
  const tInfo = permitTypeInfo(permit.type);
  const sInfo = permitStatusInfo(permit.status);
  const checked = new Set(permit.checkedKeys || []);
  const ckRows = checklistForType(permit.type).map(i =>
    `<tr><td>${checked.has(i.key) ? '☑' : '☐'}</td><td>${esc(i.textAr)}</td><td>${esc(i.textEn)}</td></tr>`
  ).join('');
  const hashUrl = `${location.origin}${location.pathname}#/zone/${permit.areaId}`;
  const body = `
    <div class="header">
      <div class="brand">
        <div class="logo">PTW</div>
        <div>
          <div style="font-size:18px;font-weight:800;">تصريح عمل ${esc(permit.permitNo)} — ${esc(permit.title)}</div>
          <div class="sub">${esc(tInfo.labelAr)} · الحالة: ${esc(sInfo.labelAr)} · المنطقة ${esc(permit.areaId)} · المدة: ${esc(permit.durationHours)} ساعة</div>
        </div>
      </div>
      <div>${qrToSvg(hashUrl, 72)}</div>
    </div>
    <div class="card">
      <strong>البيانات الأساسية</strong>
      <p>المنفّذ: ${esc(permit.contractor || '-')} | المصدر: ${esc(permit.source || '-')} | الموقّع: ${esc(permit.signedBy || '-')}</p>
      ${permit.notes ? `<p>ملاحظات: ${esc(permit.notes)}</p>` : ''}
    </div>
    ${simops.length ? `<div class="warn"><strong>تعارضات SIMOPS (${simops.length}):</strong><ul>${simops.map(s => `<li>[${esc(s.severity)}] ${esc(s.permitANo)} ↔ ${esc(s.permitBNo)}: ${esc(s.reasonAr)}</li>`).join('')}</ul></div>` : ''}
    <div class="card">
      <strong>قائمة التحقق الديناميكية (${esc(tInfo.labelAr)})</strong>
      <table><thead><tr><th>✓</th><th>البند</th><th>Item</th></tr></thead><tbody>${ckRows}</tbody></table>
    </div>
    <div class="card">
      <strong>سجل اختبار الغاز (${gasTests.length})</strong>
      ${gasTests.length ? `<table><thead><tr><th>O2%</th><th>LEL%</th><th>H2S ppm</th><th>CO ppm</th><th>الحالة</th></tr></thead><tbody>${gasTests.slice(0, 8).map(g => `<tr><td class="mono">${esc(g.o2Percent)}</td><td class="mono">${esc(g.lelPercent)}</td><td class="mono">${esc(g.h2sPpm)}</td><td class="mono">${esc(g.coPpm)}</td><td>${esc(g.level)}</td></tr>`).join('')}</tbody></table>` : '<p>لا توجد قراءات مسجلة.</p>'}
    </div>
    <div class="card">
      <strong>التوقيعات</strong>
      <div class="sig-row">
        <div class="sig-box"><div>المعدّ: ${esc(jsa?.preparerName || permit.contractor || '-')}</div>${jsa?.signatureDataUrl ? `<img src="${esc(jsa.signatureDataUrl)}" alt="Signature" />` : ''}</div>
        <div class="sig-box"><div>المشرف: ${esc(jsa?.supervisorName || permit.signedBy || '-')}</div>${jsa?.supervisorSignatureDataUrl ? `<img src="${esc(jsa.supervisorSignatureDataUrl)}" alt="Signature" />` : ''}</div>
      </div>
    </div>
  `;
  return openPrintWindow(`Permit ${permit.permitNo}`, body, false);
}

export function printQrSignageSheet(zones) {
  const cards = zones.map(z => {
    const payload = `${location.origin}${location.pathname}#/zone/${z.id}`;
    return `
      <div class="qr-card">
        <div>${qrToSvg(payload, 140)}</div>
        <div style="font-size:16px;font-weight:800;margin-top:8px;">المنطقة ${esc(z.id)} / Zone ${esc(z.id)}</div>
        <div style="font-size:12px;color:#334155;margin-top:4px;">${esc(z.nameAr)}</div>
        <div class="mono" style="font-size:10px;color:#64748b;margin-top:4px;">#/zone/${esc(z.id)}</div>
      </div>
    `;
  }).join('');
  return openPrintWindow('DGS ZME QR Signage Sheet', `<div class="header"><div class="brand"><div class="logo">PTW</div><div><div style="font-size:18px;font-weight:800;">لوحات رموز QR للمناطق</div><div class="sub">DGS ZME PTW · امسح الرمز لفتح تفاصيل المنطقة</div></div></div></div><div class="qr-grid">${cards}</div>`, false);
}

export function printCertificate(attempt) {
  const body = `
    <div class="cert">
      <div style="color:#ea580c;font-weight:800;letter-spacing:1px;">DGS ZME PTW SAFETY TRAINING</div>
      <h1 style="margin:12px 0 4px;">شهادة إتمام التدريب</h1>
      <div style="color:#475569;margin-bottom:24px;">CERTIFICATE OF COMPLETION</div>
      <div style="font-size:28px;font-weight:800;margin:16px 0;">${esc(attempt.traineeName)}</div>
      <p style="font-size:15px;">اجتاز بنجاح اختبار السلامة وتصاريح العمل للمستوى: <strong>${esc(attempt.level)}</strong></p>
      <div style="font-size:24px;font-weight:800;color:#16a34a;margin:14px 0;">${esc(attempt.score)} / ${esc(attempt.total)} (${esc(attempt.percent)}%)</div>
      <div class="mono" style="margin-top:16px;color:#334155;">ID: ${esc(attempt.certificateId)} · ${esc(new Date(attempt.timestampMs).toLocaleDateString())}</div>
      <div style="margin-top:18px;">${qrToSvg(`PTW-CERT:${attempt.certificateId}`, 92)}</div>
    </div>
  `;
  return openPrintWindow(`Certificate ${attempt.certificateId}`, body, true);
}

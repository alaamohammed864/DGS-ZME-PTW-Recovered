// Permits, SIMOPS matrix, Dynamic Checklists, Gas Test Log & JSA Signature feature (Phase د: Items 30, 31, 32, 33, 36, 37)
import { appState, esc, savePersisted } from '../store/state.js';
import {
  checklistForType, evaluateGasReading, evaluateSimops, isChecklistComplete,
  nextPermitStatus, PERMIT_TYPES, permitStatusInfo, permitTypeInfo
} from '../core/safetyEngine.js';
import { printPermitReport } from '../core/pdfReport.js';
import { showToast } from '../ui/shell.js';

let activeTab = 'permits';
let expandedPermitId = null;
let draftJsaSteps = [];

function wireSignatureCanvas(canvas, initialDataUrl) {
  const ctx = canvas.getContext('2d');
  ctx.fillStyle = '#FFFFFF';
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  if (initialDataUrl) {
    const img = new Image();
    img.onload = () => ctx.drawImage(img, 0, 0);
    img.src = initialDataUrl;
  }
  let drawing = false;
  let hasInk = Boolean(initialDataUrl);
  const pos = e => {
    const r = canvas.getBoundingClientRect();
    const pt = e.touches ? e.touches[0] : e;
    return {
      x: ((pt.clientX - r.left) / r.width) * canvas.width,
      y: ((pt.clientY - r.top) / r.height) * canvas.height
    };
  };
  const start = e => {
    e.preventDefault();
    drawing = true;
    hasInk = true;
    const p = pos(e);
    ctx.beginPath();
    ctx.moveTo(p.x, p.y);
    ctx.strokeStyle = '#0f172a';
    ctx.lineWidth = 2.4;
    ctx.lineCap = 'round';
  };
  const move = e => {
    if (!drawing) return;
    e.preventDefault();
    const p = pos(e);
    ctx.lineTo(p.x, p.y);
    ctx.stroke();
  };
  const end = () => { drawing = false; };
  canvas.addEventListener('mousedown', start);
  canvas.addEventListener('mousemove', move);
  window.addEventListener('mouseup', end);
  canvas.addEventListener('touchstart', start, { passive: false });
  canvas.addEventListener('touchmove', move, { passive: false });
  canvas.addEventListener('touchend', end);

  return {
    clear() {
      ctx.fillStyle = '#FFFFFF';
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      hasInk = false;
    },
    toDataUrl() {
      return hasInk ? canvas.toDataURL('image/png') : '';
    }
  };
}

export function renderPermitsSection(root) {
  const ds = appState.dataset;
  const conflicts = evaluateSimops(appState.permits, ds.nn || {});
  const critCount = conflicts.filter(c => c.severity === 'CRITICAL').length;

  root.innerHTML = `
    <div class="scroll-page">
      <div class="page-inner">
        <div class="chip-row" style="margin-bottom:10px;">
          <button class="chip-btn ptw-tab ${activeTab === 'permits' ? 'active' : ''}" data-t="permits" type="button">التصاريح (${appState.permits.length})</button>
          <button class="chip-btn ptw-tab ${activeTab === 'simops' ? 'active' : ''}" data-t="simops" type="button">SIMOPS (${conflicts.length})</button>
          <button class="chip-btn ptw-tab ${activeTab === 'gas' ? 'active' : ''}" data-t="gas" type="button">سجل الغاز (${appState.gasTests.length})</button>
          <button class="chip-btn ptw-tab ${activeTab === 'jsa' ? 'active' : ''}" data-t="jsa" type="button">JSA (${appState.jsaRecords.length})</button>
        </div>

        ${critCount > 0 ? `<div class="card" style="background:var(--danger-soft);border-color:var(--danger);color:var(--danger);font-weight:700;">⚠️ تنبيه SIMOPS: يوجد ${critCount} تعارض حرج بين التصاريح المعتمدة/النشطة</div>` : ''}

        <div id="ptw-tab-body"></div>
      </div>
    </div>
  `;

  root.querySelectorAll('.ptw-tab').forEach(btn => {
    btn.onclick = () => { activeTab = btn.dataset.t; renderPermitsSection(root); };
  });

  const body = root.querySelector('#ptw-tab-body');
  if (activeTab === 'permits') renderPermitsTab(body, root, conflicts);
  else if (activeTab === 'simops') renderSimopsTab(body, conflicts);
  else if (activeTab === 'gas') renderGasTab(body, root);
  else renderJsaTab(body, root);
}

function renderPermitsTab(container, root, conflicts) {
  const ds = appState.dataset;
  container.innerHTML = `
    <div class="card">
      <div class="card-title" style="margin-bottom:8px;">إنشاء تصريح عمل جديد (PTW)</div>
      <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(160px,1fr));gap:8px;">
        <select id="ptw-type" class="input">${PERMIT_TYPES.map(t => `<option value="${t.code}">${esc(t.labelAr)} — ${esc(t.labelEn)}</option>`).join('')}</select>
        <input id="ptw-area" class="input" type="number" min="1" max="29" value="17" placeholder="المنطقة 1-29" />
        <input id="ptw-title" class="input" type="text" placeholder="عنوان العمل / الوصف" />
        <input id="ptw-contractor" class="input" type="text" placeholder="المنفّذ / المقاول" />
        <input id="ptw-source" class="input" type="text" placeholder="المصدر / رقم الطلب" />
        <input id="ptw-dur" class="input" type="number" min="1" max="24" value="8" placeholder="المدة (ساعات)" />
      </div>
      <button id="ptw-create-btn" class="btn" style="margin-top:8px;" type="button">+ حفظ التصريح كمسودة</button>
    </div>
    ${appState.permits.length === 0 ? `<div class="card" style="text-align:center;color:var(--muted);">لا توجد تصاريح مسجلة بعد. أنشئ أول تصريح أعلاه.</div>` : ''}
    ${appState.permits.map(p => {
      const ti = permitTypeInfo(p.type);
      const si = permitStatusInfo(p.status);
      const ck = checklistForType(p.type);
      const checked = new Set(p.checkedKeys || []);
      const done = ck.filter(i => checked.has(i.key)).length;
      const nxt = nextPermitStatus(p.status);
      const z = ds.zones.find(x => x.id === Number(p.areaId));
      const isExp = expandedPermitId === p.id;
      return `
        <div class="card">
          <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
            <div style="display:flex;gap:6px;align-items:center;">
              <span class="badge" style="background:${ti.color}22;color:${ti.color};">${esc(ti.labelAr)}</span>
              <span class="badge" style="background:${si.color}22;color:${si.color};">${esc(si.labelAr)}</span>
            </div>
            <b class="mono">${esc(p.permitNo)}</b>
          </div>
          <div class="card-title" style="margin-top:6px;">${esc(p.title)}</div>
          <div class="card-sub">المنطقة ${esc(p.areaId)} (${esc(z?.nameAr || '')}) · ${esc(p.durationHours)} ساعة · المنفّذ: ${esc(p.contractor || '-')}</div>
          <div style="font-size:12px;margin:6px 0;">قائمة التحقق (${esc(ti.labelAr)}): <b>${done}/${ck.length}</b></div>
          <div style="display:flex;gap:6px;flex-wrap:wrap;">
            <button class="btn btn-outline ptw-exp" data-id="${p.id}" type="button">${isExp ? 'إخفاء القائمة' : 'قائمة التحقق'}</button>
            ${nxt ? `<button class="btn ptw-next" data-id="${p.id}" data-st="${nxt}" type="button">${nxt === 'APPROVED' ? 'اعتماد' : nxt === 'ACTIVE' ? 'تفعيل' : 'إغلاق'}</button>` : ''}
            <button class="btn btn-outline ptw-pdf" data-id="${p.id}" type="button">تقرير PDF</button>
            <button class="btn btn-outline ptw-del" data-id="${p.id}" style="color:var(--danger);" type="button">حذف</button>
          </div>
          ${isExp ? `<div style="margin-top:8px;border-top:1px solid var(--border);padding-top:8px;">
            ${ck.map(i => `<label class="check-row"><input class="ptw-ck" data-pid="${p.id}" data-k="${i.key}" type="checkbox" ${checked.has(i.key) ? 'checked' : ''} /><span>${esc(i.textAr)}</span></label>`).join('')}
          </div>` : ''}
        </div>
      `;
    }).join('')}
  `;

  container.querySelector('#ptw-create-btn').onclick = () => {
    const type = container.querySelector('#ptw-type').value;
    const areaId = Math.max(1, Math.min(29, Number(container.querySelector('#ptw-area').value) || 1));
    const title = container.querySelector('#ptw-title').value.trim() || `${permitTypeInfo(type).labelAr} — منطقة ${areaId}`;
    const contractor = container.querySelector('#ptw-contractor').value.trim();
    const source = container.querySelector('#ptw-source').value.trim();
    const durationHours = Math.max(1, Math.min(24, Number(container.querySelector('#ptw-dur').value) || 8));
    const seq = appState.permits.length + 1;
    const permitNo = `PTW-${String(areaId).padStart(2, '0')}-${String(seq).padStart(3, '0')}`;
    const now = Date.now();
    appState.permits.unshift({
      id: `p_${now}_${seq}`,
      permitNo, type, areaId, title, contractor, source, durationHours,
      status: 'DRAFT', checkedKeys: [], signedBy: '', createdAtMs: now, updatedAtMs: now, notes: ''
    });
    savePersisted();
    showToast(`تم إنشاء التصريح ${permitNo}`);
    renderPermitsSection(root);
  };

  container.querySelectorAll('.ptw-exp').forEach(b => b.onclick = () => {
    expandedPermitId = expandedPermitId === b.dataset.id ? null : b.dataset.id;
    renderPermitsSection(root);
  });
  container.querySelectorAll('.ptw-ck').forEach(cb => cb.onchange = () => {
    const p = appState.permits.find(x => x.id === cb.dataset.pid);
    if (!p) return;
    const set = new Set(p.checkedKeys || []);
    if (cb.checked) set.add(cb.dataset.k); else set.delete(cb.dataset.k);
    p.checkedKeys = Array.from(set);
    p.updatedAtMs = Date.now();
    savePersisted();
    renderPermitsSection(root);
  });
  container.querySelectorAll('.ptw-next').forEach(b => b.onclick = () => {
    const p = appState.permits.find(x => x.id === b.dataset.id);
    if (!p) return;
    const st = b.dataset.st;
    if (st === 'ACTIVE' && !isChecklistComplete(p)) {
      showToast('يجب إكمال جميع بنود قائمة التحقق قبل التفعيل');
      return;
    }
    p.status = st;
    p.updatedAtMs = Date.now();
    savePersisted();
    showToast(`تم تحديث ${p.permitNo} ← ${permitStatusInfo(st).labelAr}`);
    renderPermitsSection(root);
  });
  container.querySelectorAll('.ptw-del').forEach(b => b.onclick = () => {
    appState.permits = appState.permits.filter(x => x.id !== b.dataset.id);
    savePersisted();
    renderPermitsSection(root);
  });
  container.querySelectorAll('.ptw-pdf').forEach(b => b.onclick = () => {
    const p = appState.permits.find(x => x.id === b.dataset.id);
    if (!p) return;
    const relGas = appState.gasTests.filter(g => Number(g.areaId) === Number(p.areaId) || g.permitNo === p.permitNo);
    const relSimops = conflicts.filter(c => c.permitAId === p.id || c.permitBId === p.id);
    const relJsa = appState.jsaRecords.find(j => j.permitNo === p.permitNo || Number(j.areaId) === Number(p.areaId));
    printPermitReport(p, relGas, relSimops, relJsa || null);
  });
}

function renderSimopsTab(container, conflicts) {
  const live = appState.permits.filter(p => p.status === 'APPROVED' || p.status === 'ACTIVE');
  container.innerHTML = `
    <div class="card" style="background:var(--surface-tint);">
      <div class="card-title">مصفوفة تعارض الأعمال المتزامنة (SIMOPS)</div>
      <div class="card-sub">تفحص تلقائياً التصاريح المعتمدة والنشطة (${live.length}) وفق علاقات التجاور (nn) الفعلية في plant_data.json.</div>
    </div>
    ${conflicts.length === 0 ? `<div class="card">✓ لا توجد تعارضات SIMOPS حالياً.</div>` : conflicts.map(c => `
      <div class="card" style="border-color:${c.severity === 'CRITICAL' ? 'var(--danger)' : '#d97706'};background:${c.severity === 'CRITICAL' ? 'var(--danger-soft)' : '#fef3c722'};">
        <div style="font-weight:800;color:${c.severity === 'CRITICAL' ? 'var(--danger)' : '#b45309'};">${esc(c.severity === 'CRITICAL' ? 'تعارض حرج / CRITICAL' : 'تحذير تداخل / WARNING')}</div>
        <div class="mono" style="font-size:12px;margin:4px 0;">${esc(c.permitANo)} (منطقة ${esc(c.areaA)}) ↔ ${esc(c.permitBNo)} (منطقة ${esc(c.areaB)})</div>
        <div>${esc(c.reasonAr)}</div>
        <div class="card-sub">${esc(c.reasonEn)}</div>
      </div>
    `).join('')}
  `;
}

function renderGasTab(container, root) {
  container.innerHTML = `
    <div class="card">
      <div class="card-title" style="margin-bottom:6px;">تسجيل اختبار غاز جديد</div>
      <div class="card-sub" style="margin-bottom:8px;">الحدود: O2 (19.5–23.5%) · LEL (&lt;5% آمن، ≥10% خطر) · H2S (&lt;5 ppm، ≥10 خطر) · CO (&lt;25 ppm)</div>
      <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(120px,1fr));gap:8px;">
        <input id="g-area" class="input" type="number" min="1" max="29" value="17" placeholder="المنطقة" />
        <input id="g-pno" class="input" type="text" placeholder="رقم التصريح" />
        <input id="g-o2" class="input" type="number" step="0.1" value="20.9" placeholder="O2 %" />
        <input id="g-lel" class="input" type="number" step="0.5" value="0" placeholder="LEL %" />
        <input id="g-h2s" class="input" type="number" step="0.5" value="0" placeholder="H2S ppm" />
        <input id="g-co" class="input" type="number" step="1" value="0" placeholder="CO ppm" />
        <input id="g-tester" class="input" type="text" placeholder="اسم الفاحص" />
        <input id="g-dev" class="input" type="text" placeholder="رقم الجهاز" />
      </div>
      <button id="g-save-btn" class="btn" style="margin-top:8px;" type="button">حفظ قراءة الغاز</button>
    </div>
    ${appState.gasTests.map(g => {
      const col = g.level === 'DANGER' ? 'var(--danger)' : g.level === 'WARNING' ? '#d97706' : 'var(--ok)';
      return `
        <div class="card" style="border-color:${col};">
          <div style="display:flex;justify-content:space-between;align-items:center;">
            <strong style="color:${col};">المنطقة ${esc(g.areaId)} · ${esc(g.level)}</strong>
            <button class="btn btn-outline g-del" data-id="${g.id}" type="button">حذف</button>
          </div>
          <div class="mono" style="margin:6px 0;">O2: ${esc(g.o2Percent)}% | LEL: ${esc(g.lelPercent)}% | H2S: ${esc(g.h2sPpm)} ppm | CO: ${esc(g.coPpm)} ppm</div>
          <div class="card-sub">${esc(new Date(g.timestampMs).toLocaleString())} · ${esc(g.testerName || '-')} · ${esc(g.deviceId || '-')}</div>
          ${(g.alerts || []).length ? `<div style="color:${col};font-size:12px;margin-top:4px;">${esc(g.alerts.join(' · '))}</div>` : ''}
        </div>
      `;
    }).join('')}
  `;

  container.querySelector('#g-save-btn').onclick = () => {
    const areaId = Math.max(1, Math.min(29, Number(container.querySelector('#g-area').value) || 1));
    const o2 = Number(container.querySelector('#g-o2').value);
    const lel = Number(container.querySelector('#g-lel').value);
    const h2s = Number(container.querySelector('#g-h2s').value);
    const co = Number(container.querySelector('#g-co').value);
    const ev = evaluateGasReading(o2, lel, h2s, co);
    appState.gasTests.unshift({
      id: `g_${Date.now()}`,
      areaId,
      permitNo: container.querySelector('#g-pno').value.trim(),
      o2Percent: o2, lelPercent: lel, h2sPpm: h2s, coPpm: co,
      testerName: container.querySelector('#g-tester').value.trim(),
      deviceId: container.querySelector('#g-dev').value.trim(),
      timestampMs: Date.now(),
      level: ev.level,
      alerts: ev.alertsAr
    });
    savePersisted();
    showToast(ev.level === 'SAFE' ? '✓ قراءة غاز آمنة' : `⚠️ ${ev.alertsAr.join(' · ')}`);
    renderPermitsSection(root);
  };
  container.querySelectorAll('.g-del').forEach(b => b.onclick = () => {
    appState.gasTests = appState.gasTests.filter(x => x.id !== b.dataset.id);
    savePersisted();
    renderPermitsSection(root);
  });
}

function renderJsaTab(container, root) {
  container.innerHTML = `
    <div class="card">
      <div class="card-title" style="margin-bottom:8px;">نموذج تحليل المخاطر الوظيفي (JSA) قابل للتوقيع</div>
      <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(160px,1fr));gap:8px;">
        <input id="jsa-title" class="input" type="text" placeholder="عنوان المهمة" />
        <input id="jsa-area" class="input" type="number" min="1" max="29" value="17" placeholder="المنطقة" />
        <input id="jsa-pno" class="input" type="text" placeholder="رقم التصريح" />
      </div>
      <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(160px,1fr));gap:8px;margin-top:8px;">
        <input id="jsa-task" class="input" type="text" placeholder="خطوة العمل" />
        <input id="jsa-haz" class="input" type="text" placeholder="الخطر المحتمل" />
        <input id="jsa-ctrl" class="input" type="text" placeholder="الضابط / إجراء التحكم" />
      </div>
      <button id="jsa-add-step" class="btn btn-outline" style="margin-top:6px;" type="button">+ إضافة خطوة (${draftJsaSteps.length})</button>
      ${draftJsaSteps.map((s, i) => `<div style="font-size:12px;margin-top:4px;padding:6px;background:var(--surface-tint);border-radius:6px;">${i + 1}. ${esc(s.task)} — خطر: ${esc(s.hazard)} — ضابط: ${esc(s.control)}</div>`).join('')}

      <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:12px;margin-top:10px;">
        <div>
          <input id="jsa-prep" class="input" type="text" placeholder="اسم معدّ النموذج" style="width:100%;margin-bottom:4px;" />
          <canvas id="jsa-sig-prep" width="320" height="100" style="width:100%;height:100px;border:1px solid var(--border);border-radius:6px;touch-action:none;"></canvas>
          <button id="jsa-clr-prep" class="btn btn-outline" style="margin-top:4px;" type="button">مسح توقيع المعدّ</button>
        </div>
        <div>
          <input id="jsa-sup" class="input" type="text" placeholder="اسم المشرف المعتمد" style="width:100%;margin-bottom:4px;" />
          <canvas id="jsa-sig-sup" width="320" height="100" style="width:100%;height:100px;border:1px solid var(--border);border-radius:6px;touch-action:none;"></canvas>
          <button id="jsa-clr-sup" class="btn btn-outline" style="margin-top:4px;" type="button">مسح توقيع المشرف</button>
        </div>
      </div>
      <button id="jsa-save-btn" class="btn" style="margin-top:10px;" type="button">حفظ وتوقيع نموذج JSA</button>
    </div>
    ${appState.jsaRecords.map(j => `
      <div class="card">
        <div style="display:flex;justify-content:space-between;align-items:center;">
          <strong>${esc(j.title)}</strong>
          <button class="btn btn-outline jsa-del" data-id="${j.id}" type="button">حذف</button>
        </div>
        <div class="card-sub">المنطقة ${esc(j.areaId)} · ${esc(j.steps.length)} خطوات · المعدّ: ${esc(j.preparerName || '-')} · المشرف: ${esc(j.supervisorName || '-')}</div>
        ${j.signatureDataUrl ? `<img src="${esc(j.signatureDataUrl)}" alt="Signature" style="max-height:48px;border:1px solid var(--border);margin-top:6px;border-radius:4px;" />` : ''}
      </div>
    `).join('')}
  `;

  const prepPad = wireSignatureCanvas(container.querySelector('#jsa-sig-prep'), '');
  const supPad = wireSignatureCanvas(container.querySelector('#jsa-sig-sup'), '');
  container.querySelector('#jsa-clr-prep').onclick = () => prepPad.clear();
  container.querySelector('#jsa-clr-sup').onclick = () => supPad.clear();

  container.querySelector('#jsa-add-step').onclick = () => {
    const task = container.querySelector('#jsa-task').value.trim();
    const hazard = container.querySelector('#jsa-haz').value.trim();
    const control = container.querySelector('#jsa-ctrl').value.trim();
    if (!task && !hazard) return;
    draftJsaSteps.push({ task, hazard, control, riskLevel: 'MED' });
    renderPermitsSection(root);
  };
  container.querySelector('#jsa-save-btn').onclick = () => {
    const areaId = Math.max(1, Math.min(29, Number(container.querySelector('#jsa-area').value) || 1));
    const title = container.querySelector('#jsa-title').value.trim() || `تحليل مخاطر — منطقة ${areaId}`;
    const task = container.querySelector('#jsa-task').value.trim();
    const hazard = container.querySelector('#jsa-haz').value.trim();
    const control = container.querySelector('#jsa-ctrl').value.trim();
    const steps = draftJsaSteps.slice();
    if (task || hazard) steps.push({ task, hazard, control, riskLevel: 'MED' });
    appState.jsaRecords.unshift({
      id: `jsa_${Date.now()}`,
      title, areaId,
      permitNo: container.querySelector('#jsa-pno').value.trim(),
      steps,
      preparerName: container.querySelector('#jsa-prep').value.trim(),
      supervisorName: container.querySelector('#jsa-sup').value.trim(),
      signatureDataUrl: prepPad.toDataUrl(),
      supervisorSignatureDataUrl: supPad.toDataUrl(),
      createdAtMs: Date.now()
    });
    draftJsaSteps = [];
    savePersisted();
    showToast('تم حفظ وتوقيع نموذج JSA');
    renderPermitsSection(root);
  };
  container.querySelectorAll('.jsa-del').forEach(b => b.onclick = () => {
    appState.jsaRecords = appState.jsaRecords.filter(x => x.id !== b.dataset.id);
    savePersisted();
    renderPermitsSection(root);
  });
}

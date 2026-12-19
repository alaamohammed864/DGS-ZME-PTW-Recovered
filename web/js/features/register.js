// Equipment Register CRUD, CSV Import/Export, and change log (IndexedDB-backed)
import { PlantMath } from '../core/math.js';
import { appState, downloadTextFile, esc, rebuildRegisterAndAudit, savePersisted } from '../store/state.js';
import { openFormModal } from '../ui/modals.js';
import { showToast } from '../ui/shell.js';

function findEq(idx, aidx) {
  return aidx >= 0
    ? appState.equipmentRows.find(r => r.isAdded && r.addedIdx === aidx)
    : appState.equipmentRows.find(r => !r.isAdded && r.index === idx);
}

function openReasonDialog(title, subtitle, confirmLabel, onConfirm) {
  openFormModal(`
    <h3>${esc(title)}</h3>
    <div class="card-sub">${esc(subtitle)}</div>
    <div class="field-group"><label>سبب التغيير (إلزامي)</label><textarea id="rs-txt" class="field-input" rows="2"></textarea></div>
    <div style="display:flex;gap:8px;justify-content:flex-end;">
      <button id="rs-cancel" class="btn btn-outline btn-sm" type="button">إلغاء</button>
      <button id="rs-ok" class="btn btn-sm" type="button">${esc(confirmLabel)}</button>
    </div>
  `, (card, close) => {
    card.querySelector('#rs-cancel').onclick = close;
    card.querySelector('#rs-ok').onclick = () => {
      const r = card.querySelector('#rs-txt').value.trim();
      if (!r) return;
      close();
      onConfirm(r);
    };
  });
}

function openEditEqDialog(initial) {
  const zMax = appState.dataset.zones.length;
  openFormModal(`
    <h3>${initial ? `تعديل المعدة ${esc(initial.pos)}` : 'إضافة معدة جديدة'}</h3>
    <div class="field-group"><label>رقم الموضع POS</label><input id="ed-pos" class="field-input mono" value="${esc(initial?.pos || '')}" /></div>
    <div class="field-group"><label>الوسم Tag</label><input id="ed-tag" class="field-input mono" value="${esc(initial?.tag || '')}" /></div>
    <div class="field-group"><label>الوصف Description</label><input id="ed-desc" class="field-input" value="${esc(initial?.desc || '')}" /></div>
    <div class="field-group"><label>رقم المنطقة (1 - ${zMax})</label><input id="ed-area" class="field-input mono" type="number" min="1" max="${zMax}" value="${initial?.areaId || 1}" /></div>
    <div class="field-group"><label>سبب التعديل (إلزامي)</label><input id="ed-reason" class="field-input" /></div>
    <div id="ed-err" style="color:var(--danger);font-size:12px;"></div>
    <div style="display:flex;gap:8px;justify-content:flex-end;">
      <button id="ed-cancel" class="btn btn-outline btn-sm" type="button">إلغاء</button>
      <button id="ed-save" class="btn btn-sm" type="button">حفظ</button>
    </div>
  `, (card, close) => {
    card.querySelector('#ed-cancel').onclick = close;
    card.querySelector('#ed-save').onclick = () => {
      const pos = card.querySelector('#ed-pos').value.trim();
      const tag = card.querySelector('#ed-tag').value.trim();
      const desc = card.querySelector('#ed-desc').value.trim();
      const areaId = parseInt(card.querySelector('#ed-area').value, 10);
      const reason = card.querySelector('#ed-reason').value.trim();
      const err = card.querySelector('#ed-err');
      if (!pos || !tag) { err.textContent = 'رقم الموضع والوسم مطلوبان'; return; }
      if (isNaN(areaId) || areaId < 1 || areaId > zMax) { err.textContent = `رقم المنطقة يجب أن يكون بين 1 و ${zMax}`; return; }
      if (!reason) { err.textContent = 'سبب التعديل إلزامي'; return; }
      if (initial) {
        if (initial.isAdded) appState.overlay.added[initial.addedIdx] = { pos, tag, desc, areaId };
        else appState.overlay.edited[String(initial.index)] = { pos, tag, desc, areaId };
        appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'تعديل', pos, detail: `${tag} — ${desc} — منطقة ${areaId}`, reason });
      } else {
        appState.overlay.added.push({ pos, tag, desc, areaId });
        appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'إضافة', pos, detail: `${tag} — ${desc} — منطقة ${areaId}`, reason });
      }
      savePersisted(); rebuildRegisterAndAudit(); close(); renderRegisterSection(document.getElementById('main-content'));
      showToast('تم حفظ التعديل');
    };
  });
}

function importCsvRows(rawRows, reason) {
  const header = rawRows[0].map(c => c.trim().toLowerCase());
  const cPos = header.findIndex(h => ['pos', 'pos.', 'item', 'رقم pos', 'الموضع'].includes(h));
  const cTag = header.findIndex(h => ['tag', 'tag no', 'tag no.', 'الوسم'].includes(h));
  const cDesc = header.findIndex(h => ['description', 'desc', 'الوصف'].includes(h));
  const cArea = header.findIndex(h => ['area', 'zone', 'م', 'المنطقة'].includes(h));
  if (cPos < 0 || cTag < 0 || cArea < 0) { showToast('تعذّر العثور على أعمدة POS وTag وArea'); return; }
  const origByPos = new Map(appState.dataset.equipment.map(e => [e.pos, e]));
  let nEdit = 0, nAdd = 0;
  for (let i = 1; i < rawRows.length; i++) {
    const r = rawRows[i];
    const pos = (r[cPos] || '').trim(), tag = (r[cTag] || '').trim();
    const desc = cDesc >= 0 ? (r[cDesc] || '').trim() : '';
    const areaId = parseInt((r[cArea] || '').trim(), 10);
    if (!pos || !tag || isNaN(areaId) || areaId < 1 || areaId > 29) continue;
    const orig = origByPos.get(pos);
    if (orig) { appState.overlay.edited[String(orig.index)] = { pos, tag, desc: desc || orig.desc, areaId }; nEdit++; }
    else { appState.overlay.added.push({ pos, tag, desc, areaId }); nAdd++; }
  }
  appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'استيراد ملف', pos: '-', detail: `تعديل ${nEdit} · إضافة ${nAdd}`, reason });
  savePersisted(); rebuildRegisterAndAudit(); renderRegisterSection(document.getElementById('main-content'));
  showToast(`استيراد: تعديل ${nEdit} · إضافة ${nAdd}`);
}

export function renderRegisterSection(root) {
  const activeCount = appState.equipmentRows.filter(r => !r.isDeleted).length;

  root.innerHTML = `
    <div class="scroll-page">
      <div class="page-inner">
        <div class="card" style="display:flex;flex-direction:column;gap:8px;">
          <div class="card-title">سجل المعدات والتعديلات (${activeCount} نشط / ${appState.equipmentRows.length} إجمالي)</div>
          <div class="card-sub">كل تعديل أو إضافة أو حذف يتطلب ذكر السبب ويُحفظ محلياً في المتصفح (IndexedDB).</div>
          <div class="chip-row">
            <button id="rg-add" class="btn btn-sm" type="button">+ إضافة معدة</button>
            <button id="rg-csv" class="btn btn-outline btn-sm" type="button">تصدير CSV</button>
            <label class="btn btn-outline btn-sm" style="cursor:pointer;">استيراد CSV<input id="rg-import" type="file" accept=".csv,text/csv" style="display:none;" /></label>
            <button id="rg-restore" class="btn btn-outline btn-sm" type="button">استعادة الأصل</button>
          </div>
          <div class="search-box">
            <span class="search-icon">🔍</span>
            <input id="rg-search" class="search-input" type="search" placeholder="تصفية السجل..." value="${esc(appState.regQuery)}" />
          </div>
        </div>
        <details class="card">
          <summary>سجل التغييرات (${appState.overlay.logs.length}) <span>▾</span></summary>
          ${appState.overlay.logs.length === 0 ? '<div class="card-sub">لا توجد تعديلات مسجلة بعد.</div>' :
            appState.overlay.logs.slice().reverse().slice(0, 50).map(l => `
              <div style="padding:6px 0;border-bottom:1px solid var(--border-light);">
                <div><b style="color:var(--primary);">${esc(l.action)}</b> · <span class="mono">POS ${esc(l.pos)}</span> · <span class="card-sub">${esc(l.timestamp)}</span></div>
                <div style="font-size:13px;">${esc(l.detail)} — السبب: ${esc(l.reason)}</div>
              </div>
            `).join('')}
        </details>
        <div id="rg-list" style="display:flex;flex-direction:column;gap:12px;"></div>
      </div>
    </div>
  `;

  const listEl = root.querySelector('#rg-list');
  const renderList = () => {
    const q = appState.regQuery.trim().toLowerCase();
    const filtered = appState.equipmentRows.filter(r => !q || r.pos.toLowerCase().includes(q) || r.tag.toLowerCase().includes(q) || r.desc.toLowerCase().includes(q) || String(r.areaId) === q);
    listEl.innerHTML = filtered.length === 0
      ? `<div class="card card-sub">لا توجد صفوف مطابقة للتصفية.</div>`
      : filtered.map(eq => `
        <div class="card" style="${eq.isDeleted ? 'background:rgba(254,226,226,0.35);' : ''}">
          <div style="display:flex;align-items:center;gap:8px;margin-bottom:4px;">
            <b class="mono" style="color:var(--primary);${eq.isDeleted ? 'text-decoration:line-through;' : ''}">${esc(eq.pos)}</b>
            <b class="mono" style="flex:1;${eq.isDeleted ? 'text-decoration:line-through;' : ''}">${esc(eq.tag)}</b>
            <span class="badge">${eq.isDeleted ? 'ملغاة' : eq.isAdded ? 'مضافة' : eq.isModified ? 'معدّلة' : 'أصلية'}</span>
          </div>
          <div style="font-size:13px;margin-bottom:8px;">${esc(eq.desc)} • منطقة ${eq.areaId}</div>
          <div style="display:flex;gap:8px;flex-wrap:wrap;">
            <button class="btn btn-outline btn-sm rg-edit" data-idx="${eq.index}" data-aidx="${eq.addedIdx}" type="button">تعديل</button>
            <button class="btn btn-outline btn-sm rg-del" data-idx="${eq.index}" data-aidx="${eq.addedIdx}" type="button">${eq.isDeleted ? 'استرجاع' : 'حذف'}</button>
          </div>
        </div>
      `).join('');
    listEl.querySelectorAll('.rg-edit').forEach(b => b.onclick = () => {
      const eq = findEq(Number(b.dataset.idx), Number(b.dataset.aidx));
      if (eq) openEditEqDialog(eq);
    });
    listEl.querySelectorAll('.rg-del').forEach(b => b.onclick = () => {
      const eq = findEq(Number(b.dataset.idx), Number(b.dataset.aidx));
      if (!eq) return;
      openReasonDialog(eq.isDeleted ? `استرجاع المعدة ${eq.pos}` : `حذف المعدة ${eq.pos}`, `${eq.tag} — ${eq.desc}`, eq.isDeleted ? 'استرجاع' : 'تأكيد الحذف', reason => {
        if (eq.isAdded) {
          appState.overlay.added.splice(eq.addedIdx, 1);
          appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'حذف', pos: eq.pos, detail: 'حذف معدة مضافة', reason });
        } else if (eq.isDeleted) {
          appState.overlay.deleted = appState.overlay.deleted.filter(x => x !== eq.index);
          appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'استرجاع', pos: eq.pos, detail: 'إلغاء الحذف', reason });
        } else {
          appState.overlay.deleted.push(eq.index);
          appState.overlay.logs.push({ timestamp: new Date().toISOString(), action: 'حذف', pos: eq.pos, detail: 'إلغاء في السجل', reason });
        }
        savePersisted(); rebuildRegisterAndAudit(); renderRegisterSection(root);
      });
    });
  };

  renderList();
  root.querySelector('#rg-search').addEventListener('input', e => { appState.regQuery = e.target.value; renderList(); });
  root.querySelector('#rg-add').onclick = () => openEditEqDialog(null);
  root.querySelector('#rg-csv').onclick = () => {
    downloadTextFile('PTW_Equipment_Register.csv', PlantMath.buildRegisterCsv(appState.equipmentRows), 'text/csv;charset=utf-8');
    showToast('تم تنزيل سجل المعدات CSV');
  };
  root.querySelector('#rg-import').onchange = async e => {
    const file = e.target.files[0];
    if (!file) return;
    const text = await file.text();
    const rows = PlantMath.parseCsv(text);
    if (rows.length < 2) { showToast('الملف فارغ أو غير صالح'); return; }
    openReasonDialog('استيراد بيانات المعدات', `تمت قراءة ${rows.length - 1} صف. أدخل سبب الاستيراد.`, 'تطبيق', reason => {
      importCsvRows(rows, reason);
    });
  };
  root.querySelector('#rg-restore').onclick = () => openReasonDialog('استعادة السجل الأصلي', 'سيتم إلغاء جميع التعديلات وإرجاع السجل الافتراضي.', 'استعادة', reason => {
    const logs = [...appState.overlay.logs, { timestamp: new Date().toISOString(), action: 'استعادة الأصل', pos: '-', detail: 'إلغاء كل التعديلات', reason }];
    appState.overlay = { edited: {}, deleted: [], added: [], modelOverrides: {}, logs };
    savePersisted(); rebuildRegisterAndAudit(); renderRegisterSection(root);
    showToast('تمت استعادة السجل الأصلي');
  });
}

// Safety & Emergency Unit (editable contacts, evacuation steps, quick incident report) (Items 9 & 35)
import { appState, esc, savePersisted } from '../store/state.js';
import { DEFAULT_EMERGENCY_CONTACTS } from '../core/safetyEngine.js';
import { showToast } from '../ui/shell.js';

export function renderSafetySection(root) {
  const ds = appState.dataset;
  if (!appState.emergencyContacts || appState.emergencyContacts.length === 0) {
    appState.emergencyContacts = DEFAULT_EMERGENCY_CONTACTS.map(c => ({ ...c }));
  }
  const evacSteps = [
    '1. أوقف العمل ومصادر الاشتعال والمعدات بأمان فوراً.',
    '2. راقب اتجاه الرياح (كم الرياح F2) وابتعد عن اتجاه انتشار الغاز/الدخان.',
    '3. اسلك أقرب مسار هروب محدد (E3) وتجنّب منطقة المشاعل (Zone 26).',
    '4. توجّه إلى أقرب نقطة تجمع تخطيطية: MP-1 (الإدارة/الاستراحة - منطقة 1) أو MP-2 (البوابة الرئيسية - منطقة 28).',
    '5. بلّغ مشرف السلامة/CCR وتأكّد من تعداد الفريق (Headcount).'
  ];
  const planNotes = [
    'عرض مسارات الهروب الخارجية متر واحد على الأقل.',
    'طفايات: مسحوق جاف عجلات 50 كغ وأخرى 12 كغ (A,B,C) بغطاء حماية جوية.',
    'طفايات 12 كغ مسحوق جاف مع 5 كغ CO2 بغطاء حماية جوية في المواضع المحددة.',
    'لافتتا P1 وP2 تُركّبان مع لوحة الإجراءات الإلزامية.',
    'المخطط يخص مسارات الهروب ومعدات السلامة فقط.'
  ];
  const prePermit = [
    'حدّد أقرب نقطة تجمع ومسار هروب لموقع العمل واذكرهما للفريق.',
    'حدّد أقرب طفاية ونقطة إنذار ودش طوارئ.',
    'راجع اتجاه الرياح السائدة (كم الرياح) لاختيار موضع التجمع.',
    'احترم لافتات التحذير في المنطقة (حرارة المشاعل، كيماويات، جهد عالٍ).'
  ];

  root.innerHTML = `
    <div class="scroll-page">
      <div class="page-inner">
        <div class="card" style="border-color:var(--danger);background:var(--danger-soft);">
          <div class="card-title" style="color:var(--danger);">أرقام الطوارئ (قابلة للتعديل / Editable Placeholders)</div>
          <div class="card-sub" style="margin-bottom:8px;">استبدل الأرقام النموذجية بأرقام غرفة التحكم والإطفاء المعتمدة لمحطتك.</div>
          ${appState.emergencyContacts.map(c => `
            <div class="list-row" style="gap:8px;flex-wrap:wrap;">
              <div style="flex:1;min-width:150px;">
                <div style="font-weight:700;">${esc(c.roleAr)}</div>
                <div class="mono">${esc(c.phone)} ${c.isPlaceholder ? '<small>(نموذجي)</small>' : ''}</div>
              </div>
              <input class="input em-in" data-id="${c.id}" value="${esc(c.phone)}" style="width:110px;" aria-label="${esc(c.roleAr)}" />
              <button class="btn btn-outline em-save" data-id="${c.id}" type="button">حفظ</button>
              <a class="btn" href="tel:${esc(c.phone)}" style="background:var(--danger);text-decoration:none;">اتصال</a>
            </div>
          `).join('')}
        </div>

        <details class="card" open>
          <summary>خطوات الإخلاء ونقاط التجمع (تخطيطي) <span>▾</span></summary>
          ${evacSteps.map(s => `<div style="padding:3px 0;">${esc(s)}</div>`).join('')}
        </details>

        <div class="card">
          <div class="card-title" style="margin-bottom:8px;">بلاغ طوارئ سريع / Quick Incident Report</div>
          <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(130px,1fr));gap:8px;">
            <select id="inc-type" class="input">
              <option value="FIRE">حريق / Fire</option>
              <option value="GAS">تسرب غاز / Gas Leak</option>
              <option value="H2S">H2S</option>
              <option value="MEDICAL">إسعاف / Medical</option>
              <option value="SPILL">انسكاب / Spill</option>
            </select>
            <input id="inc-zone" class="input" type="number" min="1" max="29" value="17" placeholder="المنطقة" />
            <input id="inc-rep" class="input" type="text" placeholder="اسم المبلّغ" />
          </div>
          <textarea id="inc-desc" class="input" rows="2" placeholder="وصف مختصر للحادث / الموقع" style="width:100%;margin-top:8px;"></textarea>
          <button id="inc-send-btn" class="btn" style="margin-top:8px;background:var(--danger);" type="button">تسجيل ومشاركة البلاغ السريع</button>
          ${appState.incidentReports.length ? `
            <div style="margin-top:8px;border-top:1px solid var(--border);padding-top:8px;">
              <div class="card-sub">آخر البلاغات المحلية (${appState.incidentReports.length}):</div>
              ${appState.incidentReports.slice(0, 5).map(r => `<div style="font-size:12px;">• [${esc(r.typeCode)}] منطقة ${esc(r.areaId)}: ${esc(r.description)}</div>`).join('')}
            </div>
          ` : ''}
        </div>

        <div class="card" style="background:var(--surface-tint);">مأخوذ من مفتاح مخطط مسارات الهروب ومعدات السلامة (وثيقة معتمدة للإنشاء).</div>
        <div class="card">
          <div class="card-title" style="margin-bottom:8px;">رموز السلامة ومعدات الطوارئ (${ds.safetySigns.length})</div>
          ${ds.safetySigns.map(s => `
            <div class="list-row">
              <span class="badge badge-primary mono">${esc(s.code)}</span>
              <span style="flex:1;">${esc(s.descAr)}</span>
              <b class="mono">${esc(s.count)}</b>
            </div>
          `).join('')}
        </div>
        <details class="card" open><summary>ملاحظات المخطط <span>▾</span></summary>${planNotes.map(n => `<div>• ${esc(n)}</div>`).join('')}</details>
        <details class="card" open><summary>قبل البدء بأي تصريح <span>▾</span></summary>${prePermit.map(n => `<div>• ${esc(n)}</div>`).join('')}</details>
      </div>
    </div>
  `;

  root.querySelectorAll('.em-save').forEach(btn => {
    btn.onclick = () => {
      const id = btn.dataset.id;
      const inp = root.querySelector(`.em-in[data-id="${id}"]`);
      const target = appState.emergencyContacts.find(c => c.id === id);
      if (target && inp) {
        target.phone = inp.value.trim();
        target.isPlaceholder = false;
        savePersisted();
        showToast('تم تحديث رقم الطوارئ');
        renderSafetySection(root);
      }
    };
  });

  root.querySelector('#inc-send-btn').onclick = async () => {
    const typeCode = root.querySelector('#inc-type').value;
    const areaId = Math.max(1, Math.min(29, Number(root.querySelector('#inc-zone').value) || 1));
    const reporter = root.querySelector('#inc-rep').value.trim();
    const description = root.querySelector('#inc-desc').value.trim() || 'بلاغ طوارئ سريع';
    appState.incidentReports.unshift({ id: `inc_${Date.now()}`, areaId, typeCode, description, reporter, timestampMs: Date.now() });
    savePersisted();
    const msg = `🚨 بلاغ طوارئ DGS ZME PTW\nالنوع: ${typeCode}\nالمنطقة: ${areaId}\nالمبلّغ: ${reporter || '-'}\nالوصف: ${description}`;
    if (navigator.share) {
      navigator.share({ title: `Emergency Report Zone ${areaId}`, text: msg }).catch(() => {});
    } else if (navigator.clipboard) {
      navigator.clipboard.writeText(msg).catch(() => {});
    }
    showToast('تم حفظ البلاغ محلياً ونسخه/مشاركته');
    renderSafetySection(root);
  };
}

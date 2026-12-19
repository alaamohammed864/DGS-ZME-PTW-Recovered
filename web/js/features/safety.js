// Safety & Emergency reference feature (Item 9)
import { appState, esc } from '../store/state.js';

export function renderSafetySection(root) {
  const ds = appState.dataset;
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
}

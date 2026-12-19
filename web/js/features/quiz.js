// Training Quiz feature (Item 9)
import { appState, buildNewQuiz, esc } from '../store/state.js';

export function renderQuizSection(root) {
  const qz = appState.quiz;
  if (qz.finished) {
    root.innerHTML = `
      <div class="scroll-page">
        <div class="page-inner">
          <div class="card" style="text-align:center;padding:24px;">
            <div class="card-title">النتيجة النهائية / Final Score</div>
            <div class="mono" style="font-size:32px;font-weight:800;color:var(--primary);margin:12px 0;">${qz.score} / ${qz.questions.length}</div>
            <button id="qz-restart" class="btn" type="button">إعادة الاختبار / Restart Quiz</button>
          </div>
        </div>
      </div>
    `;
    root.querySelector('#qz-restart').onclick = () => { buildNewQuiz(); renderQuizSection(root); };
    return;
  }
  const q = qz.questions[qz.idx];
  const opts = qz.options[qz.idx];
  root.innerHTML = `
    <div class="scroll-page">
      <div class="page-inner">
        <div style="font-weight:800;color:var(--primary);">السؤال ${qz.idx + 1} من ${qz.questions.length} • النتيجة: ${qz.score}</div>
        <div class="card">
          <div class="card-sub">أي رقم منطقة يتطابق مع الوصف التالي؟</div>
          <div class="card-title" style="margin:6px 0;">${esc(q.nameAr)}</div>
          <div>${esc(q.summaryAr)}</div>
        </div>
        ${opts.map(opt => {
          let style = '';
          if (qz.chosen != null) {
            if (opt.id === q.id) style = 'background:var(--ok-soft);border-color:var(--ok);';
            else if (opt.id === qz.chosen) style = 'background:var(--danger-soft);border-color:var(--danger);';
          }
          return `<button class="btn btn-outline qz-opt" data-id="${opt.id}" ${qz.chosen != null ? 'disabled' : ''} style="width:100%;${style}" type="button">المنطقة ${opt.id} — ${esc(opt.nameAr)}</button>`;
        }).join('')}
        ${qz.chosen != null ? `<button id="qz-next" class="btn" style="width:100%;" type="button">${qz.idx + 1 >= qz.questions.length ? 'عرض النتيجة' : 'السؤال التالي / Next'}</button>` : ''}
      </div>
    </div>
  `;
  root.querySelectorAll('.qz-opt').forEach(b => b.onclick = () => {
    if (qz.chosen != null) return;
    const id = Number(b.dataset.id);
    qz.chosen = id;
    if (id === q.id) qz.score++;
    renderQuizSection(root);
  });
  const nxt = root.querySelector('#qz-next');
  if (nxt) nxt.onclick = () => {
    qz.idx++;
    qz.chosen = null;
    if (qz.idx >= qz.questions.length) qz.finished = true;
    renderQuizSection(root);
  };
}

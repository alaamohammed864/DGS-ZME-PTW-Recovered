// Extended Training Quiz with shared quiz_bank.json levels, history & printable certificate (Items 9 & 38)
import { appState, buildNewQuiz, esc, savePersisted } from '../store/state.js';
import { nextCertificateId, scoreQuizAttempt } from '../core/safetyEngine.js';
import { printCertificate } from '../core/pdfReport.js';

let bankState = { list: [], idx: 0, score: 0, chosen: null, finished: false, latestCert: null };

function startLevel(level) {
  appState.quizLevel = level;
  bankState.latestCert = null;
  if (level === 'ZONES') {
    buildNewQuiz();
  } else {
    const filtered = (appState.quizBank || []).filter(q => q.level === level).slice().sort(() => Math.random() - 0.5);
    bankState = { list: filtered, idx: 0, score: 0, chosen: null, finished: false, latestCert: null };
  }
}

export function renderQuizSection(root) {
  const level = appState.quizLevel || 'ZONES';
  const levels = [
    ['ZONES', 'المناطق (توليد)'],
    ['BASIC', 'أساسي'],
    ['INTERMEDIATE', 'متوسط'],
    ['ADVANCED', 'متقدم']
  ];

  const headerHtml = `
    <div class="card">
      <input id="qz-trainee" class="input" type="text" value="${esc(appState.traineeName || '')}" placeholder="اسم المتدرب للشهادة / Trainee Name" style="width:100%;margin-bottom:8px;" />
      <div class="chip-row">
        ${levels.map(([id, lbl]) => `<button class="chip-btn qz-lvl ${level === id ? 'active' : ''}" data-lvl="${id}" type="button">${esc(lbl)}</button>`).join('')}
      </div>
    </div>
  `;

  let bodyHtml = '';
  if (level === 'ZONES') {
    const qz = appState.quiz;
    if (qz.finished) {
      const { percent, passed } = scoreQuizAttempt(qz.score, qz.questions.length, 80);
      bodyHtml = `
        <div class="card" style="text-align:center;padding:24px;border-color:${passed ? 'var(--ok)' : 'var(--primary)'};">
          <div class="card-title">${passed ? 'مبروك! تم اجتياز الاختبار ✓' : 'النتيجة النهائية (النجاح ≥ 80%)'}</div>
          <div class="mono" style="font-size:32px;font-weight:800;color:${passed ? 'var(--ok)' : 'var(--primary)'};margin:12px 0;">${qz.score} / ${qz.questions.length} (${percent}%)</div>
          <div style="display:flex;gap:8px;justify-content:center;flex-wrap:wrap;">
            ${bankState.latestCert ? `<button id="qz-cert-btn" class="btn" type="button">طباعة شهادة PDF</button>` : ''}
            <button id="qz-restart" class="btn btn-outline" type="button">إعادة الاختبار</button>
          </div>
        </div>
      `;
    } else {
      const q = qz.questions[qz.idx];
      const opts = qz.options[qz.idx];
      bodyHtml = `
        <div style="font-weight:800;color:var(--primary);margin:6px 0;">السؤال ${qz.idx + 1} من ${qz.questions.length} • النتيجة: ${qz.score}</div>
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
          return `<button class="btn btn-outline qz-opt" data-id="${opt.id}" ${qz.chosen != null ? 'disabled' : ''} style="width:100%;margin-bottom:6px;${style}" type="button">المنطقة ${opt.id} — ${esc(opt.nameAr)}</button>`;
        }).join('')}
        ${qz.chosen != null ? `<button id="qz-next" class="btn" style="width:100%;" type="button">${qz.idx + 1 >= qz.questions.length ? 'عرض النتيجة' : 'السؤال التالي / Next'}</button>` : ''}
      `;
    }
  } else {
    if (!bankState.list.length) {
      bodyHtml = `<div class="card">لا توجد أسئلة متوفرة لهذا المستوى.</div>`;
    } else if (bankState.finished) {
      const { percent, passed } = scoreQuizAttempt(bankState.score, bankState.list.length, 80);
      bodyHtml = `
        <div class="card" style="text-align:center;padding:24px;border-color:${passed ? 'var(--ok)' : 'var(--primary)'};">
          <div class="card-title">${passed ? 'مبروك! تم اجتياز الاختبار ✓' : 'النتيجة النهائية (النجاح ≥ 80%)'}</div>
          <div class="mono" style="font-size:32px;font-weight:800;color:${passed ? 'var(--ok)' : 'var(--primary)'};margin:12px 0;">${bankState.score} / ${bankState.list.length} (${percent}%)</div>
          <div style="display:flex;gap:8px;justify-content:center;flex-wrap:wrap;">
            ${bankState.latestCert ? `<button id="qz-cert-btn" class="btn" type="button">طباعة شهادة PDF</button>` : ''}
            <button id="qz-restart" class="btn btn-outline" type="button">إعادة الاختبار</button>
          </div>
        </div>
      `;
    } else {
      const q = bankState.list[bankState.idx];
      bodyHtml = `
        <div style="font-weight:800;color:var(--primary);margin:6px 0;">المستوى: ${esc(level)} · السؤال ${bankState.idx + 1} من ${bankState.list.length} · النتيجة: ${bankState.score}</div>
        <div class="card">
          <div class="card-title">${esc(q.questionAr)}</div>
          <div class="card-sub">${esc(q.questionEn)}</div>
        </div>
        ${q.optionsAr.map((opt, idx) => {
          let style = '';
          if (bankState.chosen != null) {
            if (idx === q.correctIndex) style = 'background:var(--ok-soft);border-color:var(--ok);';
            else if (idx === bankState.chosen) style = 'background:var(--danger-soft);border-color:var(--danger);';
          }
          return `<button class="btn btn-outline qz-b-opt" data-idx="${idx}" ${bankState.chosen != null ? 'disabled' : ''} style="width:100%;margin-bottom:6px;${style}" type="button">${esc(opt)}</button>`;
        }).join('')}
        ${bankState.chosen != null ? `<div class="card" style="background:var(--surface-tint);">${esc(q.explanationAr)}</div><button id="qz-b-next" class="btn" style="width:100%;" type="button">${bankState.idx + 1 >= bankState.list.length ? 'عرض النتيجة' : 'السؤال التالي / Next'}</button>` : ''}
      `;
    }
  }

  const historyHtml = appState.quizAttempts.length ? `
    <div class="card" style="margin-top:10px;">
      <div class="card-title" style="margin-bottom:6px;">سجل النتائج (${appState.quizAttempts.length})</div>
      ${appState.quizAttempts.slice(0, 8).map(a => `
        <div class="list-row" style="gap:8px;">
          <div style="flex:1;">
            <b>${esc(a.traineeName)}</b> · ${esc(a.level)} — <span class="mono" style="color:${a.passed ? 'var(--ok)' : 'var(--danger)'};">${a.score}/${a.total} (${a.percent}%)</span>
          </div>
          ${a.passed ? `<button class="btn btn-outline qz-hist-cert" data-id="${a.id}" type="button">شهادة PDF</button>` : ''}
        </div>
      `).join('')}
    </div>
  ` : '';

  root.innerHTML = `<div class="scroll-page"><div class="page-inner">${headerHtml}${bodyHtml}${historyHtml}</div></div>`;

  root.querySelector('#qz-trainee').oninput = e => { appState.traineeName = e.target.value; };
  root.querySelectorAll('.qz-lvl').forEach(b => b.onclick = () => {
    startLevel(b.dataset.lvl);
    renderQuizSection(root);
  });

  const saveAttempt = (lvl, score, total) => {
    const { percent, passed } = scoreQuizAttempt(score, total, 80);
    const now = Date.now();
    const rec = {
      id: `qa_${now}`,
      level: lvl,
      traineeName: (appState.traineeName || '').trim() || 'متدرب / Trainee',
      score, total, percent, passed,
      timestampMs: now,
      certificateId: passed ? nextCertificateId(now, lvl) : ''
    };
    appState.quizAttempts.unshift(rec);
    bankState.latestCert = passed ? rec : null;
    savePersisted();
  };

  root.querySelectorAll('.qz-opt').forEach(b => b.onclick = () => {
    const qz = appState.quiz;
    if (qz.chosen != null) return;
    const id = Number(b.dataset.id);
    qz.chosen = id;
    if (id === qz.questions[qz.idx].id) qz.score++;
    renderQuizSection(root);
  });
  const nxt = root.querySelector('#qz-next');
  if (nxt) nxt.onclick = () => {
    const qz = appState.quiz;
    qz.idx++;
    qz.chosen = null;
    if (qz.idx >= qz.questions.length) {
      qz.finished = true;
      saveAttempt('ZONES', qz.score, qz.questions.length);
    }
    renderQuizSection(root);
  };

  root.querySelectorAll('.qz-b-opt').forEach(b => b.onclick = () => {
    if (bankState.chosen != null) return;
    const idx = Number(b.dataset.idx);
    bankState.chosen = idx;
    if (idx === bankState.list[bankState.idx].correctIndex) bankState.score++;
    renderQuizSection(root);
  });
  const bnxt = root.querySelector('#qz-b-next');
  if (bnxt) bnxt.onclick = () => {
    bankState.idx++;
    bankState.chosen = null;
    if (bankState.idx >= bankState.list.length) {
      bankState.finished = true;
      saveAttempt(level, bankState.score, bankState.list.length);
    }
    renderQuizSection(root);
  };

  const restart = root.querySelector('#qz-restart');
  if (restart) restart.onclick = () => { startLevel(level); renderQuizSection(root); };
  const certBtn = root.querySelector('#qz-cert-btn');
  if (certBtn) certBtn.onclick = () => printCertificate(bankState.latestCert);
  root.querySelectorAll('.qz-hist-cert').forEach(b => b.onclick = () => {
    const a = appState.quizAttempts.find(x => x.id === b.dataset.id);
    if (a) printCertificate(a);
  });
}

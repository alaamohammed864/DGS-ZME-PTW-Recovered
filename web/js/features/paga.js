// PA/GA Tags search feature (Item 9)
import { appState, esc } from '../store/state.js';

export function renderPaGaSection(root) {
  root.innerHTML = `
    <div class="toolbar-bar">
      <div class="card-title">النداء العام والإنذار PA/GA (${appState.dataset.pagaTags.length} وسم)</div>
      <div class="search-box">
        <span class="search-icon">🔍</span>
        <input id="pg-search" class="search-input" type="search" placeholder="ابحث عن وسم PA/GA..." value="${esc(appState.pagaQuery)}" />
      </div>
    </div>
    <div class="scroll-page">
      <div id="pg-list" class="page-inner"></div>
    </div>
  `;
  const listEl = root.querySelector('#pg-list');
  const renderList = () => {
    const q = appState.pagaQuery.trim().toLowerCase();
    const list = appState.dataset.pagaTags.filter(t => !q || t.tag.toLowerCase().includes(q) || t.typeAr.toLowerCase().includes(q) || t.typeEn.toLowerCase().includes(q));
    listEl.innerHTML = list.length === 0
      ? `<div class="card card-sub">لا توجد وسوم مطابقة للبحث.</div>`
      : list.map(t => `
        <div class="card" style="display:flex;align-items:center;justify-content:space-between;gap:10px;">
          <b class="mono">${/speaker/i.test(t.typeEn) ? '📢' : '🚨'} ${esc(t.tag)}</b>
          <div style="text-align:left;">
            <div>${esc(t.typeAr)}</div>
            <div class="card-sub">${esc(t.typeEn)}</div>
          </div>
        </div>
      `).join('');
  };
  renderList();
  root.querySelector('#pg-search').addEventListener('input', e => { appState.pagaQuery = e.target.value; renderList(); });
}

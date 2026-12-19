// App shell navigation, drawer, topbar, i18n refresh, and toast notifications (Item 9 & Item 12)
import { SECTIONS, appState, esc, savePersisted } from '../store/state.js';
import { getLocale, setLocale, t } from '../core/i18n.js';
import { setSectionHash } from '../core/router.js';
import { toggleGps } from '../core/gps.js';

let _sectionRenderers = {};
let _openZoneModal = () => {};
let activeResizeObserver = null;
let toastTimer = null;

export function setResizeObserver(obs) {
  if (activeResizeObserver) activeResizeObserver.disconnect();
  activeResizeObserver = obs;
}

export function registerShellHooks({ renderers, openZoneModal }) {
  _sectionRenderers = renderers;
  _openZoneModal = openZoneModal;
}

export function showToast(msg) {
  const box = document.getElementById('toast-box');
  if (!box) return;
  box.textContent = msg;
  box.classList.remove('hidden');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => box.classList.add('hidden'), 2800);
}

export function renderDrawer() {
  const isEn = getLocale() === 'en';
  const nav = document.getElementById('drawer-nav');
  if (nav) {
    nav.innerHTML = SECTIONS.map(s => `
      <button class="nav-item ${appState.section === s.id ? 'active' : ''}" data-sec="${s.id}" type="button">
        <span class="nav-icon">${s.icon}</span>
        <div class="nav-labels">
          <div class="ar">${esc(isEn ? s.titleEn : s.titleAr)}</div>
          <div class="en">${esc(isEn ? s.titleAr : s.titleEn)}</div>
        </div>
      </button>
    `).join('');
    nav.querySelectorAll('.nav-item').forEach(btn => {
      btn.addEventListener('click', () => {
        navigateTo(btn.dataset.sec);
        closeDrawer();
      });
    });
  }

  const cur = SECTIONS.find(s => s.id === appState.section) || SECTIONS[0];
  const titleAr = document.getElementById('topbar-title-ar');
  const titleEn = document.getElementById('topbar-title-en');
  if (titleAr) titleAr.textContent = isEn ? cur.titleEn : cur.titleAr;
  if (titleEn) titleEn.textContent = `DGS ZME PTW · ${isEn ? cur.titleAr : cur.titleEn}`;

  const q3d = document.getElementById('quick-3d-btn');
  const qmp = document.getElementById('quick-map-btn');
  if (q3d) {
    q3d.classList.toggle('active', appState.section === 'm3');
    q3d.textContent = t('quick3d');
  }
  if (qmp) {
    qmp.classList.toggle('active', appState.section === 'mp');
    qmp.textContent = t('quickMap');
  }
  const langBtn = document.getElementById('lang-switch-btn');
  if (langBtn) {
    langBtn.textContent = t('switchLang');
    langBtn.title = t('switchLangTitle');
  }
  const drawerSub = document.querySelector('.drawer-sub');
  if (drawerSub) drawerSub.textContent = t('drawerSub');
}

export function toggleLanguage() {
  const next = getLocale() === 'ar' ? 'en' : 'ar';
  setLocale(next);
  appState.locale = next;
  savePersisted();
  renderDrawer();
  renderSection();
  showToast(t('langChanged'));
}

export function openDrawer() {
  document.getElementById('nav-drawer')?.classList.add('open');
  document.getElementById('drawer-backdrop')?.classList.remove('hidden');
}

export function closeDrawer() {
  document.getElementById('nav-drawer')?.classList.remove('open');
  document.getElementById('drawer-backdrop')?.classList.add('hidden');
}

export function renderSection() {
  const root = document.getElementById('main-content');
  if (!root) return;
  if (activeResizeObserver) {
    activeResizeObserver.disconnect();
    activeResizeObserver = null;
  }
  window._redrawMap2D = null;
  const renderer = _sectionRenderers[appState.section];
  if (renderer) renderer(root);
}

export function navigateTo(secId, updateHash = true) {
  appState.section = secId;
  if (updateHash) setSectionHash(secId);
  renderDrawer();
  renderSection();
  if (secId === 'mp' && !appState.gpsOn && navigator.geolocation && navigator.permissions?.query) {
    navigator.permissions.query({ name: 'geolocation' }).then(st => {
      if (st.state === 'granted' && !appState.gpsOn) toggleGps();
    }).catch(() => {});
  }
}

export function focusMapZone(zoneId, eqIndex = -1, openModal = false) {
  appState.mapSelectedZoneId = zoneId;
  appState.mapSelectedEqIndex = eqIndex;
  if (zoneId > 0) {
    const zp = appState.dataset.zonePolygons[String(zoneId)];
    if (eqIndex >= 0) {
      const m = appState.activeModels3d.find(x => x.eqIndex === eqIndex);
      if (m) {
        appState.mapView.x = 2190 + 10 * m.x;
        appState.mapView.y = 1240 + 10 * m.z;
        appState.mapView.scale = Math.max(appState.mapView.scale, 0.85);
        appState.mapView.fitted = true;
      }
    } else if (zp) {
      appState.mapView.x = 2190 + 10 * zp.l[0];
      appState.mapView.y = 1240 + 10 * zp.l[1];
      appState.mapView.fitted = true;
    }
  }
  navigateTo('mp');
  if (openModal && zoneId > 0) _openZoneModal(zoneId, eqIndex >= 0 ? eqIndex : null);
}

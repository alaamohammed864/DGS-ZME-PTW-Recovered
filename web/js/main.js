// ES module entry point bootstrapping DGS ZME PTW Web (Items 9, 10, 11, 12, 13, 14)
import './core/math.js'; // initializes and exposes window.PlantMath for scene3d.js & map2d.js
import { validateDatasets } from './core/validator.js';
import { initI18n, t } from './core/i18n.js';
import { parseRouteHash } from './core/router.js';
import { bindGpsCallbacks } from './core/gps.js';
import { diagnostics, installGlobalErrorHandlers } from './core/diagnostics.js';
import { appState, buildNewQuiz, esc, loadPersisted, rebuildRegisterAndAudit, SECTIONS } from './store/state.js';
import { bindLightboxEvents, closeLightbox } from './ui/lightbox.js';
import { closeDetailModal, openZoneModal } from './ui/modals.js';
import {
  closeDrawer, navigateTo, openDrawer, registerShellHooks,
  renderDrawer, renderSection, showToast, toggleLanguage
} from './ui/shell.js';
import { render3DSection } from './features/model3d.js';
import { renderMapSection, updateGpsUiInPlace } from './features/mapGps.js';
import { renderGuideSection } from './features/guide.js';
import { renderEquipmentSection } from './features/equipment.js';
import { renderRegisterSection } from './features/register.js';
import { renderAuditSection } from './features/audit.js';
import { renderChecklistsSection } from './features/checklists.js';
import { renderPermitsSection } from './features/permits.js';
import { renderQrSection } from './features/qrLabels.js';
import { renderSecuritySection } from './features/security.js';
import { renderSafetySection } from './features/safety.js';
import { renderPaGaSection } from './features/paga.js';
import { renderQuizSection } from './features/quiz.js';

function applyRoute(route) {
  if (!route || !appState.dataset) return;
  if (route.type === 'section' && SECTIONS.some(s => s.id === route.sectionId)) {
    navigateTo(route.sectionId, false);
  } else if (route.type === 'zone') {
    openZoneModal(route.zoneId, null);
  }
}

function registerServiceWorker() {
  if (!('serviceWorker' in navigator)) {
    diagnostics.setMeta({ swStatus: 'unsupported' });
    return;
  }
  if (location.protocol !== 'https:' && location.hostname !== 'localhost' && location.hostname !== '127.0.0.1') {
    diagnostics.setMeta({ swStatus: 'skipped-insecure-origin' });
    return;
  }
  navigator.serviceWorker.register('./sw.js', { scope: './' })
    .then(reg => {
      diagnostics.setMeta({ swStatus: `registered (${reg.active ? 'active' : 'installing'})` });
      diagnostics.info('PWA', 'Service worker registered');
    })
    .catch(err => {
      diagnostics.setMeta({ swStatus: 'failed' });
      diagnostics.warn('PWA', `Service worker registration failed: ${err.message}`);
    });
}

async function init() {
  installGlobalErrorHandlers();
  registerServiceWorker();
  registerShellHooks({
    openZoneModal,
    renderers: {
      m3: render3DSection,
      mp: renderMapSection,
      gd: renderGuideSection,
      eq: renderEquipmentSection,
      rg: renderRegisterSection,
      audit: renderAuditSection,
      ck: renderChecklistsSection,
      ptw: renderPermitsSection,
      qr: renderQrSection,
      sec: renderSecuritySection,
      sf: renderSafetySection,
      pg: renderPaGaSection,
      qz: renderQuizSection
    }
  });
  bindGpsCallbacks({ showToast, renderSection, updateGpsUiInPlace });

  const savedLocale = await loadPersisted();
  await initI18n(savedLocale);

  document.getElementById('menu-open-btn').onclick = openDrawer;
  document.getElementById('drawer-close-btn').onclick = closeDrawer;
  document.getElementById('drawer-backdrop').onclick = closeDrawer;
  document.getElementById('quick-3d-btn').onclick = () => navigateTo('m3');
  document.getElementById('quick-map-btn').onclick = () => navigateTo('mp');
  document.getElementById('lang-switch-btn').onclick = toggleLanguage;
  document.getElementById('detail-modal').onclick = e => {
    if (e.target.id === 'detail-modal') closeDetailModal();
  };
  document.getElementById('form-modal').onclick = e => {
    if (e.target.id === 'form-modal') e.target.classList.add('hidden');
  };
  bindLightboxEvents();

  window.addEventListener('hashchange', () => applyRoute(parseRouteHash()));
  window.addEventListener('keydown', e => {
    if (e.key === 'Escape') {
      if (appState.lightbox) { closeLightbox(); return; }
      const fm = document.getElementById('form-modal');
      if (!fm.classList.contains('hidden')) { fm.classList.add('hidden'); return; }
      const dm = document.getElementById('detail-modal');
      if (!dm.classList.contains('hidden')) { closeDetailModal(); return; }
      closeDrawer();
    } else if (appState.lightbox) {
      if (e.key === 'ArrowLeft') document.getElementById('lb-next').click();
      else if (e.key === 'ArrowRight') document.getElementById('lb-prev').click();
    }
  });

  try {
    const [plantRes, photosRes, quizRes, glbMapRes, glbManRes] = await Promise.all([
      fetch('assets/plant_data.json'),
      fetch('assets/photos.json'),
      fetch('assets/quiz_bank.json').catch(() => null),
      fetch('assets/models/glb_mapping.json').catch(() => null),
      fetch('assets/models/models_manifest.json').catch(() => null)
    ]);
    const plantData = await plantRes.json();
    const photosData = await photosRes.json();
    if (quizRes && quizRes.ok) {
      const qb = await quizRes.json();
      appState.quizBank = Array.isArray(qb.questions) ? qb.questions : [];
    }
    if (glbMapRes && glbMapRes.ok) {
      const gm = await glbMapRes.json();
      appState.glbMappings = Array.isArray(gm.mappings) ? gm.mappings : [];
      appState.eqLayerMap = Object.fromEntries(appState.glbMappings.map(m => [m.eqIndex, m.layer || 'MECHANICAL']));
    }
    if (glbManRes && glbManRes.ok) {
      const man = await glbManRes.json();
      appState.glbManifest = { availableZones: man.availableZones || 0, totalZones: man.totalZones || 29 };
    }

    const report = validateDatasets(plantData, photosData);
    appState.validationReport = report;
    diagnostics.setMeta({
      validation: `schema=${report.schemaVersion}, valid=${report.isValid}, errors=${report.errors.length}, warnings=${report.warnings.length}`
    });
    diagnostics.info('Validator', `Dataset validated: v${report.schemaVersion} (warnings=${report.warnings.length})`);
    if (!report.isValid) {
      throw new Error(report.errors.join(' | '));
    }

    for (const [k, zp] of Object.entries(plantData.zonePolygons || {})) {
      zp.id = Number(k);
    }

    appState.dataset = plantData;
    appState.photos = photosData;
    appState.mapImage.src = 'assets/plant_map.png';

    rebuildRegisterAndAudit();
    buildNewQuiz();

    const initialRoute = parseRouteHash();
    if (initialRoute?.type === 'section' && SECTIONS.some(s => s.id === initialRoute.sectionId)) {
      appState.section = initialRoute.sectionId;
    }

    renderDrawer();
    renderSection();
    document.getElementById('loading-overlay').classList.add('hidden');

    if (initialRoute?.type === 'zone') {
      openZoneModal(initialRoute.zoneId, null);
    } else if (report.warnings.length > 0) {
      showToast(t('validationWarning', { count: report.warnings.length }));
    }
  } catch (err) {
    diagnostics.error('Bootstrap', err.message || String(err));
    document.getElementById('loading-overlay').innerHTML = `<div class="loading-card"><h2>${esc(t('loadingError'))}</h2><p>${esc(err.message)}</p></div>`;
  }
}

window.addEventListener('DOMContentLoaded', init);

// Full-screen Photo Lightbox with zoom, pan, double-tap, and swipe gestures (Item 9)
import { appState, esc } from '../store/state.js';

let lbScale = 1, lbX = 0, lbY = 0;

export function openLightbox(albumId, idx = 0) {
  const zp = appState.photos.zonePhotos[String(albumId)];
  const ig = appState.photos.interZoneGalleries[albumId];
  const photos = zp || (ig ? ig.photos : null);
  if (!photos || photos.length === 0) return;
  const z = appState.dataset.zones.find(x => x.id === Number(albumId));
  const title = z ? `المنطقة ${z.id} — ${z.nameAr}` : (ig ? ig.title : '');
  appState.lightbox = { albumId, title, photos, index: Math.max(0, Math.min(photos.length - 1, idx)) };
  updateLightbox();
  document.getElementById('lightbox-overlay').classList.remove('hidden');
}

export function closeLightbox() {
  appState.lightbox = null;
  document.getElementById('lightbox-overlay').classList.add('hidden');
}

export function updateLightbox() {
  const lb = appState.lightbox;
  if (!lb) return;
  lbScale = 1; lbX = 0; lbY = 0;
  const cur = lb.photos[lb.index];
  document.getElementById('lb-title').textContent = lb.title;
  document.getElementById('lb-sub').textContent = `${lb.index + 1} / ${lb.photos.length} • ${cur.f}`;
  const img = document.getElementById('lb-img');
  img.src = `assets/photos/full/${cur.f}.webp`;
  img.style.transform = 'translate(0px, 0px) scale(1)';
  document.getElementById('lb-zoom-reset').classList.add('hidden');
  document.getElementById('lb-caption').innerHTML = `
    <div>${esc(cur.c || 'بدون تعليق عربي')}</div>
    ${cur.en ? `<div style="opacity:.78;font-size:12px;margin-top:2px;">${esc(cur.en)}</div>` : ''}
  `;
}

export function bindLightboxEvents() {
  const img = document.getElementById('lb-img');
  const stage = document.getElementById('lb-stage');
  const resetBtn = document.getElementById('lb-zoom-reset');
  const apply = () => {
    img.style.transform = `translate(${lbX}px, ${lbY}px) scale(${lbScale})`;
    resetBtn.classList.toggle('hidden', lbScale <= 1.05);
  };
  document.getElementById('lb-close').onclick = closeLightbox;
  document.getElementById('lb-prev').onclick = () => {
    if (!appState.lightbox) return;
    const n = appState.lightbox.photos.length;
    appState.lightbox.index = (appState.lightbox.index - 1 + n) % n;
    updateLightbox();
  };
  document.getElementById('lb-next').onclick = () => {
    if (!appState.lightbox) return;
    const n = appState.lightbox.photos.length;
    appState.lightbox.index = (appState.lightbox.index + 1) % n;
    updateLightbox();
  };
  resetBtn.onclick = () => { lbScale = 1; lbX = 0; lbY = 0; apply(); };
  stage.ondblclick = () => {
    if (lbScale > 1.1) { lbScale = 1; lbX = 0; lbY = 0; } else { lbScale = 2.4; }
    apply();
  };
  stage.addEventListener('wheel', e => {
    e.preventDefault();
    lbScale = Math.max(1, Math.min(5, lbScale * (e.deltaY < 0 ? 1.15 : 0.87)));
    if (lbScale <= 1.02) { lbScale = 1; lbX = 0; lbY = 0; }
    apply();
  }, { passive: false });

  let drag = null;
  stage.addEventListener('pointerdown', e => {
    if (e.target.closest('button')) return;
    drag = { x: e.clientX, y: e.clientY, startX: lbX, startY: lbY };
  });
  stage.addEventListener('pointermove', e => {
    if (!drag || lbScale <= 1.05) return;
    lbX = drag.startX + (e.clientX - drag.x);
    lbY = drag.startY + (e.clientY - drag.y);
    apply();
  });
  stage.addEventListener('pointerup', e => {
    if (drag && lbScale <= 1.05 && appState.lightbox && appState.lightbox.photos.length > 1) {
      const dx = e.clientX - drag.x;
      if (dx > 80) document.getElementById('lb-prev').click();
      else if (dx < -80) document.getElementById('lb-next').click();
    }
    drag = null;
  });
}

// Bilingual i18n module for Web app (ar / en) with dynamic RTL/LTR switching (Item 12)
const dicts = {};
let currentLocale = 'ar';

export async function initI18n(preferredLocale = 'ar') {
  const [arRes, enRes] = await Promise.all([
    fetch('i18n/ar.json'),
    fetch('i18n/en.json')
  ]);
  dicts.ar = await arRes.json();
  dicts.en = await enRes.json();
  setLocale(preferredLocale === 'en' ? 'en' : 'ar');
  return currentLocale;
}

export function getLocale() {
  return currentLocale;
}

export function setLocale(locale) {
  currentLocale = locale === 'en' ? 'en' : 'ar';
  if (typeof document !== 'undefined') {
    document.documentElement.lang = currentLocale;
    document.documentElement.dir = currentLocale === 'en' ? 'ltr' : 'rtl';
  }
  return currentLocale;
}

export function t(key, params = {}) {
  const parts = String(key).split('.');
  let node = dicts[currentLocale] || dicts.ar || {};
  for (const p of parts) {
    node = node?.[p];
    if (node === undefined) break;
  }
  let out = typeof node === 'string' ? node : key;
  for (const [k, v] of Object.entries(params)) {
    out = out.replaceAll(`{${k}}`, String(v));
  }
  return out;
}

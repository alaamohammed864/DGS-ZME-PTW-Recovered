// Hash-based deep link router (#/zone/12, #/section/<id>) and Share helper (Item 13)
export function parseRouteHash(hashStr = typeof window !== 'undefined' ? window.location.hash : '') {
  const raw = String(hashStr || '').replace(/^#\/?/, '').trim();
  if (!raw) return null;

  const zoneMatch = raw.match(/^zone\/(\d+)$/i);
  if (zoneMatch) {
    return { type: 'zone', zoneId: Number(zoneMatch[1]) };
  }
  const secMatch = raw.match(/^section\/([a-z0-9]+)$/i);
  if (secMatch) {
    return { type: 'section', sectionId: secMatch[1] };
  }
  return null;
}

export function setZoneHash(zoneId) {
  if (typeof window === 'undefined') return;
  const target = `#/zone/${zoneId}`;
  if (window.location.hash !== target) {
    history.replaceState(null, '', target);
  }
}

export function setSectionHash(sectionId) {
  if (typeof window === 'undefined') return;
  const target = `#/section/${sectionId}`;
  if (window.location.hash !== target) {
    history.replaceState(null, '', target);
  }
}

export function clearZoneHash(fallbackSectionId = 'm3') {
  setSectionHash(fallbackSectionId);
}

export function buildZoneDeepLink(zoneId) {
  if (typeof window === 'undefined') return `#/zone/${zoneId}`;
  return `${window.location.origin}${window.location.pathname}#/zone/${zoneId}`;
}

export async function shareZoneLink(zoneId, title) {
  const url = buildZoneDeepLink(zoneId);
  if (typeof navigator !== 'undefined' && navigator.share) {
    try {
      await navigator.share({ title, text: title, url });
      return { ok: true, method: 'share', url };
    } catch (_) {
      // Fall through to clipboard copy if user dismissed or unsupported
    }
  }
  if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(url);
      return { ok: true, method: 'clipboard', url };
    } catch (_) {}
  }
  return { ok: false, method: 'fallback', url };
}

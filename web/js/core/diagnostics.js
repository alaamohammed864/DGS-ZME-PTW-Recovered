// Crash capture & exportable diagnostics logger (Item 48)
// Uses a crash-resilient bounded ring buffer backed by localStorage fallback so
// fatal errors survive page reloads even if IndexedDB fails to open.

const STORAGE_KEY = 'dgs_zme_diag_v1';
const MAX_ENTRIES = 200;

export function createDiagnosticsStore({ maxEntries = MAX_ENTRIES, persist = null, restore = null } = {}) {
  let entries = [];
  let lastCrash = null;
  let meta = {
    app: 'DGS ZME PTW',
    platform: 'web',
    appVersion: '1.0.0',
    validation: null,
    swStatus: 'unknown'
  };

  if (typeof restore === 'function') {
    try {
      const saved = restore();
      if (saved && typeof saved === 'object') {
        if (Array.isArray(saved.entries)) entries = saved.entries.slice(-maxEntries);
        if (saved.lastCrash && typeof saved.lastCrash === 'object') lastCrash = saved.lastCrash;
      }
    } catch (_) {}
  }

  function flush() {
    if (typeof persist !== 'function') return;
    try {
      persist({ entries: entries.slice(-maxEntries), lastCrash });
    } catch (_) {}
  }

  function log(level, tag, message, ts = new Date().toISOString()) {
    const entry = {
      ts,
      level: String(level || 'INFO').toUpperCase(),
      tag: String(tag || 'App'),
      msg: String(message || '').trim().slice(0, 1000)
    };
    entries.push(entry);
    if (entries.length > maxEntries) {
      entries = entries.slice(-maxEntries);
    }
    flush();
    return entry;
  }

  function recordCrash(type, message, stack = '', ts = new Date().toISOString()) {
    lastCrash = {
      timestampUtc: ts,
      type: String(type || 'Error'),
      message: String(message || '(no message)').slice(0, 500),
      stack: String(stack || '').slice(0, 4000)
    };
    log('FATAL', 'Crash', `${lastCrash.type}: ${lastCrash.message}`, ts);
    return lastCrash;
  }

  function setMeta(partial) {
    meta = { ...meta, ...partial };
  }

  function getEntries() {
    return entries.slice();
  }

  function getLastCrash() {
    return lastCrash;
  }

  function clear() {
    entries = [];
    lastCrash = null;
    flush();
  }

  function buildJsonReport() {
    const env = typeof navigator !== 'undefined'
      ? { userAgent: navigator.userAgent, language: navigator.language, online: navigator.onLine }
      : { userAgent: 'node', online: true };
    return JSON.stringify({
      ...meta,
      generatedAtUtc: new Date().toISOString(),
      environment: env,
      lastCrash,
      logs: entries
    }, null, 2);
  }

  function buildTextReport() {
    const lines = [
      'DGS ZME PTW — Web Diagnostic Report',
      `Generated (UTC): ${new Date().toISOString()}`,
      `App Version: ${meta.appVersion}`,
      `Service Worker: ${meta.swStatus}`
    ];
    if (meta.validation) lines.push(`Validation: ${meta.validation}`);
    if (typeof navigator !== 'undefined') {
      lines.push(`Browser: ${navigator.userAgent}`);
      lines.push(`Online: ${navigator.onLine}`);
    }
    if (lastCrash) {
      lines.push('');
      lines.push(`--- LAST CRASH (${lastCrash.timestampUtc}) ---`);
      lines.push(`${lastCrash.type}: ${lastCrash.message}`);
      if (lastCrash.stack) lines.push(lastCrash.stack);
    }
    lines.push('');
    lines.push(`--- LOGS (${entries.length}) ---`);
    for (const e of entries) {
      lines.push(`[${e.ts}] [${e.level}/${e.tag}] ${e.msg}`);
    }
    return lines.join('\n');
  }

  return {
    log,
    info: (tag, msg) => log('INFO', tag, msg),
    warn: (tag, msg) => log('WARN', tag, msg),
    error: (tag, msg) => log('ERROR', tag, msg),
    recordCrash,
    setMeta,
    getEntries,
    getLastCrash,
    clear,
    buildJsonReport,
    buildTextReport
  };
}

function createBrowserDiagnostics() {
  const store = createDiagnosticsStore({
    persist: payload => {
      if (typeof localStorage !== 'undefined') {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(payload));
      }
    },
    restore: () => {
      if (typeof localStorage === 'undefined') return null;
      const raw = localStorage.getItem(STORAGE_KEY);
      return raw ? JSON.parse(raw) : null;
    }
  });
  return store;
}

export const diagnostics = createBrowserDiagnostics();

let _installed = false;
export function installGlobalErrorHandlers() {
  if (_installed || typeof window === 'undefined') return;
  _installed = true;

  window.addEventListener('error', event => {
    const msg = event.message || String(event.error || 'Unknown error');
    const stack = event.error?.stack || `${event.filename || ''}:${event.lineno || 0}:${event.colno || 0}`;
    diagnostics.recordCrash(event.error?.name || 'WindowError', msg, stack);
  });

  window.addEventListener('unhandledrejection', event => {
    const reason = event.reason;
    const msg = reason?.message || String(reason || 'Unhandled promise rejection');
    const stack = reason?.stack || '';
    diagnostics.recordCrash(reason?.name || 'UnhandledRejection', msg, stack);
  });

  diagnostics.info('App', 'Web diagnostics initialized');
}

export function downloadDiagnosticsFile(format = 'json') {
  if (typeof document === 'undefined') return;
  const isJson = format === 'json';
  const content = isJson ? diagnostics.buildJsonReport() : diagnostics.buildTextReport();
  const blob = new Blob([content], { type: isJson ? 'application/json;charset=utf-8' : 'text/plain;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `dgs-zme-ptw-diagnostics-${new Date().toISOString().slice(0, 10)}.${isJson ? 'json' : 'txt'}`;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

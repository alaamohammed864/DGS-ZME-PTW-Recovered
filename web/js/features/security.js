// Security, Roles (WebCrypto PIN), Hash-Chain Audit Log, AES-256-GCM Backup, Signed Updates & HTTPS Sync (Items 39-44)
import {
  appendAuditEntry,
  canApprove,
  decryptBackupAesGcm,
  encryptBackupAesGcm,
  hashPinWebCrypto,
  isValidPin,
  mergeSyncRecords,
  ROLES,
  roleFromCode,
  validateHttpsUrl,
  verifyAuditChain,
  verifyPinWebCrypto,
  verifySignedDataset
} from '../core/security.js';
import { appState, downloadTextFile, esc, savePersisted } from '../store/state.js';
import { showToast } from '../ui/shell.js';

let activeTab = 'roles';
let lastVerification = null;
let failedAttempts = 0;
let lockoutUntilMs = 0;

export async function recordAuditEvent(action, target, detail) {
  const entry = await appendAuditEntry(appState.auditChain, {
    actorName: appState.actorName || appState.securityConfig?.actorName || 'User',
    actorRole: appState.activeRole || 'VIEWER',
    action,
    target,
    detail
  });
  appState.auditChain = [...(appState.auditChain || []), entry];
  await savePersisted();
  return entry;
}

export function renderSecuritySection(el) {
  const role = roleFromCode(appState.activeRole);
  const pinConfigured = Boolean(appState.securityConfig?.pinHash);
  const deviceId = appState.syncConfig?.deviceId || 'web-device';

  el.innerHTML = `
    <div class="sec-wrap" style="padding:14px;display:flex;flex-direction:column;gap:12px;">
      <div class="card" style="padding:12px 14px;display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:8px;border-inline-start:4px solid ${role.code === 'SUPERVISOR' ? '#0f766e' : role.code === 'EDITOR' ? '#2563eb' : '#64748b'};">
        <div>
          <div style="font-weight:700;">🔐 الدور النشط: ${esc(role.labelAr)}</div>
          <div style="font-size:12px;color:var(--muted);">الهوية: ${esc(appState.actorName || 'غير محددة')} · الجهاز: <span class="mono">${esc(deviceId)}</span></div>
        </div>
        ${role.code !== 'VIEWER' ? `<button id="sec-lock-btn" class="btn secondary" type="button">قفل (مشاهد)</button>` : ''}
      </div>

      <div style="display:flex;gap:8px;flex-wrap:wrap;">
        <button class="chip ${activeTab === 'roles' ? 'active' : ''}" data-sec-tab="roles" type="button">الأدوار وPIN</button>
        <button class="chip ${activeTab === 'audit' ? 'active' : ''}" data-sec-tab="audit" type="button">سجل التدقيق (${appState.auditChain.length})</button>
        <button class="chip ${activeTab === 'backup' ? 'active' : ''}" data-sec-tab="backup" type="button">النسخ المشفّر</button>
        <button class="chip ${activeTab === 'sync' ? 'active' : ''}" data-sec-tab="sync" type="button">المزامنة والتحديث</button>
      </div>

      <div id="sec-tab-body"></div>
    </div>
  `;

  el.querySelectorAll('[data-sec-tab]').forEach(btn => {
    btn.onclick = () => {
      activeTab = btn.dataset.secTab;
      renderSecuritySection(el);
    };
  });
  const lockBtn = el.querySelector('#sec-lock-btn');
  if (lockBtn) {
    lockBtn.onclick = async () => {
      appState.activeRole = 'VIEWER';
      await recordAuditEvent('ROLE_LOCK', 'VIEWER', 'Downgraded session to read-only');
      showToast('تم قفل الجلسة إلى وضع المشاهد');
      renderSecuritySection(el);
    };
  }

  const body = el.querySelector('#sec-tab-body');
  if (activeTab === 'roles') renderRolesTab(body, el, pinConfigured);
  else if (activeTab === 'audit') renderAuditTab(body, el);
  else if (activeTab === 'backup') renderBackupTab(body, el);
  else renderSyncTab(body, el);
}

function renderRolesTab(body, rootEl, pinConfigured) {
  body.innerHTML = `
    <div class="card" style="padding:14px;display:flex;flex-direction:column;gap:10px;">
      <h3 style="margin:0;">${pinConfigured ? 'تبديل الدور / تسجيل الدخول' : 'الإعداد الأول: أنشئ رمز PIN للمشرف'}</h3>
      <p style="margin:0;font-size:12px;color:var(--muted);">يُشفَّر رمز PIN بـ WebCrypto (PBKDF2-SHA256 / 100,000 دورة مع ملح عشوائي) دون أي رمز افتراضي مدمج.</p>
      <label style="font-size:13px;">اسم المستخدم / المعدِّل
        <input id="sec-actor" class="input" value="${esc(appState.actorName || appState.securityConfig?.actorName || '')}" placeholder="مثال: م. أحمد" />
      </label>
      ${pinConfigured ? `
        <div style="display:flex;gap:8px;">
          <label style="display:flex;align-items:center;gap:4px;"><input type="radio" name="sec-role" value="EDITOR" checked /> محرّر</label>
          <label style="display:flex;align-items:center;gap:4px;"><input type="radio" name="sec-role" value="SUPERVISOR" /> مشرف</label>
        </div>
      ` : ''}
      <label style="font-size:13px;">${pinConfigured ? 'رمز PIN' : 'رمز PIN جديد (4–12 رقماً)'}
        <input id="sec-pin" class="input" type="password" inputmode="numeric" maxlength="12" autocomplete="off" />
      </label>
      <div style="display:flex;gap:8px;flex-wrap:wrap;">
        <button id="sec-submit-pin" class="btn primary" type="button">${pinConfigured ? 'فتح الدور' : 'حفظ رمز PIN'}</button>
      </div>
    </div>
    ${pinConfigured ? `
      <div class="card" style="padding:14px;display:flex;flex-direction:column;gap:8px;margin-top:10px;">
        <h4 style="margin:0;">تدوير رمز PIN</h4>
        <input id="sec-cur-pin" class="input" type="password" inputmode="numeric" maxlength="12" placeholder="رمز PIN الحالي" />
        <button id="sec-rotate-pin" class="btn secondary" type="button">تحديث بالرمز الجديد أعلاه</button>
      </div>
    ` : ''}
  `;

  body.querySelector('#sec-submit-pin').onclick = async () => {
    const actor = body.querySelector('#sec-actor').value.trim() || 'Supervisor';
    const pin = body.querySelector('#sec-pin').value.trim();
    if (!isValidPin(pin)) {
      showToast('رمز PIN يجب أن يكون 4 إلى 12 رقماً');
      return;
    }
    if (!pinConfigured) {
      const pinHash = await hashPinWebCrypto(pin);
      appState.securityConfig = { ...(appState.securityConfig || {}), pinHash, actorName: actor };
      appState.actorName = actor;
      appState.activeRole = 'SUPERVISOR';
      await savePersisted();
      await recordAuditEvent('PIN_BOOTSTRAP', 'SUPERVISOR', 'Initial WebCrypto PIN configured');
      showToast('تم حفظ رمز PIN وتفعيل دور المشرف');
      renderSecuritySection(rootEl);
      return;
    }
    if (Date.now() < lockoutUntilMs) {
      const sec = Math.max(1, Math.ceil((lockoutUntilMs - Date.now()) / 1000));
      showToast(`انتظر ${sec} ثانية قبل المحاولة مجدداً`);
      return;
    }
    const targetRole = body.querySelector('input[name="sec-role"]:checked')?.value || 'EDITOR';
    const ok = await verifyPinWebCrypto(pin, appState.securityConfig.pinHash);
    if (!ok) {
      failedAttempts++;
      if (failedAttempts >= 5) lockoutUntilMs = Date.now() + 30000;
      await recordAuditEvent('AUTH_FAILED', targetRole, `Attempt #${failedAttempts}`);
      showToast(lockoutUntilMs > Date.now() ? 'تم القفل المؤقت 30 ثانية بعد 5 محاولات' : 'رمز PIN غير صحيح');
      return;
    }
    failedAttempts = 0;
    lockoutUntilMs = 0;
    appState.actorName = actor;
    appState.activeRole = targetRole;
    appState.securityConfig = { ...(appState.securityConfig || {}), actorName: actor };
    await savePersisted();
    await recordAuditEvent('ROLE_UNLOCK', targetRole, 'Unlocked via WebCrypto PBKDF2 PIN');
    showToast(`تم التبديل إلى دور: ${ROLES[targetRole].labelAr}`);
    renderSecuritySection(rootEl);
  };

  const rotateBtn = body.querySelector('#sec-rotate-pin');
  if (rotateBtn) {
    rotateBtn.onclick = async () => {
      const cur = body.querySelector('#sec-cur-pin').value.trim();
      const next = body.querySelector('#sec-pin').value.trim();
      if (!isValidPin(next)) {
        showToast('أدخل رمز PIN جديد من 4 إلى 12 رقماً في الحقل أعلاه');
        return;
      }
      const ok = await verifyPinWebCrypto(cur, appState.securityConfig?.pinHash);
      if (!ok) {
        showToast('رمز PIN الحالي غير صحيح');
        return;
      }
      const pinHash = await hashPinWebCrypto(next);
      appState.securityConfig = { ...(appState.securityConfig || {}), pinHash };
      await savePersisted();
      await recordAuditEvent('PIN_UPDATED', 'security', 'PIN rotated via WebCrypto');
      showToast('تم تحديث رمز PIN بنجاح');
      renderSecuritySection(rootEl);
    };
  }
}

function renderAuditTab(body, rootEl) {
  const statusHtml = !lastVerification
    ? 'سلسلة تدقيق غير مفحوصة بعد'
    : lastVerification.valid
      ? `سلامة السلسلة: سليمة ✓ (${lastVerification.count} سجل)`
      : `⚠️ كسر في التجزئة عند السجل #${lastVerification.brokenSeq}`;
  const items = (appState.auditChain || []).slice().reverse();

  body.innerHTML = `
    <div class="card" style="padding:14px;display:flex;flex-direction:column;gap:10px;background:${lastVerification && !lastVerification.valid ? '#fee2e2' : 'var(--card)'};">
      <div style="font-weight:700;">${esc(statusHtml)}</div>
      <div style="display:flex;gap:8px;flex-wrap:wrap;">
        <button id="aud-verify" class="btn primary" type="button">تحقق من السلسلة</button>
        <button id="aud-export" class="btn secondary" type="button">تصدير JSON</button>
      </div>
    </div>
    <div style="display:flex;flex-direction:column;gap:8px;margin-top:10px;">
      ${items.length === 0 ? `<div class="card" style="padding:14px;color:var(--muted);">لا توجد أحداث تدقيق مسجّلة بعد.</div>` : ''}
      ${items.map(e => `
        <div class="card" style="padding:10px 12px;">
          <div style="display:flex;justify-content:space-between;font-weight:700;font-size:13px;">
            <span>#${e.seq} · ${esc(e.action)}</span>
            <span style="color:var(--accent);">${esc(e.actorRole)}</span>
          </div>
          <div style="font-size:12px;">${esc(e.actorName)} — ${esc(e.target)}</div>
          ${e.detail ? `<div style="font-size:12px;color:var(--muted);">${esc(e.detail)}</div>` : ''}
          <div class="mono" style="font-size:11px;color:var(--muted);margin-top:2px;">${new Date(e.timestampMs).toISOString().slice(0, 19).replace('T', ' ')} · sha:${esc(String(e.hash).slice(0, 16))}…</div>
        </div>
      `).join('')}
    </div>
  `;

  body.querySelector('#aud-verify').onclick = async () => {
    lastVerification = await verifyAuditChain(appState.auditChain);
    showToast(lastVerification.valid ? `سلسلة التدقيق سليمة (${lastVerification.count} سجل)` : `تنبيه: كسر عند #${lastVerification.brokenSeq}`);
    renderSecuritySection(rootEl);
  };
  body.querySelector('#aud-export').onclick = () => {
    downloadTextFile('dgs-zme-audit-chain.json', JSON.stringify(appState.auditChain, null, 2), 'application/json');
  };
}

function renderBackupTab(body, rootEl) {
  body.innerHTML = `
    <div class="card" style="padding:14px;display:flex;flex-direction:column;gap:10px;">
      <h3 style="margin:0;">نسخ احتياطي واستعادة مشفّرة (AES-256-GCM)</h3>
      <p style="margin:0;font-size:12px;color:var(--muted);">نفس صيغة الملف (.ptwenc) متوافقة مع تطبيق Android. الاستعادة تتطلب دور مشرف (Supervisor).</p>
      <label style="font-size:13px;">عبارة المرور (6 أحرف فأكثر)
        <input id="bk-pass" class="input" type="password" autocomplete="off" />
      </label>
      <div style="display:flex;gap:8px;flex-wrap:wrap;">
        <button id="bk-export" class="btn primary" type="button">تصدير نسخة مشفّرة</button>
        <label class="btn secondary" style="cursor:pointer;">
          استعادة من ملف (.ptwenc)
          <input id="bk-file" type="file" accept=".ptwenc,.json,application/json" style="display:none;" />
        </label>
      </div>
    </div>
  `;

  body.querySelector('#bk-export').onclick = async () => {
    const pass = body.querySelector('#bk-pass').value;
    if (pass.length < 6) {
      showToast('أدخل عبارة مرور من 6 أحرف على الأقل');
      return;
    }
    try {
      const payload = {
        schemaVersion: '1.0.0',
        exportedAtMs: Date.now(),
        permits: appState.permits,
        gasTests: appState.gasTests,
        jsaRecords: appState.jsaRecords,
        incidentReports: appState.incidentReports,
        quizAttempts: appState.quizAttempts,
        checkedItems: Array.from(appState.checkedItems || []),
        auditChain: appState.auditChain
      };
      const env = await encryptBackupAesGcm(JSON.stringify(payload), pass);
      downloadTextFile('dgs-zme-ptw-backup.ptwenc', JSON.stringify(env, null, 2), 'application/octet-stream');
      await recordAuditEvent('BACKUP_EXPORT', 'encrypted_backup', 'AES-256-GCM WebCrypto backup exported');
      showToast('تم تنزيل النسخة المشفّرة (.ptwenc)');
      renderSecuritySection(rootEl);
    } catch (err) {
      showToast(`فشل التشفير: ${err.message}`);
    }
  };

  body.querySelector('#bk-file').onchange = async e => {
    const file = e.target.files?.[0];
    if (!file) return;
    if (!canApprove(appState.activeRole)) {
      showToast('استعادة النسخة الاحتياطية تتطلب دور مشرف (Supervisor)');
      return;
    }
    const pass = body.querySelector('#bk-pass').value;
    if (!pass) {
      showToast('أدخل عبارة المرور أولاً');
      return;
    }
    try {
      const env = JSON.parse(await file.text());
      const plain = await decryptBackupAesGcm(env, pass);
      const data = JSON.parse(plain);
      if (Array.isArray(data.permits)) appState.permits = data.permits;
      if (Array.isArray(data.gasTests)) appState.gasTests = data.gasTests;
      if (Array.isArray(data.jsaRecords)) appState.jsaRecords = data.jsaRecords;
      if (Array.isArray(data.incidentReports)) appState.incidentReports = data.incidentReports;
      if (Array.isArray(data.quizAttempts)) appState.quizAttempts = data.quizAttempts;
      if (Array.isArray(data.checkedItems)) appState.checkedItems = new Set(data.checkedItems);
      if (Array.isArray(data.auditChain)) appState.auditChain = data.auditChain;
      await savePersisted();
      await recordAuditEvent('BACKUP_RESTORE', 'encrypted_backup', 'AES-256-GCM backup restored');
      showToast('تم فك التشفير واستعادة البيانات بنجاح');
      renderSecuritySection(rootEl);
    } catch (err) {
      showToast(`فشل الاستعادة: ${err.message}`);
    }
  };
}

function renderSyncTab(body, rootEl) {
  const sc = appState.securityConfig || {};
  const syncCfg = appState.syncConfig || {};
  const dsVer = appState.remoteDatasetMeta?.datasetVersion || '1.0.0';

  body.innerHTML = `
    <div class="card" style="padding:14px;display:flex;flex-direction:column;gap:8px;">
      <h3 style="margin:0;">مزامنة اختيارية (Offline-First HTTPS)</h3>
      <div style="font-size:12px;color:var(--muted);">
        ${syncCfg.url ? `آخر مزامنة: ${syncCfg.lastSyncMs ? new Date(syncCfg.lastSyncMs).toLocaleString() : 'لم تتم بعد'} · التعارضات: ${(appState.syncConflicts || []).length}` : 'الحالة: وضع العمل دون اتصال — لا يوجد خادم مزامنة مهيأ.'}
      </div>
      <input id="sy-url" class="input" placeholder="https://sync.example.com" value="${esc(syncCfg.url || '')}" />
      <div style="display:flex;gap:8px;flex-wrap:wrap;">
        <button id="sy-save" class="btn secondary" type="button">حفظ الرابط</button>
        <button id="sy-now" class="btn primary" type="button">مزامنة الآن</button>
      </div>
    </div>

    <div class="card" style="padding:14px;display:flex;flex-direction:column;gap:8px;margin-top:10px;">
      <h3 style="margin:0;">تحديث plant_data.json الموقّع (ECDSA P-256)</h3>
      <div style="font-size:12px;color:var(--muted);">الإصدار الحالي: ${esc(dsVer)}</div>
      <textarea id="sy-pub" class="input" rows="2" placeholder="المفتاح العام الموثوق (X.509 SPKI Base64)">${esc(sc.trustedPublicKeySpkiB64 || '')}</textarea>
      <div style="display:flex;gap:8px;flex-wrap:wrap;">
        <button id="sy-pub-save" class="btn secondary" type="button">حفظ المفتاح</button>
        <label class="btn primary" style="cursor:pointer;">
          استيراد تحديث موقّع (.json)
          <input id="sy-manifest" type="file" accept=".json,application/json" style="display:none;" />
        </label>
      </div>
    </div>
  `;

  body.querySelector('#sy-save').onclick = async () => {
    const url = body.querySelector('#sy-url').value.trim();
    if (url) {
      const check = validateHttpsUrl(url);
      if (!check.ok) {
        showToast(`رابط مرفوض: ${check.reason}`);
        return;
      }
    }
    appState.syncConfig = { ...(appState.syncConfig || {}), url };
    await savePersisted();
    showToast('تم حفظ رابط المزامنة الآمن');
    renderSecuritySection(rootEl);
  };

  body.querySelector('#sy-now').onclick = async () => {
    const url = (appState.syncConfig?.url || '').trim();
    if (!url) {
      showToast('وضع العمل دون اتصال — لم يُضبط خادم مزامنة HTTPS بعد');
      return;
    }
    const check = validateHttpsUrl(url);
    if (!check.ok) {
      showToast(`رابط غير مسموح: ${check.reason}`);
      return;
    }
    try {
      const base = url.replace(/\/+$/, '');
      const devId = appState.syncConfig?.deviceId || 'web-device';
      const since = appState.syncConfig?.lastSyncMs || 0;
      const res = await fetch(`${base}/sync/pull?since=${encodeURIComponent(since)}&deviceId=${encodeURIComponent(devId)}`, {
        headers: { Accept: 'application/json' }
      });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const json = await res.json();
      const merged = mergeSyncRecords([], Array.isArray(json.records) ? json.records : []);
      appState.syncConfig = { ...(appState.syncConfig || {}), lastSyncMs: json.serverTimeMs || Date.now() };
      appState.syncConflicts = [...(appState.syncConflicts || []), ...merged.conflicts];
      await savePersisted();
      await recordAuditEvent('SYNC_PULL', base, `Pulled ${merged.merged.length} records, conflicts=${merged.conflicts.length}`);
      showToast(`تمت المزامنة: ${merged.merged.length} سجل، تعارضات: ${merged.conflicts.length}`);
      renderSecuritySection(rootEl);
    } catch (err) {
      showToast(`تعذّر الاتصال بالخادم: ${err.message}`);
    }
  };

  body.querySelector('#sy-pub-save').onclick = async () => {
    if (!canApprove(appState.activeRole)) {
      showToast('تعديل المفتاح العام يتطلب دور مشرف');
      return;
    }
    const key = body.querySelector('#sy-pub').value.trim();
    appState.securityConfig = { ...(appState.securityConfig || {}), trustedPublicKeySpkiB64: key };
    await savePersisted();
    await recordAuditEvent('TRUSTED_KEY_SET', 'ecdsa_p256', key ? `Updated SPKI (${key.length} chars)` : 'Cleared');
    showToast('تم حفظ المفتاح العام الموثوق');
    renderSecuritySection(rootEl);
  };

  body.querySelector('#sy-manifest').onchange = async e => {
    const file = e.target.files?.[0];
    if (!file) return;
    if (!canApprove(appState.activeRole)) {
      showToast('تطبيق تحديث موقّع يتطلب دور مشرف');
      return;
    }
    try {
      const m = JSON.parse(await file.text());
      const res = await verifySignedDataset({
        schemaVersion: m.schemaVersion,
        datasetVersion: m.datasetVersion,
        issuedAt: m.issuedAt,
        payloadJson: m.payloadJson,
        expectedSha256: m.payloadSha256,
        signatureDerB64: m.signatureDerB64,
        trustedPublicKeySpkiB64: appState.securityConfig?.trustedPublicKeySpkiB64 || '',
        currentDatasetVersion: appState.remoteDatasetMeta?.datasetVersion || '1.0.0'
      });
      if (res.valid) {
        appState.remoteDatasetMeta = { datasetVersion: m.datasetVersion, issuedAt: m.issuedAt, verifiedAtMs: Date.now() };
        await savePersisted();
        await recordAuditEvent('DATASET_UPDATE_OK', m.datasetVersion, 'Verified ECDSA P-256 + SHA-256');
        showToast(`تم التحقق من التوقيع وتحديث الإصدار إلى ${m.datasetVersion}`);
      } else {
        await recordAuditEvent('DATASET_UPDATE_REJECTED', m.datasetVersion || 'unknown', res.reason);
        showToast(`رُفض التحديث: ${res.reason}`);
      }
      renderSecuritySection(rootEl);
    } catch (err) {
      showToast(`بيان غير صالح: ${err.message}`);
    }
  };
}

// Pure WebCrypto security engine matching app/.../core/security/SecurityEngine.kt
// Covers Items 39 (roles + PBKDF2 PIN), 40 (SHA-256 hash-chain audit), 41 (offline-first sync contract),
// 42 (ECDSA P-256 signed dataset updates), 43 (AES-256-GCM encrypted backup/restore).

export const GENESIS_HASH = '0000000000000000000000000000000000000000000000000000000000000000';
export const PBKDF2_ITERATIONS = 100000;
export const BACKUP_FORMAT = 'dgs-zme-ptw-backup';
export const BACKUP_VERSION = 1;

export const ROLES = {
  VIEWER: { code: 'VIEWER', labelAr: 'مشاهد (قراءة فقط)', labelEn: 'Viewer (Read-only)', rank: 0 },
  EDITOR: { code: 'EDITOR', labelAr: 'محرّر (ميداني)', labelEn: 'Editor (Field)', rank: 1 },
  SUPERVISOR: { code: 'SUPERVISOR', labelAr: 'مشرف (اعتماد وأمان)', labelEn: 'Supervisor (Approve & Security)', rank: 2 }
};

export function roleFromCode(code) {
  const k = String(code || '').trim().toUpperCase();
  return ROLES[k] || ROLES.VIEWER;
}

export function canEdit(roleCode) {
  return roleFromCode(roleCode).rank >= ROLES.EDITOR.rank;
}

export function canApprove(roleCode) {
  return roleFromCode(roleCode).rank >= ROLES.SUPERVISOR.rank;
}

export function isValidPin(pin) {
  const s = String(pin || '').trim();
  return /^\d{4,12}$/.test(s);
}

function getSubtle() {
  if (typeof globalThis.crypto !== 'undefined' && globalThis.crypto.subtle) {
    return globalThis.crypto.subtle;
  }
  throw new Error('WebCrypto API is unavailable in this environment');
}

function getRandomBytes(len) {
  const arr = new Uint8Array(len);
  globalThis.crypto.getRandomValues(arr);
  return arr;
}

function bytesToHex(buf) {
  return Array.from(new Uint8Array(buf))
    .map(b => b.toString(16).padStart(2, '0'))
    .join('');
}

function bytesToB64(bytes) {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let bin = '';
  for (let i = 0; i < arr.length; i++) bin += String.fromCharCode(arr[i]);
  return btoa(bin);
}

function b64ToBytes(b64) {
  const bin = atob(String(b64 || '').trim());
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function constantTimeEq(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
  return diff === 0;
}

async function pbkdf2Bytes(secret, saltBytes, iterations, byteLen) {
  const subtle = getSubtle();
  const enc = new TextEncoder();
  const baseKey = await subtle.importKey('raw', enc.encode(secret), 'PBKDF2', false, ['deriveBits']);
  const bits = await subtle.deriveBits(
    { name: 'PBKDF2', salt: saltBytes, iterations, hash: 'SHA-256' },
    baseKey,
    byteLen * 8
  );
  return new Uint8Array(bits);
}

export async function sha256Hex(text) {
  const subtle = getSubtle();
  const enc = new TextEncoder();
  const digest = await subtle.digest('SHA-256', enc.encode(String(text)));
  return bytesToHex(digest);
}

// Item 39: WebCrypto PBKDF2 PIN Hashing
export async function hashPinWebCrypto(pin, iterations = PBKDF2_ITERATIONS) {
  if (!isValidPin(pin)) throw new Error('PIN must be 4-12 digits');
  const salt = getRandomBytes(16);
  const derived = await pbkdf2Bytes(String(pin).trim(), salt, iterations, 32);
  return {
    saltB64: bytesToB64(salt),
    hashB64: bytesToB64(derived),
    iterations
  };
}

export async function verifyPinWebCrypto(pin, record) {
  if (!record || !isValidPin(pin)) return false;
  try {
    const salt = b64ToBytes(record.saltB64);
    const expected = b64ToBytes(record.hashB64);
    const actual = await pbkdf2Bytes(
      String(pin).trim(),
      salt,
      Math.max(10000, Number(record.iterations) || PBKDF2_ITERATIONS),
      expected.length
    );
    return constantTimeEq(actual, expected);
  } catch (_) {
    return false;
  }
}

// Item 40: Append-only SHA-256 Hash-Chain Audit Log
export function canonicalAuditPayload(entry) {
  return [
    entry.seq,
    entry.timestampMs,
    String(entry.actorName || '').trim(),
    String(entry.actorRole || '').trim(),
    String(entry.action || '').trim(),
    String(entry.target || '').trim(),
    String(entry.detail || '').trim(),
    entry.prevHash
  ].join('|');
}

export async function appendAuditEntry(existing, { id, actorName, actorRole, action, target, detail, timestampMs = Date.now() }) {
  const sorted = (existing || []).slice().sort((a, b) => a.seq - b.seq);
  const last = sorted.length > 0 ? sorted[sorted.length - 1] : null;
  const seq = (last ? last.seq : 0) + 1;
  const prevHash = last ? last.hash : GENESIS_HASH;
  const cleanActor = String(actorName || '').trim() || 'Anonymous';
  const role = roleFromCode(actorRole).code;
  const entry = {
    id: id || `aud_${seq}_${timestampMs}`,
    seq,
    timestampMs,
    actorName: cleanActor,
    actorRole: role,
    action: String(action || '').trim(),
    target: String(target || '').trim(),
    detail: String(detail || '').trim(),
    prevHash,
    hash: ''
  };
  entry.hash = await sha256Hex(canonicalAuditPayload(entry));
  return entry;
}

export async function verifyAuditChain(entries) {
  const ordered = (entries || []).slice().sort((a, b) => a.seq - b.seq);
  let expectedPrev = GENESIS_HASH;
  for (let i = 0; i < ordered.length; i++) {
    const entry = ordered[i];
    const expectedSeq = i + 1;
    if (entry.seq !== expectedSeq || entry.prevHash !== expectedPrev) {
      return {
        valid: false,
        count: ordered.length,
        brokenSeq: entry.seq,
        expectedHash: expectedPrev,
        actualHash: entry.prevHash
      };
    }
    const expectedHash = await sha256Hex(canonicalAuditPayload(entry));
    if (entry.hash !== expectedHash) {
      return {
        valid: false,
        count: ordered.length,
        brokenSeq: entry.seq,
        expectedHash,
        actualHash: entry.hash
      };
    }
    expectedPrev = entry.hash;
  }
  return { valid: true, count: ordered.length, brokenSeq: null };
}

// Item 43: Interoperable AES-256-GCM Encrypted Backup & Restore
export async function encryptBackupAesGcm(plaintextJson, passphrase, createdAtMs = Date.now(), iterations = PBKDF2_ITERATIONS) {
  if (String(passphrase || '').length < 6) throw new Error('Passphrase must be at least 6 characters');
  const subtle = getSubtle();
  const salt = getRandomBytes(16);
  const iv = getRandomBytes(12);
  const keyBytes = await pbkdf2Bytes(passphrase, salt, iterations, 32);
  const key = await subtle.importKey('raw', keyBytes, { name: 'AES-GCM' }, false, ['encrypt']);
  const enc = new TextEncoder();
  const cipherBuf = await subtle.encrypt({ name: 'AES-GCM', iv, tagLength: 128 }, key, enc.encode(plaintextJson));
  return {
    format: BACKUP_FORMAT,
    version: BACKUP_VERSION,
    kdf: 'PBKDF2-SHA256',
    iterations,
    saltB64: bytesToB64(salt),
    ivB64: bytesToB64(iv),
    cipherB64: bytesToB64(cipherBuf),
    createdAtMs
  };
}

export async function decryptBackupAesGcm(envelope, passphrase) {
  if (!envelope || envelope.format !== BACKUP_FORMAT || envelope.version !== BACKUP_VERSION) {
    throw new Error('Unsupported backup envelope format');
  }
  if (!passphrase) throw new Error('Passphrase required');
  const subtle = getSubtle();
  const salt = b64ToBytes(envelope.saltB64);
  const iv = b64ToBytes(envelope.ivB64);
  const cipherBytes = b64ToBytes(envelope.cipherB64);
  const iterations = Math.max(10000, Number(envelope.iterations) || PBKDF2_ITERATIONS);
  const keyBytes = await pbkdf2Bytes(passphrase, salt, iterations, 32);
  const key = await subtle.importKey('raw', keyBytes, { name: 'AES-GCM' }, false, ['decrypt']);
  const plainBuf = await subtle.decrypt({ name: 'AES-GCM', iv, tagLength: 128 }, key, cipherBytes);
  return new TextDecoder().decode(plainBuf);
}

// Item 42: Signed Remote plant_data.json Verification (ECDSA P-256)
export function compareSemver(a, b) {
  const pa = String(a || '').trim().split('.').map(x => parseInt(x, 10) || 0);
  const pb = String(b || '').trim().split('.').map(x => parseInt(x, 10) || 0);
  const len = Math.max(pa.length, pb.length);
  for (let i = 0; i < len; i++) {
    const va = pa[i] || 0;
    const vb = pb[i] || 0;
    if (va !== vb) return va < vb ? -1 : 1;
  }
  return 0;
}

function derToRawEcdsaP256(der) {
  // WebCrypto ECDSA verify expects IEEE P1363 (64-byte r||s); Java outputs ASN.1 DER
  if (der.length === 64) return der;
  if (der[0] !== 0x30) return der;
  let idx = 2;
  if (der[1] & 0x80) idx = 2 + (der[1] & 0x7f);
  if (der[idx] !== 0x02) throw new Error('Invalid DER signature');
  const rLen = der[idx + 1];
  const r = der.slice(idx + 2, idx + 2 + rLen);
  idx = idx + 2 + rLen;
  if (der[idx] !== 0x02) throw new Error('Invalid DER signature');
  const sLen = der[idx + 1];
  const s = der.slice(idx + 2, idx + 2 + sLen);
  const out = new Uint8Array(64);
  out.set(r.length > 32 ? r.slice(r.length - 32) : r, 32 - Math.min(32, r.length));
  out.set(s.length > 32 ? s.slice(s.length - 32) : s, 64 - Math.min(32, s.length));
  return out;
}

export async function verifySignedDataset({
  schemaVersion,
  datasetVersion,
  issuedAt,
  payloadJson,
  expectedSha256,
  signatureDerB64,
  trustedPublicKeySpkiB64,
  currentDatasetVersion = '1.0.0'
}) {
  if (!trustedPublicKeySpkiB64) return { valid: false, reason: 'Trusted public key is not configured' };
  if (!signatureDerB64 || !expectedSha256) return { valid: false, reason: 'Manifest is missing signature or digest' };
  if (compareSemver(datasetVersion, currentDatasetVersion) < 0) {
    return { valid: false, reason: `Rejected downgrade version (${datasetVersion} < ${currentDatasetVersion})` };
  }
  const actualSha = await sha256Hex(payloadJson);
  if (actualSha.toLowerCase() !== String(expectedSha256).trim().toLowerCase()) {
    return { valid: false, reason: 'Payload SHA-256 mismatch', datasetVersion, computedSha256: actualSha };
  }
  try {
    const subtle = getSubtle();
    const pubKeyBytes = b64ToBytes(trustedPublicKeySpkiB64);
    const pubKey = await subtle.importKey(
      'spki',
      pubKeyBytes,
      { name: 'ECDSA', namedCurve: 'P-256' },
      false,
      ['verify']
    );
    const rawSig = derToRawEcdsaP256(b64ToBytes(signatureDerB64));
    const msg = new TextEncoder().encode(`${schemaVersion}|${datasetVersion}|${issuedAt}|${actualSha.toLowerCase()}`);
    const ok = await subtle.verify({ name: 'ECDSA', hash: 'SHA-256' }, pubKey, rawSig, msg);
    return ok
      ? { valid: true, reason: 'Signature and SHA-256 verified', datasetVersion, computedSha256: actualSha }
      : { valid: false, reason: 'Invalid ECDSA P-256 signature', datasetVersion, computedSha256: actualSha };
  } catch (err) {
    return { valid: false, reason: err.message || 'Signature verification failed', datasetVersion, computedSha256: actualSha };
  }
}

// Item 41: Offline-First Sync Contract & Deterministic Conflict Resolution
export function mergeSyncRecords(localRecords, remoteRecords) {
  const map = new Map();
  const conflicts = [];
  for (const r of localRecords || []) {
    map.set(`${r.entityType}:${r.id}`, r);
  }
  for (const rem of remoteRecords || []) {
    const key = `${rem.entityType}:${rem.id}`;
    const loc = map.get(key);
    if (!loc) {
      map.set(key, rem);
      continue;
    }
    if (loc.payloadJson === rem.payloadJson && Boolean(loc.deleted) === Boolean(rem.deleted)) {
      if (rem.updatedAtMs > loc.updatedAtMs) map.set(key, rem);
      continue;
    }
    const locRank = roleFromCode(loc.actorRole).rank;
    const remRank = roleFromCode(rem.actorRole).rank;
    let winner, loser, reason;
    if (rem.updatedAtMs > loc.updatedAtMs) {
      winner = rem; loser = loc; reason = 'Newer timestamp (LWW)';
    } else if (loc.updatedAtMs > rem.updatedAtMs) {
      winner = loc; loser = rem; reason = 'Newer timestamp (LWW)';
    } else if (remRank > locRank) {
      winner = rem; loser = loc; reason = 'Supervisor priority tie-break';
    } else if (locRank > remRank) {
      winner = loc; loser = rem; reason = 'Supervisor priority tie-break';
    } else if (String(rem.deviceId) >= String(loc.deviceId)) {
      winner = rem; loser = loc; reason = 'Deterministic deviceId tie-break';
    } else {
      winner = loc; loser = rem; reason = 'Deterministic deviceId tie-break';
    }
    map.set(key, winner);
    conflicts.push({
      id: winner.id,
      entityType: winner.entityType,
      winnerDeviceId: winner.deviceId,
      loserDeviceId: loser.deviceId,
      winnerUpdatedAtMs: winner.updatedAtMs,
      loserUpdatedAtMs: loser.updatedAtMs,
      losingPayloadJson: loser.payloadJson,
      reason
    });
  }
  return {
    merged: Array.from(map.values()).sort((a, b) => a.updatedAtMs - b.updatedAtMs),
    conflicts
  };
}

export function validateHttpsUrl(rawUrl) {
  const trimmed = String(rawUrl || '').trim();
  if (!trimmed) return { ok: false, reason: 'URL is empty' };
  let u;
  try {
    u = new URL(trimmed);
  } catch (_) {
    return { ok: false, reason: 'Malformed URL' };
  }
  if (u.protocol !== 'https:') return { ok: false, reason: 'Only HTTPS URLs are permitted' };
  const host = u.hostname.toLowerCase();
  if (host === 'localhost' || host.endsWith('.local') || host === '169.254.169.254' || host === '::1') {
    return { ok: false, reason: 'Local or metadata hosts are blocked' };
  }
  const m = host.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/);
  if (m) {
    const o = m.slice(1).map(Number);
    if (o.some(x => x < 0 || x > 255)) return { ok: false, reason: 'Invalid IP address' };
    if (
      o[0] === 10 ||
      o[0] === 127 ||
      o[0] === 0 ||
      (o[0] === 169 && o[1] === 254) ||
      (o[0] === 172 && o[1] >= 16 && o[1] <= 31) ||
      (o[0] === 192 && o[1] === 168)
    ) {
      return { ok: false, reason: 'Private network IP addresses are blocked' };
    }
  }
  return { ok: true, reason: 'OK' };
}

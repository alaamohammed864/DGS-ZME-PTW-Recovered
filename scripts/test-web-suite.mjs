// Comprehensive zero-dependency Node test suite for DGS ZME PTW Web (Item 45)
// Run via: node scripts/test-web-suite.mjs  (or node --test scripts/test-web-suite.mjs)
import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import * as math from '../web/js/core/math.js';
import { validateDatasets } from '../web/js/core/validator.js';
import { parseRouteHash, buildZoneDeepLink } from '../web/js/core/router.js';
import { createDiagnosticsStore } from '../web/js/core/diagnostics.js';

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const readJson = rel => JSON.parse(fs.readFileSync(path.join(rootDir, rel), 'utf8'));

describe('Dataset Validator', () => {
  it('accepts shared/plant_data.json and shared/photos.json', () => {
    const plant = readJson('shared/plant_data.json');
    const photos = readJson('shared/photos.json');
    const report = validateDatasets(plant, photos);
    assert.equal(report.isValid, true, report.errors.join('; '));
    assert.equal(report.schemaVersion, '1.0.0');
  });

  it('rejects invalid schemaVersion, unknown type, and bad polygon color', () => {
    const badPlant = {
      schemaVersion: 'invalid',
      types: { process: ['Process', '#123456'] },
      zones: [{ id: 1, type: 'ghost' }],
      zonePolygons: { 1: { c: 'red', p: [[0, 0]] } },
      equipment: [{ areaId: 99 }]
    };
    const report = validateDatasets(badPlant, { schemaVersion: '1.0.0', zonePhotos: {} });
    assert.equal(report.isValid, false);
    assert.ok(report.errors.some(e => e.includes('schemaVersion')));
    assert.ok(report.errors.some(e => e.includes('unknown type') || e.includes('ghost')));
  });
});

describe('Hash Router', () => {
  it('parses zone and section hashes safely', () => {
    assert.deepEqual(parseRouteHash('#/zone/12'), { type: 'zone', zoneId: 12 });
    assert.deepEqual(parseRouteHash('#zone/20'), { type: 'zone', zoneId: 20 });
    assert.deepEqual(parseRouteHash('#/section/audit'), { type: 'section', sectionId: 'audit' });
    assert.equal(parseRouteHash('#/unknown/path'), null);
    assert.equal(parseRouteHash(''), null);
    assert.equal(buildZoneDeepLink(12), '#/zone/12');
  });
});

describe('i18n Key Parity', () => {
  it('keeps identical top-level and section keys across ar.json and en.json', () => {
    const ar = readJson('web/i18n/ar.json');
    const en = readJson('web/i18n/en.json');
    assert.deepEqual(Object.keys(ar).sort(), Object.keys(en).sort());
    assert.deepEqual(Object.keys(ar.sections).sort(), Object.keys(en.sections).sort());
  });
});

describe('Diagnostics Store', () => {
  it('enforces bounded ring buffer, persists crashes, and exports valid JSON', () => {
    let saved = null;
    const store = createDiagnosticsStore({
      maxEntries: 3,
      persist: payload => { saved = payload; }
    });
    store.info('GPS', 'e1');
    store.warn('GPS', 'e2');
    store.error('DB', 'e3');
    store.info('App', 'e4');

    const entries = store.getEntries();
    assert.equal(entries.length, 3);
    assert.equal(entries[0].msg, 'e2');
    assert.equal(entries[2].msg, 'e4');

    store.recordCrash('TypeError', 'Cannot read foo', 'at main.js:12');
    const parsed = JSON.parse(store.buildJsonReport());
    assert.equal(parsed.platform, 'web');
    assert.equal(parsed.lastCrash.type, 'TypeError');
    assert.equal(parsed.lastCrash.message, 'Cannot read foo');
    assert.ok(saved.lastCrash !== null);
    assert.ok(store.buildTextReport().includes('LAST CRASH'));

    store.clear();
    assert.equal(store.getEntries().length, 0);
    assert.equal(store.getLastCrash(), null);
  });
});

describe('Pure Math Utilities', () => {
  it('computes UTM 38N, GPX XML, and quoted CSV parsing', () => {
    const utm = math.toUtm(30.4131707, 47.6091658);
    assert.equal(utm.zone, 38);
    assert.ok(utm.easting > 700000 && utm.easting < 800000);
    assert.ok(utm.northing > 3360000 && utm.northing < 3375000);

    const gpx = math.buildGpxXml([
      { timeMs: 1700000000000, lat: 30.4131707, lon: 47.6091658, accMeters: 5 }
    ], 'ptw_track');
    assert.ok(gpx.includes('<gpx'));
    assert.ok(gpx.includes('lat="30.4131707"'));

    const rows = math.parseCsv('POS,Tag,Desc,Area\n1,V-101,"Separator, HP",20\n');
    assert.equal(rows.length, 2);
    assert.equal(rows[1][2], 'Separator, HP');
  });
});

describe('PWA Manifest & Service Worker Assets', () => {
  it('validates manifest.webmanifest fields and sw.js shell asset existence', () => {
    const manifest = readJson('web/manifest.webmanifest');
    assert.ok(manifest.short_name);
    assert.equal(manifest.display, 'standalone');
    assert.ok(Array.isArray(manifest.icons) && manifest.icons.length > 0);
    for (const icon of manifest.icons) {
      assert.ok(fs.existsSync(path.join(rootDir, 'web', icon.src)), `Missing icon ${icon.src}`);
    }

    const swSrc = fs.readFileSync(path.join(rootDir, 'web/sw.js'), 'utf8');
    const match = swSrc.match(/const SHELL_ASSETS = \[([\s\S]*?)\];/);
    assert.ok(match, 'SHELL_ASSETS list not found in web/sw.js');
    const paths = [...match[1].matchAll(/'(\.\/[^']*)'/g)].map(m => m[1]);
    assert.ok(paths.length > 10);
    for (const rel of paths) {
      const target = rel === './' ? 'index.html' : rel.slice(2);
      assert.ok(fs.existsSync(path.join(rootDir, 'web', target)), `SW asset missing: ${rel}`);
    }
  });
});

describe('Phase (ج): Map & GPS Pure Math', () => {
  it('flags calibration outlier point accurately', () => {
    const baseLat = 30.4131707;
    const baseLon = 47.6091658;
    const dLat100m = 100 / 111320;
    const pts = [
      { wx: 1800, wy: 1800, lat: baseLat, lon: baseLon },
      { wx: 1800, wy: 1618.7, lat: baseLat + dLat100m, lon: baseLon },
      { wx: 1981.3, wy: 1800, lat: baseLat, lon: baseLon + dLat100m / Math.cos((baseLat * Math.PI) / 180) },
      { wx: 2100, wy: 1900, lat: baseLat + dLat100m * 3, lon: baseLon }
    ];
    const analysis = math.analyzeCalibration(pts);
    assert.ok(analysis.transform);
    assert.ok(analysis.rmsMeters > 20);
    assert.ok(analysis.outlierIndices.includes(3));
  });

  it('classifies GPS confidence, nearest muster point, downwind flare, and hysteresis', () => {
    assert.equal(math.gpsConfidence(5, 1000).level, 'EXCELLENT');
    assert.equal(math.gpsConfidence(15, 1000).level, 'GOOD');
    assert.equal(math.gpsConfidence(35, 1000).level, 'FAIR');
    assert.equal(math.gpsConfidence(80, 1000).isWeakOrStale, true);
    assert.equal(math.gpsConfidence(5, 25000).isWeakOrStale, true);

    const mp1 = math.nearestMusterPoint(1875.7, 1756.0, null);
    assert.equal(mp1.point.id, 'MP-1');
    assert.equal(math.nearestMusterPoint(1967, 2100, null).point.id, 'MP-2');

    assert.equal(math.isDownwindOfFlare(math.FLARE_ZONE_26_WX, math.FLARE_ZONE_26_WY + 180, 0, null), true);
    assert.equal(math.isDownwindOfFlare(math.FLARE_ZONE_26_WX, math.FLARE_ZONE_26_WY + 180, 180, null), false);

    let st = { activeKey: '', pendingKey: '', pendingHits: 0, missCount: 0 };
    st = math.stepHazardHysteresis(st, '26:2', 2, 3);
    assert.equal(st.activeKey, '');
    st = math.stepHazardHysteresis(st, '26:2', 2, 3);
    assert.equal(st.activeKey, '26:2');
    st = math.stepHazardHysteresis(st, '', 2, 3);
    st = math.stepHazardHysteresis(st, '', 2, 3);
    assert.equal(st.activeKey, '26:2');
    st = math.stepHazardHysteresis(st, '', 2, 3);
    assert.equal(st.activeKey, '');
  });
});

describe('Phase (د): Permits, SIMOPS, Gas, QR & Quiz', () => {
  it('detects SIMOPS conflicts, gas thresholds, checklist completion, and quiz bank validity', async () => {
    const se = await import('../web/js/core/safetyEngine.js');
    const qr = await import('../web/js/core/qrEncoder.js');

    const conflicts = se.evaluateSimops([
      { id: '1', permitNo: 'P1', type: 'HOT_WORK', areaId: 17, status: 'ACTIVE' },
      { id: '2', permitNo: 'P2', type: 'CONFINED_SPACE', areaId: 17, status: 'APPROVED' },
      { id: '3', permitNo: 'P3', type: 'HOT_WORK', areaId: 17, status: 'DRAFT' }
    ], { 17: [20, 23] });
    assert.equal(conflicts.length, 1);
    assert.equal(conflicts[0].severity, 'CRITICAL');

    assert.equal(se.evaluateGasReading(20.9, 0, 0, 0).level, 'SAFE');
    assert.equal(se.evaluateGasReading(20.9, 5, 0, 0).level, 'WARNING');
    assert.equal(se.evaluateGasReading(20.9, 0, 12, 0).level, 'DANGER');
    assert.equal(se.evaluateGasReading(18.5, 0, 0, 0).level, 'DANGER');

    const hwKeys = se.checklistForType('HOT_WORK').map(i => i.key);
    assert.equal(se.isChecklistComplete({ type: 'HOT_WORK', checkedKeys: [] }), false);
    assert.equal(se.isChecklistComplete({ type: 'HOT_WORK', checkedKeys: hwKeys }), true);

    assert.deepEqual(se.scoreQuizAttempt(4, 5, 80), { percent: 80, passed: true });
    assert.deepEqual(se.scoreQuizAttempt(3, 5, 80), { percent: 60, passed: false });

    const svg = qr.qrToSvg('#/zone/12', 120);
    assert.ok(svg.includes('<svg') && svg.includes('<rect'));
    const mat = qr.encodeQr('dgszme://zone/12');
    assert.equal(mat.length, 25);
    assert.equal(mat[0][0], true);
    assert.equal(mat[mat.length - 8][8], true);

    const qb = JSON.parse(fs.readFileSync(path.join(rootDir, 'shared', 'quiz_bank.json'), 'utf8'));
    assert.ok(qb.levels.length === 3 && qb.questions.length >= 15);
  });
});

describe('Phase (هـ): Security, Hash Chain, AES-GCM, ECDSA, Sync & Headers', () => {
  it('verifies WebCrypto PIN hashing, hash chain tamper detection, AES-GCM backup, ECDSA P-256, LWW sync, and CSP/SRI', async () => {
    const sec = await import('../web/js/core/security.js');

    const p1 = await sec.hashPinWebCrypto('5192', 10000);
    const p2 = await sec.hashPinWebCrypto('5192', 10000);
    assert.notEqual(p1.saltB64, p2.saltB64);
    assert.equal(await sec.verifyPinWebCrypto('5192', p1), true);
    assert.equal(await sec.verifyPinWebCrypto('5193', p1), false);

    const e1 = await sec.appendAuditEntry([], { id: 'a1', actorName: 'Ali', actorRole: 'EDITOR', action: 'CREATE', target: 'P1', detail: 'Hot', timestampMs: 1000 });
    const e2 = await sec.appendAuditEntry([e1], { id: 'a2', actorName: 'Sara', actorRole: 'SUPERVISOR', action: 'APPROVE', target: 'P1', detail: 'OK', timestampMs: 2000 });
    assert.equal(e1.prevHash, sec.GENESIS_HASH);
    assert.equal(e2.prevHash, e1.hash);
    assert.equal((await sec.verifyAuditChain([e1, e2])).valid, true);
    assert.equal((await sec.verifyAuditChain([{ ...e1, detail: 'tampered' }, e2])).brokenSeq, 1);

    const plain = JSON.stringify({ permits: [{ id: 'p1', title: 'Test' }] });
    const env = await sec.encryptBackupAesGcm(plain, 'StrongPass#1', 12345, 10000);
    assert.equal(await sec.decryptBackupAesGcm(env, 'StrongPass#1'), plain);
    await assert.rejects(() => sec.decryptBackupAesGcm(env, 'WrongPass#2'));

    // ECDSA P-256 signature verification & anti-downgrade
    const kp = await globalThis.crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
    const spki = new Uint8Array(await globalThis.crypto.subtle.exportKey('spki', kp.publicKey));
    const pubB64 = Buffer.from(spki).toString('base64');
    const payload = '{"schemaVersion":"1.0.0","zones":[]}';
    const sha = await sec.sha256Hex(payload);
    const msg = new TextEncoder().encode(`1.0.0|1.2.0|2026-12-18T12:00:00Z|${sha}`);
    const sigRaw = new Uint8Array(await globalThis.crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, kp.privateKey, msg));
    const sigB64 = Buffer.from(sigRaw).toString('base64');
    assert.equal((await sec.verifySignedDataset({
      schemaVersion: '1.0.0', datasetVersion: '1.2.0', issuedAt: '2026-12-18T12:00:00Z',
      payloadJson: payload, expectedSha256: sha, signatureDerB64: sigB64, trustedPublicKeySpkiB64: pubB64, currentDatasetVersion: '1.1.0'
    })).valid, true);
    assert.equal((await sec.verifySignedDataset({
      schemaVersion: '1.0.0', datasetVersion: '1.0.0', issuedAt: '2026-12-18T12:00:00Z',
      payloadJson: payload, expectedSha256: sha, signatureDerB64: sigB64, trustedPublicKeySpkiB64: pubB64, currentDatasetVersion: '1.1.0'
    })).valid, false);

    // LWW sync conflict resolution
    const m = sec.mergeSyncRecords(
      [{ id: 'p1', entityType: 'permit', updatedAtMs: 100, actorRole: 'EDITOR', deviceId: 'a', payloadJson: '{"s":"DRAFT"}' }],
      [{ id: 'p1', entityType: 'permit', updatedAtMs: 100, actorRole: 'SUPERVISOR', deviceId: 'b', payloadJson: '{"s":"APPROVED"}' }]
    );
    assert.equal(m.merged[0].payloadJson, '{"s":"APPROVED"}');
    assert.equal(m.conflicts.length, 1);

    // HTTPS-only URL guard
    assert.equal(sec.validateHttpsUrl('https://sync.example.com').ok, true);
    assert.equal(sec.validateHttpsUrl('http://sync.example.com').ok, false);
    assert.equal(sec.validateHttpsUrl('https://127.0.0.1/sync').ok, false);
    assert.equal(sec.validateHttpsUrl('https://169.254.169.254/latest').ok, false);

    // Verify CSP header in vercel.json and SRI manifest + index.html integrity
    const vercel = JSON.parse(fs.readFileSync(path.join(rootDir, 'vercel.json'), 'utf8'));
    const allHdrs = vercel.headers.flatMap(h => h.headers.map(x => x.key));
    assert.ok(allHdrs.includes('Content-Security-Policy'));
    assert.ok(allHdrs.includes('Strict-Transport-Security'));
    const sri = JSON.parse(fs.readFileSync(path.join(rootDir, 'web', 'sri-manifest.json'), 'utf8'));
    assert.equal(sri.algorithm, 'sha384');
    const html = fs.readFileSync(path.join(rootDir, 'web', 'index.html'), 'utf8');
    assert.ok(html.includes('integrity="sha384-'));
  });
});

describe('Phase (ب2): GLB Engine, 169 Mapping, LOD & Layers', () => {
  it('validates 169-item glb_mapping.json, models_manifest.json, GLB binary inspection, LOD & layers', async () => {
    const glb = await import('../web/js/core/glbEngine.js');
    const mapping = JSON.parse(fs.readFileSync(path.join(rootDir, 'shared', 'models', 'glb_mapping.json'), 'utf8'));
    const manifest = JSON.parse(fs.readFileSync(path.join(rootDir, 'shared', 'models', 'models_manifest.json'), 'utf8'));
    assert.equal(mapping.equipmentCount, 169);
    assert.equal(mapping.mappings.length, 169);
    assert.equal(manifest.totalZones, 29);

    // Build minimal synthetic binary GLB with Draco extension
    const jsonText = JSON.stringify({
      asset: { version: '2.0' },
      extensionsUsed: ['KHR_draco_mesh_compression'],
      nodes: [{ name: mapping.mappings[0].nodeName }],
      meshes: [{ primitives: [{}] }]
    });
    const raw = new TextEncoder().encode(jsonText);
    const pad = (4 - (raw.length % 4)) % 4;
    const jsonBuf = new Uint8Array(raw.length + pad);
    jsonBuf.fill(0x20);
    jsonBuf.set(raw);
    const total = 12 + 8 + jsonBuf.length;
    const glbBuf = new Uint8Array(total);
    const dv = new DataView(glbBuf.buffer);
    dv.setUint32(0, glb.GLB_MAGIC, true);
    dv.setUint32(4, 2, true);
    dv.setUint32(8, total, true);
    dv.setUint32(12, jsonBuf.length, true);
    dv.setUint32(16, glb.CHUNK_JSON, true);
    glbBuf.set(jsonBuf, 20);

    const insp = glb.inspectGlbBuffer(glbBuf, mapping.mappings);
    assert.equal(insp.valid, true);
    assert.equal(insp.hasDraco, true);
    assert.deepEqual(insp.matchedEquipmentIndices, [mapping.mappings[0].eqIndex]);

    assert.equal(glb.detectAutoQualityTier(2, 2), 'LOW');
    assert.equal(glb.detectAutoQualityTier(8, 8), 'HIGH');
    assert.equal(glb.selectLodForDistance(100, 'HIGH'), 'lod0');
    assert.equal(glb.selectLodForDistance(400, 'MEDIUM'), 'lod2');
    assert.equal(glb.classifyEquipmentLayer('FIRE-01', 'DELUGE'), 'SAFETY');
    assert.equal(glb.riskColorHex(29, 'H2S'), '#DC2626');
    assert.equal(glb.permitStatusColorHex('ACTIVE'), '#EA580C');
  });
});



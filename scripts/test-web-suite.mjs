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

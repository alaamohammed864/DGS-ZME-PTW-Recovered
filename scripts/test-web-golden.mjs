// Verifies Web ES modules (core/math.js + core/validator.js) against shared/golden/math_vectors.json
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import * as math from '../web/js/core/math.js';
import { validateDatasets } from '../web/js/core/validator.js';

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const vectors = JSON.parse(fs.readFileSync(path.join(rootDir, 'shared/golden/math_vectors.json'), 'utf8'));
const plantData = JSON.parse(fs.readFileSync(path.join(rootDir, 'shared/plant_data.json'), 'utf8'));
const photosData = JSON.parse(fs.readFileSync(path.join(rootDir, 'shared/photos.json'), 'utf8'));

// Normalize zonePolygons ids like web bootstrap does
for (const [k, zp] of Object.entries(plantData.zonePolygons)) zp.id = Number(k);

// 1. Validate datasets
const report = validateDatasets(plantData, photosData);
assert.equal(report.isValid, true, `Validation errors: ${report.errors.join(', ')}`);

// 2. ENU
for (const c of vectors.enu) {
  const [ex, ey] = math.enu(c.input.lat, c.input.lon, c.input.originLat, c.input.originLon);
  assert.ok(Math.abs(ex - c.expected[0]) < 1e-6, `enu x mismatch: ${ex} vs ${c.expected[0]}`);
  assert.ok(Math.abs(ey - c.expected[1]) < 1e-6, `enu y mismatch: ${ey} vs ${c.expected[1]}`);
}

// 3. Distance
for (const c of vectors.distanceMeters) {
  const d = math.distanceMeters(c.input.lat1, c.input.lon1, c.input.lat2, c.input.lon2);
  assert.ok(Math.abs(d - c.expected) < 1e-6, `distance mismatch: ${d} vs ${c.expected}`);
}

// 4. Helmert calibration
const tf = math.solveCalibration(vectors.helmert.calibrationPoints);
assert.ok(tf, 'Expected non-null Helmert transform');
const expTf = vectors.helmert.expectedTransform;
assert.ok(Math.abs(tf.p - expTf.p) < 1e-6);
assert.ok(Math.abs(tf.q - expTf.q) < 1e-6);
assert.ok(Math.abs(tf.tx - expTf.tx) < 1e-6);
assert.ok(Math.abs(tf.ty - expTf.ty) < 1e-6);
assert.ok(Math.abs(tf.errorMeters - expTf.errorMeters) < 1e-6);
const [wx, wy] = math.toWorld(vectors.helmert.sampleQuery.lat, vectors.helmert.sampleQuery.lon, tf);
assert.ok(Math.abs(wx - vectors.helmert.expectedWorld[0]) < 1e-6);
assert.ok(Math.abs(wy - vectors.helmert.expectedWorld[1]) < 1e-6);

// 5. UTM sanity check for Basra/ZME plant location (~30.41N, 47.61E => UTM zone 38N)
const utm = math.toUtm(30.4131707, 47.6091658);
assert.equal(utm.zone, 38);
assert.ok(utm.easting > 700000 && utm.easting < 800000, `Unexpected easting ${utm.easting}`);
assert.ok(utm.northing > 3360000 && utm.northing < 3375000, `Unexpected northing ${utm.northing}`);

// 6. Polygon area
for (const c of vectors.polygonArea) {
  assert.ok(Math.abs(math.polygonArea(c.input) - c.expected) < 1e-6);
}

// 7. Equipment type audit
for (const c of vectors.auditEquipmentType) {
  assert.equal(math.auditEquipmentType(c.input.tag, c.input.desc), c.expected);
}

// 8. zoneAt
for (const c of vectors.zoneAt) {
  if ('expectedZoneId' in c) {
    assert.equal(math.zoneAt(c.input.wx, c.input.wy, plantData.zonePolygons), c.expectedZoneId);
  }
}

// 9. SAT overlaps baseline
assert.equal(
  math.computeOverlapCount(plantData.models3d, vectors.satOverlapCount.gap),
  vectors.satOverlapCount.expectedBaselineOverlaps
);

console.log(
  `OK: Web golden vectors & validator passed (schemaVersion=${report.schemaVersion}, warnings=${report.warnings.length}, overlaps=${vectors.satOverlapCount.expectedBaselineOverlaps}, utm=${utm.zone}N)`
);

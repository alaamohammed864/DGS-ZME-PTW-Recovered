#!/usr/bin/env node
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.resolve(__dirname, '..');
const sharedDir = path.join(rootDir, 'shared');

const errors = [];
const assert = (cond, msg) => {
  if (!cond) errors.push(msg);
};

const HEX_RE = /^#[0-9a-fA-F]{6}$/;
const SEMVER_RE = /^\d+\.\d+\.\d+$/;
const PHOTO_ID_RE = /^[a-z0-9_]+$/;

function loadJson(filePath) {
  return JSON.parse(fs.readFileSync(filePath, 'utf8'));
}

// 1. Validate plant_data.json
const plantPath = path.join(sharedDir, 'plant_data.json');
assert(fs.existsSync(plantPath), 'Missing shared/plant_data.json');
const plant = loadJson(plantPath);

assert(typeof plant.schemaVersion === 'string' && SEMVER_RE.test(plant.schemaVersion), 'plant_data.schemaVersion must be semver (e.g., 1.0.0)');

const requiredPlantKeys = [
  'types', 'checklists', 'zones', 'equipment', 'areaRef', 'riskSteps',
  'riskReferences', 'zoneSurvey', 'zoneDesc', 'zonePolygons', 'models3d',
  'nn', 'buildings1', 'photoRacks', 'pipes', 'safetySigns', 'pagaTags',
  'hazards', 'translations'
];
for (const k of requiredPlantKeys) {
  assert(k in plant, `plant_data.json missing required key: ${k}`);
}

const zoneIds = new Set();
for (const z of plant.zones || []) {
  assert(Number.isInteger(z.id) && z.id >= 1, `Invalid zone id: ${z.id}`);
  assert(!zoneIds.has(z.id), `Duplicate zone id: ${z.id}`);
  zoneIds.add(z.id);
  assert(z.type in plant.types, `Zone ${z.id} references unknown type "${z.type}"`);
  assert(typeof z.nameAr === 'string' && z.nameAr.length > 0, `Zone ${z.id} missing nameAr`);
}

for (const [tKey, tVal] of Object.entries(plant.types || {})) {
  assert(Array.isArray(tVal) && tVal.length === 2, `types.${tKey} must be [colorHex, labelAr]`);
  assert(HEX_RE.test(tVal[0]), `types.${tKey} invalid hex color: ${tVal[0]}`);
}

for (const [zid, poly] of Object.entries(plant.zonePolygons || {})) {
  assert(zoneIds.has(Number(zid)), `zonePolygons.${zid} has no matching zone`);
  assert(HEX_RE.test(poly.c), `zonePolygons.${zid} invalid hex color: ${poly.c}`);
  assert(Array.isArray(poly.p) && poly.p.length >= 3, `zonePolygons.${zid} needs >= 3 points`);
  assert(Array.isArray(poly.l) && poly.l.length === 2, `zonePolygons.${zid} needs labelPos [x,z]`);
}

for (const eq of plant.equipment || []) {
  assert(Number.isInteger(eq.index) && eq.index >= 0, `Equipment invalid index: ${eq.index}`);
  assert(zoneIds.has(eq.areaId), `Equipment POS ${eq.pos} references invalid areaId ${eq.areaId}`);
  assert(typeof eq.pos === 'string' && eq.pos.length > 0, `Equipment ${eq.index} missing pos`);
  assert(typeof eq.tag === 'string' && eq.tag.length > 0, `Equipment ${eq.index} missing tag`);
}

for (const [i, m] of (plant.models3d || []).entries()) {
  assert(Number.isInteger(m.type) && m.type >= 0 && m.type <= 11, `models3d[${i}] invalid type: ${m.type}`);
  assert(typeof m.x === 'number' && typeof m.z === 'number', `models3d[${i}] invalid coordinates`);
}

// 2. Validate photos.json + verify physical asset files
const photosPath = path.join(sharedDir, 'photos.json');
assert(fs.existsSync(photosPath), 'Missing shared/photos.json');
const photos = loadJson(photosPath);

assert(typeof photos.schemaVersion === 'string' && SEMVER_RE.test(photos.schemaVersion), 'photos.schemaVersion must be semver');

let totalPhotoRefs = 0;
function checkPhotoItem(scope, item) {
  assert(item && typeof item.f === 'string' && PHOTO_ID_RE.test(item.f), `${scope}: invalid photo id "${item?.f}"`);
  if (!item?.f) return;
  totalPhotoRefs++;
  const thumb = path.join(sharedDir, 'photos', 'thumb', `${item.f}.webp`);
  const full = path.join(sharedDir, 'photos', 'full', `${item.f}.webp`);
  assert(fs.existsSync(thumb), `${scope}: missing thumb asset ${item.f}.webp`);
  assert(fs.existsSync(full), `${scope}: missing full asset ${item.f}.webp`);
}

for (const [zid, arr] of Object.entries(photos.zonePhotos || {})) {
  assert(zoneIds.has(Number(zid)), `zonePhotos.${zid} has no matching zone`);
  assert(Array.isArray(arr), `zonePhotos.${zid} must be an array`);
  arr.forEach((it, idx) => checkPhotoItem(`zonePhotos.${zid}[${idx}]`, it));
}

for (const [key, gal] of Object.entries(photos.interZoneGalleries || {})) {
  assert(typeof gal.title === 'string' && gal.title.length > 0, `interZoneGalleries.${key} missing title`);
  assert(typeof gal.relation === 'string' && gal.relation.length > 0, `interZoneGalleries.${key} missing relation`);
  (gal.photos || []).forEach((it, idx) => checkPhotoItem(`interZoneGalleries.${key}[${idx}]`, it));
}

// 3. Verify plant_map.png
assert(fs.existsSync(path.join(sharedDir, 'plant_map.png')), 'Missing shared/plant_map.png');

// 4. Verify schemas & golden vectors parse cleanly
for (const rel of ['schemas/plant_data.schema.json', 'schemas/photos.schema.json', 'golden/math_vectors.json']) {
  const full = path.join(sharedDir, rel);
  assert(fs.existsSync(full), `Missing shared/${rel}`);
  if (fs.existsSync(full)) loadJson(full);
}

if (errors.length > 0) {
  console.error(`Validation FAILED (${errors.length} error(s)):`);
  errors.forEach((e) => console.error(`  - ${e}`));
  process.exit(1);
}

console.log(
  `OK: schemaVersion=${plant.schemaVersion}, zones=${plant.zones.length}, equipment=${plant.equipment.length}, models3d=${plant.models3d.length}, photoRefs=${totalPhotoRefs}, interGalleries=${Object.keys(photos.interZoneGalleries).length}`
);

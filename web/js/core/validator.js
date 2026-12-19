// Runtime schema & referential integrity validator for plant_data.json & photos.json (Item 11)
const HEX_COLOR_RE = /^#[0-9A-Fa-f]{6}$/;
const SEMVER_RE = /^\d+\.\d+\.\d+$/;
const REQUIRED_PLANT_KEYS = [
  'schemaVersion', 'types', 'checklists', 'zones', 'equipment',
  'areaRef', 'riskSteps', 'riskReferences', 'zoneSurvey', 'zoneDesc',
  'zonePolygons', 'models3d', 'nn', 'buildings1', 'photoRacks',
  'pipes', 'safetySigns', 'pagaTags', 'hazards', 'translations'
];

export function validateDatasets(plantData, photosData) {
  const errors = [];
  const warnings = [];

  if (!plantData || typeof plantData !== 'object') {
    return { isValid: false, schemaVersion: 'unknown', errors: ['plant_data.json is not an object'], warnings };
  }
  if (!photosData || typeof photosData !== 'object') {
    return { isValid: false, schemaVersion: 'unknown', errors: ['photos.json is not an object'], warnings };
  }

  const schemaVersion = String(plantData.schemaVersion || '');
  if (!SEMVER_RE.test(schemaVersion)) {
    errors.push(`Invalid plant_data schemaVersion: "${schemaVersion}"`);
  }
  const photosVersion = String(photosData.schemaVersion || '');
  if (!SEMVER_RE.test(photosVersion)) {
    errors.push(`Invalid photos schemaVersion: "${photosVersion}"`);
  }

  for (const key of REQUIRED_PLANT_KEYS) {
    if (!(key in plantData)) errors.push(`Missing required key in plant_data.json: ${key}`);
  }

  const typeKeys = new Set(Object.keys(plantData.types || {}));
  const zoneIds = new Set();
  (plantData.zones || []).forEach((z, idx) => {
    if (!Number.isInteger(z.id) || z.id <= 0) errors.push(`zones[${idx}] has invalid id`);
    else if (zoneIds.has(z.id)) errors.push(`Duplicate zone id: ${z.id}`);
    else zoneIds.add(z.id);

    if (!typeKeys.has(z.type)) errors.push(`Zone ${z.id ?? idx} references unknown type "${z.type}"`);
  });

  if (zoneIds.size !== 29) warnings.push(`Expected 29 zones, found ${zoneIds.size}`);

  for (const [key, zp] of Object.entries(plantData.zonePolygons || {})) {
    if (!HEX_COLOR_RE.test(String(zp?.c || ''))) {
      errors.push(`zonePolygons[${key}] has invalid hex color "${zp?.c}"`);
    }
    if (!Array.isArray(zp?.p) || zp.p.length < 3) {
      errors.push(`zonePolygons[${key}] has fewer than 3 points`);
    }
  }

  (plantData.equipment || []).forEach((eq, idx) => {
    if (!zoneIds.has(eq.areaId)) warnings.push(`equipment[${idx}] references unknown areaId=${eq.areaId}`);
  });

  for (const [key, arr] of Object.entries(photosData.zonePhotos || {})) {
    if (!zoneIds.has(Number(key))) warnings.push(`zonePhotos[${key}] does not match any zone id`);
    if (!Array.isArray(arr)) {
      errors.push(`zonePhotos[${key}] must be an array`);
    } else {
      arr.forEach((p, idx) => {
        if (!p || !String(p.f || '').trim()) errors.push(`zonePhotos[${key}][${idx}] has empty filename`);
      });
    }
  }

  return {
    isValid: errors.length === 0,
    schemaVersion,
    errors,
    warnings
  };
}

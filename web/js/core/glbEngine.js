// Pure Web GLB (glTF 2.0 binary) inspector, 169-equipment node mapper, LOD/quality selector,
// discipline layer classifier, risk/permit colorizer, and saved viewpoint helpers (Items 15-22).

export const GLB_MAGIC = 0x46546c67;
export const CHUNK_JSON = 0x4e4f534a;
export const CHUNK_BIN = 0x004e4942;

export const QUALITY_TIERS = {
  LOW: { code: 'LOW', labelAr: 'منخفضة', labelEn: 'Low', dprCap: 1.0 },
  MEDIUM: { code: 'MEDIUM', labelAr: 'متوسطة', labelEn: 'Medium', dprCap: 1.5 },
  HIGH: { code: 'HIGH', labelAr: 'عالية', labelEn: 'High', dprCap: 2.0 }
};

export const DISCIPLINE_LAYERS = [
  { code: 'ALL', labelAr: 'كل التخصصات', labelEn: 'All' },
  { code: 'MECHANICAL', labelAr: 'ميكانيك', labelEn: 'Mechanical' },
  { code: 'PIPING', labelAr: 'أنابيب', labelEn: 'Piping' },
  { code: 'ELECTRICAL', labelAr: 'كهرباء', labelEn: 'Electrical' },
  { code: 'SAFETY', labelAr: 'سلامة', labelEn: 'Safety' }
];

export const COLOR_MODES = [
  { code: 'CAD', labelAr: 'ألوان CAD', labelEn: 'CAD Colors' },
  { code: 'RISK', labelAr: 'حسب المخاطر', labelEn: 'By Risk' },
  { code: 'PERMIT', labelAr: 'حالة التصريح', labelEn: 'By Permit' }
];

export function inspectGlbBuffer(arrayBuffer, mappings = []) {
  const bytes = arrayBuffer instanceof Uint8Array ? arrayBuffer : new Uint8Array(arrayBuffer);
  if (bytes.byteLength < 20) {
    return { valid: false, error: 'GLB file too small (< 20 bytes)' };
  }
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const magic = view.getUint32(0, true);
  const version = view.getUint32(4, true);
  const byteLength = view.getUint32(8, true);
  if (magic !== GLB_MAGIC) return { valid: false, error: 'Invalid GLB magic header' };
  if (version !== 2) return { valid: false, error: `Unsupported glTF version: ${version}` };
  if (byteLength > bytes.byteLength) return { valid: false, error: `Truncated GLB payload (${byteLength} > ${bytes.byteLength})` };

  const jsonLen = view.getUint32(12, true);
  const jsonType = view.getUint32(16, true);
  if (jsonType !== CHUNK_JSON || jsonLen <= 0 || 20 + jsonLen > bytes.byteLength) {
    return { valid: false, error: 'Missing or corrupt glTF JSON chunk' };
  }
  const jsonStr = new TextDecoder().decode(bytes.subarray(20, 20 + jsonLen));
  let jsonObj = {};
  try {
    jsonObj = JSON.parse(jsonStr);
  } catch (_) {
    return { valid: false, error: 'Invalid JSON inside GLB chunk' };
  }
  let binChunkLength = 0;
  const binOff = 20 + jsonLen;
  if (binOff + 8 <= bytes.byteLength) {
    const cLen = view.getUint32(binOff, true);
    const cType = view.getUint32(binOff + 4, true);
    if (cType === CHUNK_BIN && cLen >= 0) binChunkLength = cLen;
  }

  const nodeNames = Array.from(new Set(
    (Array.isArray(jsonObj.nodes) ? jsonObj.nodes : [])
      .map(n => String(n?.name || '').trim())
      .filter(Boolean)
  ));
  const meshCount = Array.isArray(jsonObj.meshes) ? jsonObj.meshes.length : 0;
  const exts = Array.isArray(jsonObj.extensionsUsed) ? jsonObj.extensionsUsed : [];
  const hasDraco = exts.includes('KHR_draco_mesh_compression');
  const hasMeshopt = exts.includes('EXT_meshopt_compression');

  const matchedEquipmentIndices = [];
  if (mappings.length > 0 && nodeNames.length > 0) {
    for (const name of nodeNames) {
      const m = matchNodeToEquipment(name, mappings);
      if (m && !matchedEquipmentIndices.includes(m.eqIndex)) matchedEquipmentIndices.push(m.eqIndex);
    }
  }

  return {
    valid: true,
    version,
    byteLength,
    jsonChunkLength: jsonLen,
    binChunkLength,
    nodeNames,
    meshCount,
    hasDraco,
    hasMeshopt,
    matchedEquipmentIndices
  };
}

export function matchNodeToEquipment(nodeName, mappings = []) {
  const norm = String(nodeName || '').trim().toUpperCase();
  if (!norm) return null;
  const exact = mappings.find(m =>
    String(m.nodeName || '').toUpperCase() === norm ||
    (Array.isArray(m.aliases) && m.aliases.some(a => String(a).toUpperCase() === norm))
  );
  if (exact) return exact;
  return mappings.find(m => m.tag && norm.includes(String(m.tag).toUpperCase().replace(/\s+/g, ''))) || null;
}

export function detectAutoQualityTier(deviceMemoryGb, hardwareConcurrency) {
  const mem = Number(deviceMemoryGb ?? (typeof navigator !== 'undefined' ? navigator.deviceMemory : 4)) || 4;
  const cores = Number(hardwareConcurrency ?? (typeof navigator !== 'undefined' ? navigator.hardwareConcurrency : 4)) || 4;
  if (mem <= 2 || cores <= 2) return 'LOW';
  if (mem >= 6 && cores >= 6) return 'HIGH';
  return 'MEDIUM';
}

export function selectLodForDistance(distanceUnits, tierCode = 'MEDIUM') {
  const t = QUALITY_TIERS[tierCode] ? tierCode : 'MEDIUM';
  const highCut = t === 'HIGH' ? 180 : t === 'MEDIUM' ? 120 : 70;
  const medCut = t === 'HIGH' ? 360 : t === 'MEDIUM' ? 250 : 150;
  if (distanceUnits <= highCut) return 'lod0';
  if (distanceUnits <= medCut) return 'lod1';
  return 'lod2';
}

export function classifyEquipmentLayer(tag, desc) {
  const txt = `${tag || ''} ${desc || ''}`.toUpperCase();
  if (/(FIRE|FOAM|DELUGE|SAFETY|EYE|SHOWER|ALARM|GAS|H2S|FLARE|BEACON|PA\/GA|EXTING|EMERGENCY|VENT)/.test(txt)) {
    return 'SAFETY';
  }
  if (/(PANEL|MCC|UPS|SWITCH|TRANSF|GEN|CABLE|LIGHT|MOTOR|HEATER|BATT|ELEC|SOLAR|RECTIF|SUBSTA)/.test(txt)) {
    return 'ELECTRICAL';
  }
  if (/(PIPE|VALVE|HEADER|MANIFOLD|RACK|LINE|DRAIN|SEWAGE|PUMP|PS\d|SUMP|METER|FILTER|SCRUB|SKID|INLET|OUTLET)/.test(txt)) {
    return 'PIPING';
  }
  return 'MECHANICAL';
}

export function riskColorHex(areaId, hazardText) {
  if (areaId === 26 || areaId === 29) return '#DC2626';
  const h = String(hazardText || '');
  if (h && (h.includes('خطر') || h.includes('H2S') || h.includes('غاز'))) return '#EA580C';
  if (h) return '#D97706';
  return '#16A34A';
}

export function permitStatusColorHex(statusCode) {
  switch (String(statusCode || '').toUpperCase()) {
    case 'ACTIVE': return '#EA580C';
    case 'APPROVED': return '#2563EB';
    case 'DRAFT': return '#64748B';
    case 'CLOSED': return '#16A34A';
    default: return '#94A3B8';
  }
}

export function worldUnitsToMeters(worldDist, calibratedMetersPerUnit) {
  const f = (calibratedMetersPerUnit && calibratedMetersPerUnit > 0.05 && calibratedMetersPerUnit < 50)
    ? calibratedMetersPerUnit
    : 1.0;
  return worldDist * f;
}

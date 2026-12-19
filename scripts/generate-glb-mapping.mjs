#!/usr/bin/env node
// Generates shared/models/glb_mapping.json (all 169 equipment items) and shared/models/models_manifest.json
import { readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';

const ds = JSON.parse(readFileSync(resolve('shared/plant_data.json'), 'utf8'));

function classifyLayer(eq) {
  const txt = `${eq.tag || ''} ${eq.desc || ''}`.toUpperCase();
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

function sanitizeNodeName(eq) {
  const z = String(eq.areaId || 0).padStart(2, '0');
  const pos = String(eq.pos || eq.index).replace(/[^A-Za-z0-9]+/g, '').toUpperCase();
  const tag = String(eq.tag || `EQ${eq.index}`).replace(/[^A-Za-z0-9]+/g, '_').replace(/^_+|_+$/g, '').toUpperCase();
  return `Z${z}_POS${pos}_${tag}`.slice(0, 64);
}

const equipmentMappings = ds.equipment.map(eq => {
  const nodeName = sanitizeNodeName(eq);
  const tagClean = String(eq.tag || '').trim();
  const aliases = Array.from(new Set([
    nodeName,
    tagClean,
    tagClean.replace(/\s+/g, '_'),
    tagClean.replace(/[^A-Za-z0-9]/g, ''),
    `POS_${String(eq.pos || '').trim()}`,
    `EQ_${eq.index}`
  ].filter(Boolean)));
  return {
    eqIndex: eq.index,
    pos: eq.pos,
    tag: eq.tag,
    areaId: eq.areaId,
    layer: classifyLayer(eq),
    nodeName,
    aliases
  };
});

const mappingOut = {
  schemaVersion: '1.0.0',
  generatedFrom: 'shared/plant_data.json',
  equipmentCount: equipmentMappings.length,
  layers: ['MECHANICAL', 'PIPING', 'ELECTRICAL', 'SAFETY'],
  mappings: equipmentMappings
};

const zonesManifest = ds.zones.map(z => {
  const pad = String(z.id).padStart(2, '0');
  return {
    areaId: z.id,
    nameAr: z.nameAr,
    available: false,
    format: 'glb',
    compression: 'draco_or_meshopt',
    maxBudgetMb: 8,
    lod: {
      lod0: `models/zone_${pad}_lod0.glb`,
      lod1: `models/zone_${pad}_lod1.glb`,
      lod2: `models/zone_${pad}_lod2.glb`
    },
    equipmentCount: ds.equipment.filter(e => e.areaId === z.id).length
  };
});

const manifestOut = {
  schemaVersion: '1.0.0',
  status: 'awaiting_navisworks_glb_upload',
  fallbackEngine: 'lightweight_canvas_3d',
  compressionSupported: ['KHR_draco_mesh_compression', 'EXT_meshopt_compression'],
  mappingFile: 'models/glb_mapping.json',
  totalZones: zonesManifest.length,
  availableZones: 0,
  zones: zonesManifest
};

writeFileSync(resolve('shared/models/glb_mapping.json'), JSON.stringify(mappingOut, null, 2) + '\n');
writeFileSync(resolve('shared/models/models_manifest.json'), JSON.stringify(manifestOut, null, 2) + '\n');
console.log(`OK: Generated glb_mapping.json (${equipmentMappings.length} items) & models_manifest.json (${zonesManifest.length} zones).`);

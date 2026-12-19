// Zero-dependency map tile pyramid manifest generator for shared/plant_map.png (Item 26)
// Usage: node scripts/slice-map-tiles.mjs
// Note: Generates shared/tiles-manifest.json describing the 256px deep-zoom pyramid.
// To materialize PNG tiles on disk, run ImageMagick or sharp externally:
//   magick shared/plant_map.png -crop 256x256 +repage +adjoin web/assets/tiles/%[fx:page.x/256]_%[fx:page.y/256].png
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const mapPath = path.join(rootDir, 'shared/plant_map.png');
const outPath = path.join(rootDir, 'shared/tiles-manifest.json');

const buf = fs.readFileSync(mapPath);
// PNG IHDR signature check (bytes 12..15 === 'IHDR')
if (buf.toString('ascii', 12, 16) !== 'IHDR') {
  throw new Error('shared/plant_map.png is not a valid PNG file');
}
const width = buf.readUInt32BE(16);
const height = buf.readUInt32BE(20);
const tileSize = 256;
const maxDim = Math.max(width, height);
const maxZoom = Math.max(0, Math.ceil(Math.log2(maxDim / tileSize)));

const levels = [];
for (let z = 0; z <= maxZoom; z++) {
  const scale = 2 ** (z - maxZoom);
  const lw = Math.ceil(width * scale);
  const lh = Math.ceil(height * scale);
  const cols = Math.ceil(lw / tileSize);
  const rows = Math.ceil(lh / tileSize);
  levels.push({ z, width: lw, height: lh, cols, rows, tiles: cols * rows });
}

const manifest = {
  schemaVersion: '1.0.0',
  source: 'shared/plant_map.png',
  worldBounds: { xMin: 1360, yMin: 140, width: 1660, height: 2200 },
  sourceSize: { width, height },
  tileSize,
  maxZoom,
  totalTiles: levels.reduce((s, l) => s + l.tiles, 0),
  levels,
  fallbackSingleImage: true,
  note: 'Single high-resolution plant_map.png remains active offline fallback until tile PNGs are generated.'
};

fs.writeFileSync(outPath, JSON.stringify(manifest, null, 2) + '\n', 'utf8');
console.log(`OK: Generated shared/tiles-manifest.json (${width}x${height}, maxZoom=${maxZoom}, totalTiles=${manifest.totalTiles})`);

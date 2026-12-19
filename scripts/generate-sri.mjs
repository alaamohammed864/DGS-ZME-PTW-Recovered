#!/usr/bin/env node
import { createHash } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';

const files = [
  'web/styles.css',
  'web/js/scene3d.js',
  'web/js/map2d.js'
];

const manifest = {
  algorithm: 'sha384',
  generatedAt: new Date().toISOString(),
  assets: {}
};

for (const rel of files) {
  const buf = readFileSync(resolve(rel));
  const hash = createHash('sha384').update(buf).digest('base64');
  manifest.assets[rel] = `sha384-${hash}`;
}

writeFileSync(resolve('web/sri-manifest.json'), JSON.stringify(manifest, null, 2) + '\n');

// Inject or update integrity attributes on matching local static assets in web/index.html
let html = readFileSync(resolve('web/index.html'), 'utf8');
html = html.replace(
  /<link rel="stylesheet" href="styles\.css"[^>]*\/>/,
  `<link rel="stylesheet" href="styles.css" integrity="${manifest.assets['web/styles.css']}" crossorigin="anonymous" />`
);
html = html.replace(
  /<script src="js\/scene3d\.js"[^>]*><\/script>/,
  `<script src="js/scene3d.js" integrity="${manifest.assets['web/js/scene3d.js']}" crossorigin="anonymous"></script>`
);
html = html.replace(
  /<script src="js\/map2d\.js"[^>]*><\/script>/,
  `<script src="js/map2d.js" integrity="${manifest.assets['web/js/map2d.js']}" crossorigin="anonymous"></script>`
);
writeFileSync(resolve('web/index.html'), html);
console.log(`OK: Generated SHA-384 SRI hashes for ${files.length} static assets.`);

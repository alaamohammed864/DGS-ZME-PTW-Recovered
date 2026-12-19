#!/usr/bin/env node
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.resolve(__dirname, '..');
const sharedDir = path.join(rootDir, 'shared');
const checkOnly = process.argv.includes('--check');

const TARGETS = [
  path.join(rootDir, 'app', 'src', 'main', 'assets'),
  path.join(rootDir, 'web', 'assets')
];

const SYNC_ENTRIES = [
  'plant_data.json',
  'photos.json',
  'quiz_bank.json',
  'plant_map.png',
  'models/glb_mapping.json',
  'models/models_manifest.json',
  'photos'
];

function sha256(filePath) {
  return crypto.createHash('sha256').update(fs.readFileSync(filePath)).digest('hex');
}

function collectFiles(baseDir, relPath) {
  const full = path.join(baseDir, relPath);
  if (!fs.existsSync(full)) return [];
  const stat = fs.statSync(full);
  if (stat.isFile()) return [relPath];
  const out = [];
  for (const name of fs.readdirSync(full).sort()) {
    out.push(...collectFiles(baseDir, path.join(relPath, name)));
  }
  return out;
}

const files = SYNC_ENTRIES.flatMap((entry) => collectFiles(sharedDir, entry));
if (files.length === 0) {
  console.error('No files found in shared/ to sync.');
  process.exit(1);
}

let diffs = 0;
let copied = 0;

for (const targetRoot of TARGETS) {
  for (const rel of files) {
    const src = path.join(sharedDir, rel);
    const dst = path.join(targetRoot, rel);
    const exists = fs.existsSync(dst);
    const matches = exists && sha256(src) === sha256(dst);

    if (!matches) {
      if (checkOnly) {
        console.error(`OUT OF SYNC: ${path.relative(rootDir, dst)}`);
        diffs++;
      } else {
        fs.mkdirSync(path.dirname(dst), { recursive: true });
        fs.copyFileSync(src, dst);
        copied++;
      }
    }
  }
}

if (checkOnly) {
  if (diffs > 0) {
    console.error(`\n${diffs} file(s) are out of sync with shared/. Run: node scripts/sync-shared.mjs`);
    process.exit(1);
  }
  console.log(`OK: ${files.length} shared files verified across ${TARGETS.length} targets.`);
} else {
  console.log(`Synced ${files.length} shared files (${copied} updated) -> Android assets & Web assets.`);
}

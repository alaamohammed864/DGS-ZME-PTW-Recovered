# Contributing — DGS ZME PTW

## 1. Golden Rule: Single Source of Truth
All plant datasets, schemas, base maps, and field photos live in **`shared/`**.
- Never edit `app/src/main/assets/` or `web/assets/` directly.
- After editing anything in `shared/`, run:
  ```bash
  node scripts/validate-data.mjs
  node scripts/sync-shared.mjs
  ```

## 2. Phase Workflow & PR Checklist
Work proceeds in ordered phases: **(أ) → (ب) → (و) → (ج) → (د) → (هـ) → (ب2) → (ز)**.
Each Pull Request should include:
- Updated `PARITY.md` and `CHANGELOG.md` entries.
- Passing `node scripts/validate-data.mjs && node scripts/sync-shared.mjs --check`.
- Passing Android build (`./gradlew :app:assembleDebug`) + uploaded debug APK artifact.
- Vercel preview URL for `web/`.
- Short manual verification checklist covering RTL Arabic layout, bilingual strings, and touched screens.

## 3. Manual Verification (Phase أ)
1. Run `node scripts/validate-data.mjs` → expect `OK: schemaVersion=1.0.0, zones=29, equipment=169, models3d=281, photoRefs=198`.
2. Run `node scripts/sync-shared.mjs --check` → expect `OK: 399 shared files verified`.
3. Open Android app → verify 3D model, 2D map, Area Guide photos, and Equipment search load identically with zero regressions.
4. Open Web app (`web/index.html` served statically) → verify `assets/plant_data.json` and `assets/photos.json` load cleanly with RTL and photos.

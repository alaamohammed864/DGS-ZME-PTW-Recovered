# Changelog

## [Unreleased] — Phase (أ): Shared Foundation
### Added
- `shared/` single source of truth (`plant_data.json`, `photos.json`, `plant_map.png`, 198×2 `photos/`).
- `schemaVersion: "1.0.0"` added to both `plant_data.json` and `photos.json` (parsed in Android `PlantRepository`).
- JSON Schemas (`shared/schemas/plant_data.schema.json`, `shared/schemas/photos.schema.json`).
- Shared golden math test vectors (`shared/golden/math_vectors.json`).
- Zero-dependency scripts: `scripts/sync-shared.mjs` (sync + `--check`) and `scripts/validate-data.mjs`.
- Android Gradle `syncSharedAssets` task hooked into `preBuild` in `app/build.gradle.kts`.
- Web `web/package.json` and `web/vite.config.js` prepared for Phase B ES-module migration (zero-build `vercel.json` preserved).
- `.gitignore`, `.gitattributes` (Git LFS rules for `*.glb`), `PARITY.md`, `ARCHITECTURE.md`, `CONTRIBUTING.md`, `.github/workflows/ci.yml`.
- `shared/models/README.md` documenting Navisworks GLB export and Vercel limits.

### Removed
- Leftover recovered `META-INF/` directory from root (`app-metadata.properties` from old AGP 8.13.0 APK).

## [1.0.0] — Baseline
- Native Android app (`Kotlin + Jetpack Compose + Material 3`) with 11 sections, offline photo assets, CAD colors, and multi-provider GPS.
- Companion zero-build Web app (`web/`) deployed via `vercel.json`.

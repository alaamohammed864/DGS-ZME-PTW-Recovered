# Changelog

## [Unreleased] — Phase (و): Quality & Performance
### Added
- **Crash Logging & Diagnostics (Item 48)**:
  - Android: `CrashAndDiagLogger` + pure-JVM `DiagLogBuffer` (uncaught exception handler, disk-persisted `last_crash.json`, dataset validation & GPS logs, last-crash banner, and `ACTION_SEND` export/copy/clear in `PermissionsSettingsScreen`).
  - Web: `web/js/core/diagnostics.js` (`window.error` & `unhandledrejection` capture, `localStorage`-backed ring buffer, SW/validation/GPS logs, JSON/TXT download export, copy, and clear panel in `audit.js`).
- **Performance & PWA (Item 47)**:
  - Android: `app/src/main/baseline-prof.txt` and `androidx.profileinstaller:1.4.1` for startup profile optimization.
  - Web: `web/manifest.webmanifest`, `web/icons/app.svg`, offline-first `web/sw.js` (shell precache, stale-while-revalidate datasets, bounded photo cache), SW registration in `web/js/main.js`, PWA `vercel.json` headers (`no-cache` for `sw.js`, manifest MIME), and `web/lighthouse.config.json`.
- **Automated Tests (Item 45)**:
  - Android JVM tests: `DatasetValidatorTest.kt`, `CrashAndDiagLoggerTest.kt`, and `UseCasesTest.kt` alongside `PlantMathGoldenTest.kt`.
  - Web tests: `scripts/test-web-suite.mjs` (`node:test`: validator, router, i18n key parity, diagnostics, UTM/GPX/CSV, PWA manifest/SW asset existence) and `web/tests/e2e/smoke.spec.mjs` Playwright template.

### Changed
- `.github/workflows/ci.yml` (Item 46): Upgraded to matrix pipeline covering Android (`testDebugUnitTest`, `lintDebug`, `assembleDebug`), recursive Web ES-module & Service Worker syntax checks, Web golden & unit test suites, JSON config validation, and optional `VERCEL_TOKEN`-gated preview deploy.
- `web/package.json`: Added `test` and `test:golden` scripts.

## [Unreleased] — Phase (ب): Architecture
### Added
- **Android DI & Modularity**: Hilt (`@HiltAndroidApp`, `@AndroidEntryPoint`, `AppModule`), 5 domain UseCases (`BuildRegisterAndAuditUseCase`, `ImportRegisterRowsUseCase`, `CalibrationUseCase`, `HazardCheckUseCase`, `QuizGeneratorUseCase`), and 4 feature `@HiltViewModel`s (`PtwViewModel`, `RegisterAuditViewModel`, `MapGpsViewModel`, `SafetyQuizViewModel`).
- **Android Local Storage**: Room database (`dgs_zme_ptw.db` with 9 entities, `PtwDao`, `PtwDatabase`, `PtwLocalStore`) with automatic one-time migration from legacy `SharedPreferences`.
- **Android Validation, i18n & Deep Links**: `DatasetValidator.kt` (`kotlinx.serialization.json`), English strings (`res/values-en/strings.xml`) with runtime `ar`/`en` & RTL/LTR switcher, `dgszme://zone/<id>` deep-link handling (`AndroidManifest.xml` + `MainActivity`), and `ACTION_SEND` share button in `ZoneDetailModal`.
- **Android Pure Math & Tests**: `PurePlantMath.kt` (zero Android/Compose imports, including `toUtm`) + JUnit 4 `PlantMathGoldenTest.kt`.
- **Web Modularity & Storage**: Split `app.js` monolith into ES modules (`web/js/core/`, `store/`, `ui/`, `features/`, `main.js`), IndexedDB (`dgs_zme_ptw_db`) with one-time migration from `localStorage`, zero-dependency `validator.js`, `i18n.js` + `web/i18n/{ar,en}.json` + `#lang-switch-btn`, hash router (`#/zone/<id>`) + Share button, and `web/js/core/math.js` (with `toUtm` & `window.PlantMath` compat).
- **Web Golden Tests**: `scripts/test-web-golden.mjs` verifying `web/js/core/math.js` and `web/js/core/validator.js` against `shared/golden/math_vectors.json`.

### Changed
- `shared/golden/math_vectors.json`: Fixed `zoneAt(2008, 1121)` expected zone ID from `0` to `20`.
- `gradle/libs.versions.toml`, `build.gradle.kts`, `app/build.gradle.kts`: Added KSP (`2.3.14`), Room (`2.8.5`), Hilt (`2.60.1`), Hilt Navigation Compose (`1.2.0`), `kotlinx-serialization-json` (`1.9.0`), and JUnit (`4.13.2`).
- `web/index.html`: Switched entry script to `<script type="module" src="js/main.js"></script>` and added `#lang-switch-btn`.

### Removed
- Replaced Web monolith files `web/js/app.js` and `web/js/math.js`.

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

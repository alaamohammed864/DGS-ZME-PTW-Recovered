# Changelog

## [Unreleased] — Phase (ب2): 3D GLB Infrastructure & Enhanced 3D Viewer
### Added
- **Shared 169-Equipment GLB Mapping & Manifest (Items 16–17)**: Added `scripts/generate-glb-mapping.mjs` generating `shared/models/glb_mapping.json` (`169` mapped items with normalized Navisworks node names, aliases, and discipline layers) and `shared/models/models_manifest.json` (`29` zone slots with `lod0`/`lod1`/`lod2` and Draco/meshopt metadata, honestly marked `availableZones: 0` awaiting user upload). Synced via `scripts/sync-shared.mjs` and Gradle `syncSharedAssets`.
- **Pure Shared GLB Engine (Items 15–21)**: Added `GlbEngine.kt` and `web/js/core/glbEngine.js` providing binary glTF 2.0 `.glb` container inspection, Draco/meshopt detection, 169-item node matching, automatic quality tiering (`LOW`/`MEDIUM`/`HIGH`), distance-based LOD selection, discipline layer classification, risk/permit colorization, and Helmert-calibrated meter conversion.
- **Android 3D Upgrades**: Added `GlbViewModel` (Hilt, loads `glb_mapping.json` & Room-persisted viewpoints), `Scene3DGlbPanel.kt` (`Scene3DPhaseB2Controls` with local `.glb` file inspector, auto quality badge, section plane slider, discipline filters, color modes, and auto-playing zone viewpoint tours), and extended `Scene3DEngine.kt` / `Scene3DScreen.kt`.
- **Web 3D Upgrades**: Extended `web/js/scene3d.js`, `web/js/store/state.js`, `web/js/store/db.js`, `web/js/main.js`, and `web/js/features/model3d.js` with matching controls, IndexedDB viewpoint persistence, bumped `web/sw.js` to `dgs-zme-ptw-v4`, and regenerated SHA-384 SRI hashes in `web/sri-manifest.json` and `web/index.html`.
- **Tests**: Added `GlbPhaseB2Test.kt` (Android JUnit) and extended `scripts/test-web-suite.mjs` (`12/12` passing across `10` suites).

## [Unreleased] — Phase (هـ): Data & Security
### Added
- **Shared Security Engine (Items 39–43)**: Added pure `SecurityEngine.kt` and WebCrypto `web/js/core/security.js` implementing role permissions (`VIEWER`/`EDITOR`/`SUPERVISOR`), salted `PBKDF2-SHA256` (100k iterations) PIN hashing with first-run setup, `SHA-256` append-only hash-chain audit log & verifier, interoperable `AES-256-GCM` `.ptwenc` backup/restore, `ECDSA P-256` signed dataset verification with anti-downgrade check, deterministic LWW sync conflict merger, and HTTPS-only URL guard (blocking loopback/private/metadata hosts).
- **Persistence & Sync Contract**: Upgraded Android `PtwDatabase` to `version = 3` (`MIGRATION_2_3` adding `audit_chain`) + `PtwLocalStore` security/backup helpers; added matching IndexedDB keys in `web/js/store/db.js`; documented the unified server protocol in `docs/SYNC_PROTOCOL.md`.
- **Android Hardening & UI (Items 39–44)**: Added `SecuritySyncViewModel` and `SecuritySyncScreen` (4 tabs, platform `BiometricPrompt` on API 28+ with PIN fallback, SAF `.ptwenc` export/restore, signed manifest import, HTTPS sync), `app/proguard-rules.pro` (enabled R8 minification & resource shrinking in `release` while preserving signing config), `res/xml/network_security_config.xml` (cleartext HTTP disabled), `res/xml/backup_rules.xml`, and `res/xml/data_extraction_rules.xml`.
- **Web Hardening & UI (Items 39–44)**: Added `web/js/features/security.js`, wired `sec` section in `state.js`/`main.js`, bumped `web/sw.js` to `dgs-zme-ptw-v3`, added CSP/HSTS/`X-Content-Type-Options`/`Referrer-Policy`/`Permissions-Policy` headers in `vercel.json`, and added `scripts/generate-sri.mjs` generating SHA-384 `web/sri-manifest.json` and `integrity` attributes in `web/index.html`.
- **Tests**: Added `SecurityPhaseETest.kt` (Android JUnit) and extended `scripts/test-web-suite.mjs` (`11/11` passing across `9` suites).

## [Unreleased] — Phase (د): Permits & Safety
### Added
- **Shared Quiz Bank (Item 38)**: Added `shared/quiz_bank.json` (`schemaVersion: "1.0.0"`, `passPercent: 80`, 16 bilingual questions across `BASIC`, `INTERMEDIATE`, `ADVANCED`) synced via `scripts/sync-shared.mjs` and Gradle `syncSharedAssets`.
- **Shared Safety Engine & Offline QR Encoder (Items 30–34)**: Added pure `PermitSafetyEngine.kt` / `web/js/core/safetyEngine.js` (permit lifecycle, `nn`-based SIMOPS conflict matrix, dynamic checklists, `O2`/`LEL`/`H2S`/`CO` gas evaluation) and zero-dependency ISO/IEC 18004 QR encoders `QrEncoder.kt` / `web/js/core/qrEncoder.js` (v1–v4, ECC-M).
- **Persistence (Room v2 + IndexedDB)**: Upgraded Android `PtwDatabase` to `version = 2` with non-destructive `MIGRATION_1_2` (`permits`, `gas_tests`, `jsa_records`, `incident_reports`, `quiz_attempts`), and added matching IndexedDB object keys in `web/js/store/db.js`.
- **Android Permits, QR, Emergency, JSA, PDF & Extended Quiz (Items 30–38)**: Added `PermitsSafetyViewModel`, `PermitsSafetyScreen` (4 tabs with dual `SignaturePadField` Canvas), `QrSignageScreen`, `PermitPdfGenerator` (`PdfDocument` + `FileProvider`), PDF action in `ZoneDetailModal`, dynamic checklists in `ChecklistsScreen`, Emergency Unit (editable placeholder contacts with `tel:`, schematic `MP-1`/`MP-2` evacuation steps, local Quick Incident Report) in `SafetyEmergencyScreen`, and multi-level quiz + history + certificate PDF in `SafetyQuizViewModel`/`QuizScreen`.
- **Web Permits, QR, Emergency, JSA, Printable Reports & Extended Quiz (Items 30–38)**: Added `web/js/core/pdfReport.js` (XSS-safe A4 printable reports with `qrToSvg`), `web/js/features/permits.js`, `web/js/features/qrLabels.js`, `#dm-pdf` in `modals.js`, dynamic checklists in `checklists.js`, Emergency Unit in `safety.js`, extended `quiz.js`, updated `state.js`/`main.js`, and bumped `web/sw.js` cache to `dgs-zme-ptw-v2`.
- **Tests**: Added `PermitSafetyPhaseDTest.kt` (Android JUnit) and extended `scripts/test-web-suite.mjs` (`10/10` passing across `8` suites).

## [Unreleased] — Phase (ج): Map & GPS
### Added
- **UTM 38N, Calibration RMS & Outlier Detection (Item 23)**: Added `analyzeCalibration` in `PurePlantMath.kt` and `web/js/core/math.js` using leave-one-out RMS collapse (for `n >= 4` high-leverage outliers) and median threshold (`n == 3`), plus UTM 38N readouts and outlier badges in `Map2DScreen.kt` and `web/js/features/mapGps.js`.
- **Background Tracking & Wake Lock (Item 24)**:
  - Android: `LocationTrackingService` (`foregroundServiceType="location"`, notification channel, explicit stop action) integrated via `LocationAndCompassManager` and `MapGpsViewModel`.
  - Web: Screen Wake Lock API (`requestScreenWakeLock` / `releaseScreenWakeLock`) in `web/js/core/gps.js` with an explicit warning banner that browsers stop GPS when the screen locks.
- **Configurable Hazard Hysteresis (Item 25)**: Added `HazardHysteresisState` / `stepHazardHysteresis` in both pure math modules with persisted sensitivity presets (`1/2`, `2/3`, `3/5`) in Room (`GeoPrefs`) and Web state/settings.
- **Map Tile Pyramid Manifest (Item 26)**: Added `scripts/slice-map-tiles.mjs` and generated `shared/tiles-manifest.json` (`2490×3300`, `maxZoom=4`, `totalTiles=182`) plus `imageSmoothingQuality = 'high'` in `web/js/map2d.js`. PNG tile slicing remains optional via external tooling with the single-image offline fallback kept intact.
- **Nearest Schematic Muster Point (Item 27)**: Added `SCHEMATIC_MUSTER_POINTS` (`MP-1` Zone 1 Admin/Rest, `MP-2` Zone 28 Main Gate — explicitly labeled *"تخطيطي / Schematic"*), green `E2` markers, dashed route line, and distance/bearing/cardinal readout on both platforms.
- **Wind Direction & Flare Downwind Cone (Item 28)**: Added manual wind direction overlay controls, Zone 26 flare (`1776, 343`) plume cone rendering, and `isDownwindOfFlare` alert banner on both platforms.
- **GPS Confidence Indicator (Item 29)**: Added `gpsConfidence` (`EXCELLENT`/`GOOD`/`FAIR`/`WEAK`) with visual confidence bar and weak/stale signal warnings.
- **Tests**: Added `MapGpsPhaseCTest.kt` (Android JUnit) and extended `scripts/test-web-suite.mjs` (`node:test`, 9/9 passing across 7 suites).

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

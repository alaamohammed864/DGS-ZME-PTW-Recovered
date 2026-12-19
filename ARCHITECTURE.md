# Architecture — DGS ZME PTW

## 1. Monorepo Layout
```text
├── shared/                     # Single source of truth (data, photos, schemas, golden vectors, future GLB)
│   ├── plant_data.json         # schemaVersion 1.0.0 — 29 zones, 169 equipment, 281 3D models, translations
│   ├── photos.json             # schemaVersion 1.0.0 — 24 zone albums + 2 inter-zone galleries (198 photos)
│   ├── plant_map.png           # Base CAD map (2490×3300)
│   ├── photos/{thumb,full}/    # 198 WebP thumbs + 198 WebP full images
│   ├── schemas/                # JSON Schema Draft 2020-12 definitions
│   ├── golden/math_vectors.json# Shared expected outputs for Helmert, ENU, polygon, SAT overlap
│   └── models/                 # Reserved for GLB assets (Git LFS) + equipment mapping
├── scripts/
│   ├── sync-shared.mjs         # Copies shared/ -> Android assets & Web assets (--check for CI)
│   └── validate-data.mjs       # Validates schemas, IDs, hex colors, and physical photo files
├── app/                        # Native Android app (Kotlin + Jetpack Compose + Material 3)
│   └── build.gradle.kts        # Registers `syncSharedAssets` task before `preBuild`
├── web/                        # Web app (currently zero-build vanilla JS for Vercel; Vite config prepared)
│   ├── index.html
│   ├── styles.css
│   ├── js/                     # math.js, scene3d.js, map2d.js, app.js (to be split in Phase B)
│   ├── assets/                 # Mirror synced from shared/
│   ├── package.json            # Scripts + Vite dev dependency (for Phase B)
│   └── vite.config.js
└── .github/workflows/ci.yml    # Automated matrix workflow (data check, Android debug APK, Web checks)
```

## 2. Coordinate Systems
- **3D model coordinates:** `(x, z)` centered at plant origin `(0, 0)`.
- **2D base map world coordinates:** `wx = 2190 + 10 * x`, `wy = 1240 + 10 * z`.
- **Geographic calibration:** 2D Helmert least-squares similarity transform over local ENU `(dx, dy)` in meters relative to calibration point #0 (to be upgraded to UTM 38N + Helmert in Phase C).

## 3. Data Flow & Sync
1. Edit data **only** inside `shared/`.
2. Run `node scripts/validate-data.mjs` to check schema and asset integrity.
3. Run `node scripts/sync-shared.mjs` (Android also executes `syncSharedAssets` automatically during Gradle `preBuild`).
4. Never manually edit mirrored files inside `app/src/main/assets/` or `web/assets/`.

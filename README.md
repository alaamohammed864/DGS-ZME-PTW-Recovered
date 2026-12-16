# DGS ZME PTW

Native Android (Kotlin + Jetpack Compose + Material 3) Permit-to-Work (PTW) Facility Guide & Interactive Plant Atlas for the DGS ZME facility (29 operational zones, 169 equipment records, 281 3D equipment models, 103 PA/GA tags, and 190+ field inspection photos).

## Modules & Features

- **Interactive 3D Plant Model**: Custom Jetpack Compose `Canvas` perspective renderer supporting orbit, pan, pinch-to-zoom, camera presets (Isometric, Top, Front, Side), layer toggles (Zones, Equipment, Labels, POS tags, Inter-area links, Photo-derived structures, Base map, Grid, Illustrative Pipes + legend, Proposed elements), Isolate/Explode controls, Ground distance & polygon area measurement, North arrow & dynamic scale HUD, and 3D tap picking.
- **2D Plant Map, Live GPS, Compass & Calibration**: Zoomable plant layout with all 29 color-coded zone polygons, 169 searchable equipment pins, live `LocationManager` GPS fix + accuracy halo, `SensorManager` compass heading cone, 2+ point Helmert least-squares map-to-GPS calibration, track recording, GPX export, and Hazard Zone (Zones 26 & 29) proximity alerts with vibration and notifications.
- **Area Guide & Equipment Search**: Bilingual (Arabic/English) catalog of all 29 zones, Area 1 ordered building survey, field inspection photo galleries with pinch-to-zoom lightbox, inter-zone galleries, OSHA/NEBOSH 5-step risk assessment & references, and fast equipment search.
- **Equipment Register & Engineering Audit**: Add, edit, soft-delete/restore, and override 3D model dimensions with mandatory change-reason logging; import/export CSV & XLSX workbooks; restore baseline; inspect audit KPIs, area matrix, duplicate tags, and SAT 0.6m overlap detection.
- **Safety, Checklists, PA/GA & Training Quiz**: Category-grouped PTW checklists, safety & emergency signage reference (`F1`–`M6`), searchable PA/GA speaker/beacon directory, randomized 10-question area identification quiz, and runtime permissions/diagnostics manager.

## Tech Stack

- **Language**: Kotlin
- **UI**: Jetpack Compose + Material Design 3 (RTL Arabic + bilingual English subtitles)
- **Bundled Fonts**: Cairo & JetBrains Mono
- **Image Loading**: Coil (`coil-compose`)
- **Build System**: Gradle (Kotlin DSL, AGP 9.1.1)
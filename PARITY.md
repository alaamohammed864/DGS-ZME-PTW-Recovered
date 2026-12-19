# DGS ZME PTW — مصفوفة التكافؤ (Feature Parity Matrix)

توثق هذه المصفوفة حالة كل ميزة وتحسين من البنود الـ50 بين نسختَي **Android (`app/`)** و**Web (`web/`)**.

الرموز:
- `DONE`: منفذ ومتحقق منه
- `PARTIAL`: منفذ جزئياً أو أساسه جاهز بانتظار مرحلة لاحقة
- `PLANNED`: مجدول في مرحلة قادمة
- `EXTERNAL`: يتطلب GitHub / Vercel / أجهزة فعلية خارج بيئة البناء الحالية

---

## الميزات الحالية الأساسية (Baseline v1.0.0)

| الميزة | Android | Web | ملاحظات / قيد المنصة |
|---|---|---|---|
| المجسم ثلاثي الأبعاد التفاعلي (281 مجسم) | `DONE` | `DONE` | Android: Compose Canvas / Web: HTML5 Canvas |
| الخريطة ثنائية الأبعاد بألوان CAD (29 منطقة) | `DONE` | `DONE` | نفس `shared/plant_data.json` و`shared/plant_map.png` |
| معايرة GPS بـ Helmert 2D | `DONE` | `DONE` | قيم ذهبية في `shared/golden/math_vectors.json` |
| تتبع المسار وتصدير GPX | `DONE` | `DONE` | Android: `CreateDocument` / Web: تنزيل Blob |
| دليل المناطق + معارض الترابط + عارض الصور | `DONE` | `DONE` | 198 صورة مصغّرة + 198 كاملة من `shared/photos/` |
| بحث المعدات (169) وسجل CRUD + CSV/XLSX | `DONE` | `DONE` | استرجاع/تعديل/حذف مع سبب إلزامي |
| التدقيق الهندسي + تداخل SAT 0.6 م | `DONE` | `DONE` | نفس خوارزمية OBB/SAT |
| قوائم التحقق، السلامة، PA/GA (103)، الاختبار | `DONE` | `DONE` | RTL عربي + ترجمة إنجليزية |
| الأذونات وحالة GPS | `DONE` | `PARTIAL` | Web يعتمد على Permissions API للمتصفح |

---

## التحسينات الـ50 حسب الترتيب المعتمد: (أ) → (ب) → (و) → (ج) → (د) → (هـ) → (ب2) → (ز)

### [أ] الأساس المشترك
| # | البند | Android | Web | ملاحظات |
|---|---|---|---|---|
| 1 | `shared/` مصدر بيانات وحيد + سكربت مزامنة | `DONE` | `DONE` | `scripts/sync-shared.mjs` + مهمة Gradle `syncSharedAssets` |
| 2 | `schemaVersion` + JSON Schema + تحقق آلي | `DONE` | `DONE` | `shared/schemas/*.schema.json` + `scripts/validate-data.mjs` |
| 3 | تنظيف المخلفات الجذرية + `.gitignore` | `DONE` | `DONE` | حُذفت `META-INF/` الجذرية. **ملاحظة بيئة:** `metadata.json` و`public/assets/aistudio/` محفوظان عمداً (مطلوب للمنصة + صورة CAD المرفقة) و`.gradle/` أُضيف لـ `.gitignore` |
| 4 | APK في GitHub Releases + Git LFS للـ GLB | `PARTIAL` | `PARTIAL` | أُعدّ `.gitattributes` و`shared/models/README.md` وملف CI؛ يتطلب ربط مستودع GitHub لتفعيل Releases وLFS |
| 5 | توحيد `namespace`/`applicationId` + Vite للويب | `PARTIAL` | `PARTIAL` | Web: أُضيف `web/package.json` و`web/vite.config.js` مع إبقاء Vercel zero-build حالياً. Android: أُبقي `namespace="com.example"` و`applicationId="com.aistudio.ptwguide.dgszme"` حفاظاً على توافق التثبيت الحالي |
| 6 | Version Catalog + تحديث الاعتماديات | `PARTIAL` | `PARTIAL` | `gradle/libs.versions.toml` قائم ومُرتب (AGP 9.1.1 / Kotlin 2.4.21)؛ ترقية BOM/Navigation/Coil مجدولة عند التحقق الكامل في CI |
| 7 | `PARITY.md` | `DONE` | `DONE` | هذا الملف |
| 8 | `ARCHITECTURE.md`, `CHANGELOG.md`, `CONTRIBUTING.md`, لقطات الشاشة | `PARTIAL` | `PARTIAL` | التوثيق مكتمل؛ لقطات الشاشة تتطلب جهازاً/محاكياً خارج بيئة البناء النصية |

### [ب] المعمارية
| # | البند | Android | Web | ملاحظات |
|---|---|---|---|---|
| 9 | Hilt + تقسيم ViewModel / تقسيم `app.js` إلى وحدات ES | `DONE` | `DONE` | Android: Hilt + 4 `@HiltViewModel` (`PtwViewModel`, `RegisterAuditViewModel`, `MapGpsViewModel`, `SafetyQuizViewModel`) + 5 UseCases. Web: تقسيم `app.js` إلى `core/`, `store/`, `ui/`, `features/`, `main.js` (وإزالة `app.js` و`math.js` القديمين) |
| 10 | Room بدل SharedPreferences / IndexedDB بدل localStorage + ترحيل | `DONE` | `DONE` | Android: Room (`dgs_zme_ptw.db`, 9 جداول) + `PtwLocalStore` مع ترحيل تلقائي لمرة واحدة من `SharedPreferences`. Web: IndexedDB (`dgs_zme_ptw_db`) مع ترحيل تلقائي لمرة واحدة من `localStorage` |
| 11 | التحقق عند التحميل (`kotlinx.serialization` / مُحقّق JS) | `DONE` | `DONE` | Android: `DatasetValidator.kt` (`kotlinx.serialization.json`). Web: `web/js/core/validator.js` مدمج عند التحميل (بلا اعتماديات خارجية لحفظ نشر Vercel zero-build) |
| 12 | i18n (`strings.xml` ar/en / `ar.json` & `en.json` + مبدّل لغة) | `PARTIAL` | `PARTIAL` | Android: `values/strings.xml` و`values-en/strings.xml` + مبدّل لغة لحظي وRTL/LTR. Web: `web/i18n/{ar,en}.json` و`i18n.js` وزر `#lang-switch-btn`. القشرة/القوائم/الأزرار الرئيسية منقولة؛ بعض النصوص الداخلية داخل الشاشات ما زالت مدمجة للترحيل الكامل لاحقاً |
| 13 | الروابط العميقة (`dgszme://zone/12` / `#/zone/12` + مشاركة) | `DONE` | `DONE` | Android: `intent-filter` في `AndroidManifest.xml` + معالجة `onCreate`/`onNewIntent` + زر مشاركة (`ACTION_SEND`). Web: `web/js/core/router.js` (`#/zone/<id>`) + زر مشاركة (`navigator.share` مع نسخ للحافظة) |
| 14 | فصل الحسابات + ملف القيم الذهبية المشترك | `DONE` | `DONE` | Android: `PurePlantMath.kt` (بلا استيرادات Android/Compose) + `toUtm` + اختبار JUnit `PlantMathGoldenTest`. Web: `web/js/core/math.js` + `toUtm` + `scripts/test-web-golden.mjs`. كلاهما يمران على `shared/golden/math_vectors.json` (`overlaps=65`, `zoneAt(2008,1121)=20`) |

### [و] الجودة والأداء
| # | البند | Android | Web | ملاحظات |
|---|---|---|---|---|
| 45 | اختبارات JUnit/Compose UI وNode/Playwright | `PARTIAL` | `PARTIAL` | Android: 4 ملفات JUnit (`PlantMathGoldenTest`, `DatasetValidatorTest`, `CrashAndDiagLoggerTest`, `UseCasesTest`) تمر بنجاح؛ اختبارات Compose UI تتطلب جهازاً/محاكياً. Web: `test-web-golden.mjs` و`test-web-suite.mjs` (7/7 ناجحة)؛ قالب Playwright جاهز (`web/tests/e2e/smoke.spec.mjs`) لكنه لم يُشغّل لعدم توفر متصفح/Playwright بالبيئة |
| 46 | GitHub Actions matrix (build/lint/tests/APK/Vercel) | `PARTIAL` | `PARTIAL` | `.github/workflows/ci.yml` مُرقّى بمصفوفة Android (`testDebugUnitTest`/`lintDebug`/`assembleDebug`) وفحص Web الشامل لكل الوحدات + `sw.js` + `vercel.json` + نشر Vercel اختياري (`VERCEL_TOKEN`)؛ التشغيل الفعلي يتطلب الدفع إلى GitHub |
| 47 | Baseline Profiles/Macrobenchmark + PWA/SW/Lighthouse | `PARTIAL` | `PARTIAL` | Android: أضيف `androidx.profileinstaller:1.4.1` و`app/src/main/baseline-prof.txt`؛ وحدة Macrobenchmark تتطلب جهازاً فعلياً. Web: أضيف `manifest.webmanifest` و`icons/app.svg` و`sw.js` و`vercel.json` headers و`lighthouse.config.json`؛ قياس Lighthouse الفعلي يتطلب رابط نشر مباشر |
| 48 | تسجيل الأعطال وسجل تشخيص قابل للتصدير | `DONE` | `DONE` | Android: `CrashAndDiagLogger` (حفظ `last_crash.json` + `UncaughtExceptionHandler` + شريط آخر عطل + تصدير/مشاركة `ACTION_SEND` في شاشة الأذونات). Web: `web/js/core/diagnostics.js` (`window.error`/`unhandledrejection` + `localStorage` + تصدير JSON/TXT ونسخ ومسح في شاشة التدقيق) |

### [ج] الخريطة وGPS
| # | البند | Android | Web | ملاحظات قيد المنصة |
|---|---|---|---|---|
| 23 | UTM 38N + Helmert + RMS + كشف الشواذ | `DONE` | `DONE` | تحويل `UTM 38N` + `analyzeCalibration` (RMS وكشف النقاط الشاذة بطريقة leave-one-out RMS collapse للنقاط المؤثرة وmedian لثلاث نقاط) مع شارات الشواذ وعرض قراءة UTM في الشاشتين + اختبارات JUnit وNode ناجحة |
| 24 | التتبع والشاشة مغلقة | `DONE` | `PARTIAL` | Android: `LocationTrackingService` (`foregroundServiceType="location"`) مع قناة إشعار وزر إيقاف يبدأ/يتوقف بأمر المستخدم. **قيد الويب:** المتصفح يوقف GPS عند قفل الشاشة؛ البديل: Screen Wake Lock API + لافتة تحذير واضحة |
| 25 | Hysteresis لتنبيهات 26/29 وحساسية | `DONE` | `DONE` | `stepHazardHysteresis` في الوحدتين النقيتين مع إعداد حساسية (`حساس 1/2`، `عادي 2/3`، `محافظ 3/5`) محفوظ في Room وIndexedDB/حالة الويب |
| 26 | تقطيع `plant_map.png` إلى tiles / deep zoom | `PARTIAL` | `PARTIAL` | أُنشئ سكربت `scripts/slice-map-tiles.mjs` وملف `shared/tiles-manifest.json` (`2490×3300`, `maxZoom=4`, `182` قطعة) وتحسين تنعيم الرسم في الويب (`imageSmoothingQuality='high'`)؛ توليد ملفات PNG الفعلية اختياري بأداة خارجية (ImageMagick/sharp) مع إبقاء الصورة الموحّدة كاحتياط للعمل دون اتصال |
| 27 | أقرب نقطة تجمع مع اتجاه بوصلة | `DONE` | `DONE` | نقطتا تجمع **تخطيطيتان** (`MP-1` المنطقة 1 الإدارة/الاستراحة، `MP-2` المنطقة 28 البوابة الرئيسية — موثقتان بوضوح كـ *"تخطيطي / Schematic"* حتى المسح الميداني) مع علامات `E2` خضراء وخط مسار متقطع وعرض المسافة والاتجاه بالدرجات والبوصلة |
| 28 | طبقة اتجاه الرياح وأثرها على الغاز والمشاعل | `DONE` | `DONE` | إدخال يدوي لاتجاه الرياح (مع أزرار سريعة) + رسم مخروط الانتشار من مشعل المنطقة 26 (`1776, 343`) + تنبيه فوري عند التواجد باتجاه الريح (`isDownwindOfFlare`) |
| 29 | دقة GPS ومؤشر ثقة وتحذير ضعف الإشارة | `DONE` | `DONE` | `gpsConfidence` (`EXCELLENT`/`GOOD`/`FAIR`/`WEAK`) مع شريط ثقة بصري وتحذير واضح عند ضعف الدقة (`>45م`) أو قدم الإشارة (`>20ث`) |

### [د] وحدة التصاريح والسلامة
| # | البند | Android | Web | ملاحظات / قيد المنصة |
|---|---|---|---|---|
| 30 | التصاريح الفعلية ودورة الحالة (`DRAFT→APPROVED→ACTIVE→CLOSED`) | `DONE` | `DONE` | Room v2 (`permits` + `MIGRATION_1_2`) وIndexedDB؛ النوع، المنطقة، المدة، المنفّذ، المصدر، بوابة اكتمال قوائم التحقق قبل `ACTIVE` |
| 31 | مصفوفة SIMOPS لكشف التعارض في المناطق المتجاورة | `DONE` | `DONE` | تعتمد على رسم الجوار الحقيقي `nn` في `shared/plant_data.json` وتُظهر مصفوفة وتنبيهات التعارض الفوري للعمل الساخن/الفضاء المحصور/الحفر/الكهرباء |
| 32 | قوائم تحقق ديناميكية حسب نوع التصريح | `DONE` | `DONE` | قوائم `HOT_WORK`, `CONFINED_SPACE`, `EXCAVATION`, `ELECTRICAL`, `GENERAL` داخل التصاريح وشاشة قوائم التحقق؛ البنود الإلزامية تمنع تفعيل التصريح قبل استيفائها |
| 33 | سجل اختبار الغاز مع حدود LEL/H2S وتنبيه عند التجاوز | `DONE` | `DONE` | Room v2 (`gas_tests`) وIndexedDB؛ تقييم فوري `SAFE`/`WARNING`/`DANGER` لقيم `O2%`, `LEL%`, `H2S ppm`, `CO ppm` مع شارة وتنبيه عند التجاوز |
| 34 | رموز QR لكل منطقة ومعدة + صفحة طباعة للوحات | `DONE` | `DONE` | مشفّر QR داخلي دون اعتماديات (ISO/IEC 18004 v1–v4 ECC-M) يولّد روابط `dgszme://zone/...` و`#/zone/...` + طباعة A4 للوحات. **ملاحظة:** مسح QR بالكاميرا غير مضمّن في هذه المرحلة |
| 35 | وحدة طوارئ (أرقام الاتصال، خطوات الإخلاء، بلاغ سريع) | `PARTIAL` | `PARTIAL` | أرقام اتصال **نموذجية قابلة للتعديل** (موسومة بوضوح كـ placeholder) مع `tel:` + خطوات إخلاء تشير إلى نقاط التجمع التخطيطية `MP-1`/`MP-2` + بلاغ حادث سريع يُحفظ محلياً ويُشارك (بلا خادم مركزي بعد) |
| 36 | نموذج JSA لتحليل المخاطر قابل للتوقيع | `DONE` | `DONE` | خطوات متعددة (النشاط، الخطر، الإجراء الوقائي) + منصتا توقيع لمس (`Canvas`) للمُعدّ والمشرف مع حفظ في Room/IndexedDB |
| 37 | تقارير PDF لكل منطقة أو تصريح بالشعار والتوقيعات | `DONE` | `DONE` | Android: `PdfDocument` أصلي + مشاركة عبر `FileProvider` (تشكيل RTL العربي يعتمد على خط الجهاز). Web: نافذة طباعة A4 آمنة ضد XSS مع `qrToSvg` وتصديق المتصفح `window.print()` |
| 38 | اختبار تدريبي موسّع (`quiz_bank.json` + مستويات + سجل + شهادة) | `DONE` | `DONE` | `shared/quiz_bank.json` (`16` سؤالاً ثنائي اللغة في 3 مستويات + مستوى `ZONES` المولّد) + سجل المحاولات محفوظ في Room/IndexedDB + شهادة PDF/قابلة للطباعة عند تحقيق `≥80%` |

### [هـ] البيانات والأمان
| # | البند | Android | Web | ملاحظات قيد المنصة |
|---|---|---|---|---|
| 39 | أدوار (BiometricPrompt/PIN vs WebCrypto PIN) | `DONE` | `DONE` | `VIEWER`/`EDITOR`/`SUPERVISOR` + تجزئة PIN مملّحة `PBKDF2-SHA256` (100,000 دورة) مع إعداد أول بلا رمز افتراضي، وقفل مؤقت بعد 5 محاولات، و`BiometricPrompt` في Android API 28+ مع تسجيل هوية المعدِّل |
| 40 | سجل تدقيق append-only بسلسلة تجزئة (`SHA-256`) | `DONE` | `DONE` | Room v3 (`audit_chain` + `MIGRATION_2_3`) وIndexedDB؛ أداة تحقق فوري من سلامة السلسلة وكشف أي عبث + تصدير JSON |
| 41 | مزامنة offline-first بواجهة خادم واحدة + حل تعارضات | `PARTIAL` | `PARTIAL` | العقد الموحّد موثّق في `docs/SYNC_PROTOCOL.md` + عميل HTTPS فقط (`GET /sync/pull`) + دمج LWW مع أولوية المشرف وحفظ سجل التعارضات؛ لا يوجد خادم مزامنة منشور في هذه البيئة (يعمل دون اتصال افتراضياً) |
| 42 | تحديث `plant_data.json` عن بُعد بتوقيع | `DONE` | `DONE` | تحقق فعلي من `SHA-256` + توقيع `ECDSA P-256` ومنع خفض الإصدار (`anti-downgrade`) بمفتاح عام موثوق (`SPKI Base64`) واستيراد حزم التحديث الموقّعة (يتطلب مفتاح توقيع خاص لدى المشغل) |
| 43 | نسخ احتياطي واستعادة مشفّرة (Backup rules / AES-GCM) | `DONE` | `DONE` | صيغة `.ptwenc` متبادلة بين Android وWeb بـ `AES-256-GCM` + `PBKDF2-SHA256` (100k) + `backup_rules.xml` و`data_extraction_rules.xml` في أندرويد لاستبعاد التفضيلات المحلية وملفات التصدير المؤقتة |
| 44 | R8 / Network Config / FileProvider / CSP / SRI | `DONE` | `DONE` | Android: `proguard-rules.pro` وتفعيل `isMinifyEnabled`/`isShrinkResources` في `release` + `network_security_config.xml` (منع HTTP غير المشفّر) + مراجعة `file_paths.xml`. Web: ترويسات CSP وHSTS و`Permissions-Policy` في `vercel.json` + مولّد `scripts/generate-sri.mjs` و`web/sri-manifest.json` وسمات `integrity="sha384-..."` في `web/index.html` |

### [ب2] المجسم ثلاثي الأبعاد الحقيقي (GLB)
| # | البند | Android | Web | ملاحظات / قيد المنصة |
|---|---|---|---|---|
| 15 | بنية GLB + إبقاء المحرك الحالي وضعاً خفيفاً | `PARTIAL` | `PARTIAL` | المحرك الخفيف التفاعلي يعمل بكامل ميزاته + فاحص حاويات `glTF 2.0 (.glb)` حقيقي (`GlbEngine.kt`/`glbEngine.js`)؛ العرض الشبكي الكامل بـ SceneView/Three.js `GLTFLoader` مهيأ وينتظر رفع ملفات `.glb` من Navisworks |
| 16 | تحميل GLB لكل منطقة عند الطلب مع LOD وDraco/meshopt | `PARTIAL` | `PARTIAL` | بيان `shared/models/models_manifest.json` (`29` منطقة، `lod0`/`lod1`/`lod2`) + اختيار LOD حسب المسافة والجودة وكشف ضغط `KHR_draco_mesh_compression`/`EXT_meshopt_compression`؛ `availableZones: 0` حتى رفع النماذج |
| 17 | ربط عقد GLB بوسوم المعدات الـ169 عبر mapping مشترك | `DONE` | `DONE` | مولّد `scripts/generate-glb-mapping.mjs` وملف `shared/models/glb_mapping.json` المزامَن للمنصتين يغطي **169/169** معدة بأسماء عقد موحّدة وبدائل وتخصص كل معدة |
| 18 | اختيار المعدة بالنقر (raycast) يفتح بطاقتها | `DONE` | `DONE` | يعمل على المحرك ثلاثي الأبعاد الحالي + دالة `matchNodeToEquipment` تربط عقد GLB المستوردة ببطاقة المعدة |
| 19 | اختيار الجودة تلقائياً حسب إمكانات الجهاز | `DONE` | `DONE` | Android: `ActivityManager.memoryClass`/`isLowRamDevice`/عدد الأنوية. Web: `deviceMemory`/`hardwareConcurrency` → ضبط `LOW`/`MEDIUM`/`HIGH` وسقف DPR وLOD تلقائياً |
| 20 | مستوى قصّ أفقي (section plane) وقياس بالمتر | `DONE` | `DONE` | شريط قصّ أفقي (`1–20 م`) يقصّ المجسمات والخطوط العلوية فورياً + قياس بالمتر الحقيقي باستخدام مقياس Helmert المعاير (وموسوم «تقديري» قبل المعايرة) |
| 21 | طبقات (أنابيب، كهرباء، سلامة، ميكانيك) وتلوين بالمخاطر/التصريح | `DONE` | `DONE` | تصفية فورية للتخصصات الـ4 + أوضاع تلوين (`CAD` / `RISK` / `PERMIT`) مرتبطة مباشرة بمخاطر `plant_data.json` وحالة التصاريح النشطة |
| 22 | جولة بنقاط مشاهدة محفوظة لكل منطقة | `DONE` | `DONE` | حفظ زوايا الكاميرا لكل منطقة في Room وIndexedDB مع تشغيل جولة تلقائية متتابعة وحذف النقاط |

### [ز] تجربة الاستخدام
| # | البند | Android | Web |
|---|---|---|---|
| 49 | وضع الميدان عالي التباين + أزرار القفازات + تخطيط لوحي متكيف | `PLANNED` | `PLANNED` |
| 50 | بحث عربي ذكي (همزات/تاء/تشكيل/أرقام) + صوتي | `PARTIAL` | `PARTIAL` | تطبيع الأرقام الهندية متوفر في إدخال المعايرة فقط |

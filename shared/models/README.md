# Shared 3D Models (`shared/models/`)

هذا المجلد مخصص لملفات المجسمات الحقيقية بصيغة **GLB** (المصدّرة من Navisworks بعد التبسيط وضغط **Draco / meshopt**) لتنفيذ المرحلة **(ب2)** على أندرويد (Filament / SceneView) والويب (Three.js GLTFLoader).

## توصيات التخزين والحدود (Storage & Vercel Limits)
- يُنصح بتتبع ملفات `*.glb` الكبيرة عبر **Git LFS** (انظر `.gitattributes`) أو استضافتها على تخزين خارجي (Cloudflare R2 / S3 / GitHub Releases) مع رابط Manifest موقّع.
- **حدود Vercel (Hobby/Pro):** تجنّب تجاوز 100 MB لكل حزمة نشر ساكنة أو 50 MB لكل ملف منفصل عند البناء. قسّم النموذج لكل منطقة (`zone_01.glb` .. `zone_29.glb`) مع LOD (`_low.glb`, `_high.glb`).
- **ملف الربط المشترك المقترح:** `shared/models/equipment_mapping.json` لربط أسماء عقد GLB بأرقام المعدات الـ169 (`eqIndex`, `pos`, `tag`).

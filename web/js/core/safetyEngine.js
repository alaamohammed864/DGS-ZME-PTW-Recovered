// Pure domain engine for Phase (د): Permits, SIMOPS, Dynamic Checklists, Gas Limits,
// Emergency defaults, JSA models, and Quiz scoring. Mirrors PermitSafetyEngine.kt.

export const PERMIT_TYPES = [
  { code: 'HOT_WORK', labelAr: 'عمل ساخن', labelEn: 'Hot Work', color: '#DC2626' },
  { code: 'CONFINED_SPACE', labelAr: 'فضاء محصور', labelEn: 'Confined Space', color: '#7C3AED' },
  { code: 'EXCAVATION', labelAr: 'حفر', labelEn: 'Excavation', color: '#B45309' },
  { code: 'ELECTRICAL', labelAr: 'كهرباء / LOTO', labelEn: 'Electrical / LOTO', color: '#CA8A04' },
  { code: 'GENERAL', labelAr: 'عمل عام', labelEn: 'General Work', color: '#2563EB' }
];

export const PERMIT_STATUSES = [
  { code: 'DRAFT', labelAr: 'مسودة', labelEn: 'Draft', color: '#64748B' },
  { code: 'APPROVED', labelAr: 'معتمد', labelEn: 'Approved', color: '#0284C7' },
  { code: 'ACTIVE', labelAr: 'نشط', labelEn: 'Active', color: '#16A34A' },
  { code: 'CLOSED', labelAr: 'مغلق', labelEn: 'Closed', color: '#334155' }
];

export function permitTypeInfo(code) {
  return PERMIT_TYPES.find(t => t.code === code) || PERMIT_TYPES[4];
}

export function permitStatusInfo(code) {
  return PERMIT_STATUSES.find(s => s.code === code) || PERMIT_STATUSES[0];
}

export function nextPermitStatus(code) {
  if (code === 'DRAFT') return 'APPROVED';
  if (code === 'APPROVED') return 'ACTIVE';
  if (code === 'ACTIVE') return 'CLOSED';
  return null;
}

export function checklistForType(typeCode) {
  switch (typeCode) {
    case 'HOT_WORK':
      return [
        { key: 'hw_1', textAr: 'إزالة أو تغطية المواد القابلة للاشتعال ضمن نطاق 15 م', textEn: 'Remove or shield flammables within 15 m', required: true },
        { key: 'hw_2', textAr: 'اختبار الغازات (LEL = 0%) قبل البدء وبشكل دوري', textEn: 'Verify gas test (LEL = 0%) before and during work', required: true },
        { key: 'hw_3', textAr: 'توفير طفاية حريق مناسبة ومراقب حريق (Fire Watch)', textEn: 'Assign Fire Watch and suitable extinguisher', required: true },
        { key: 'hw_4', textAr: 'عزل وتفريغ الخطوط والمعدات المجاورة', textEn: 'Isolate and depressurize adjacent lines/vessels', required: true },
        { key: 'hw_5', textAr: 'فحص كوابل اللحام/القواطع ومعدات الوقاية المقاومة للهب', textEn: 'Inspect welding leads and FR PPE', required: true }
      ];
    case 'CONFINED_SPACE':
      return [
        { key: 'cs_1', textAr: 'عزل كامل وفصل إيجابي (Blinding / Spade) وLOTO', textEn: 'Positive isolation (blinding/spading) and LOTO', required: true },
        { key: 'cs_2', textAr: 'اختبار الغاز (O2 19.5–23.5%، LEL < 5%، H2S < 5 ppm)', textEn: 'Gas test verified (O2, LEL, H2S, CO)', required: true },
        { key: 'cs_3', textAr: 'تهوية ميكانيكية مستمرة وتعيين مراقب دخول (Standby)', textEn: 'Continuous ventilation and Standby Attendant', required: true },
        { key: 'cs_4', textAr: 'خطة إنقاذ وجهاز تنفس (SCBA/Escape) وحزام أمان', textEn: 'Rescue plan, harness, and breathing apparatus ready', required: true },
        { key: 'cs_5', textAr: 'سجل دخول وخروج العاملين والتحقق من الإضاءة الآمنة', textEn: 'Entry log maintained with intrinsically safe lighting', required: true }
      ];
    case 'EXCAVATION':
      return [
        { key: 'ex_1', textAr: 'مسح وكشف الخدمات الأرضية (كابلات/أنابيب/اتصالات)', textEn: 'Locate underground utilities (cables/pipelines)', required: true },
        { key: 'ex_2', textAr: 'تدعيم الجوانب أو ميول آمنة وتحديد نقاط الدخول/الخروج', textEn: 'Shoring/sloping and safe access/egress ladders', required: true },
        { key: 'ex_3', textAr: 'حواجز ولوحات تحذيرية وإضاءة ليلية حول الحفر', textEn: 'Barricades, warning signage, and night lighting', required: true },
        { key: 'ex_4', textAr: 'اختبار غاز للحفر الأعمق من 1.2 م عند الاقتراب من هيدروكربون', textEn: 'Gas test for trenches > 1.2 m near hydrocarbon areas', required: true },
        { key: 'ex_5', textAr: 'إبعاد نواتج الحفر والمعدات الثقيلة مسافة آمنة', textEn: 'Keep spoil piles and heavy vehicles clear of edge', required: true }
      ];
    case 'ELECTRICAL':
      return [
        { key: 'el_1', textAr: 'عزل القاطع وتنفيذ قفل ووسم (LOTO) معتمد', textEn: 'Isolate breaker and apply Lockout/Tagout (LOTO)', required: true },
        { key: 'el_2', textAr: 'فحص انعدام الجهد بجهاز معاير ومعتمد', textEn: 'Verify zero energy with calibrated voltage tester', required: true },
        { key: 'el_3', textAr: 'أدوات معزولة ومعدات وقاية من القوس الكهربائي', textEn: 'Insulated tools and arc-flash PPE verified', required: true },
        { key: 'el_4', textAr: 'تأريض الأجزاء المعزولة عند الجهد المتوسط/العالي', textEn: 'Temporary earthing applied where required', required: true },
        { key: 'el_5', textAr: 'مراعاة أنظمة الإطفاء الغازي (INERGEN) وغرف البطاريات', textEn: 'Verify INERGEN/battery room hazard controls', required: true }
      ];
    default:
      return [
        { key: 'gn_1', textAr: 'إحاطة فريق العمل (Toolbox Talk) بنطاق المخاطر', textEn: 'Conduct Toolbox Talk on task scope & hazards', required: true },
        { key: 'gn_2', textAr: 'فحص الأدوات والمعدات ومعدات الوقاية الأساسية', textEn: 'Inspect hand tools and standard PPE', required: true },
        { key: 'gn_3', textAr: 'معرفة أقرب نقطة تجمع ومسار هروب وطفاية', textEn: 'Confirm nearest muster point, exit route & extinguisher', required: true },
        { key: 'gn_4', textAr: 'تأمين وترتيب موقع العمل (Housekeeping)', textEn: 'Barricade work zone and maintain housekeeping', required: true }
      ];
  }
}

export function isChecklistComplete(permit) {
  const checked = new Set(permit.checkedKeys || []);
  return checklistForType(permit.type).filter(i => i.required).every(i => checked.has(i.key));
}

export function evaluateSimops(permits, neighborsMap = {}) {
  const live = (permits || []).filter(p => p.status === 'APPROVED' || p.status === 'ACTIVE');
  const conflicts = [];
  for (let i = 0; i < live.length; i++) {
    for (let j = i + 1; j < live.length; j++) {
      const a = live[i];
      const b = live[j];
      const same = Number(a.areaId) === Number(b.areaId);
      const nbA = neighborsMap[String(a.areaId)] || neighborsMap[a.areaId] || [];
      const nbB = neighborsMap[String(b.areaId)] || neighborsMap[b.areaId] || [];
      const adj = !same && (nbA.includes(Number(b.areaId)) || nbB.includes(Number(a.areaId)));
      if (!same && !adj) continue;

      const pair = new Set([a.type, b.type]);
      const flare = Number(a.areaId) === 26 || Number(b.areaId) === 26;
      let severity = 'WARNING';
      let reasonAr = '';
      let reasonEn = '';

      if (same && pair.has('HOT_WORK') && pair.has('CONFINED_SPACE')) {
        severity = 'CRITICAL';
        reasonAr = `عمل ساخن متزامن مع فضاء محصور في المنطقة ${a.areaId}`;
        reasonEn = `Hot Work overlapping Confined Space in Zone ${a.areaId}`;
      } else if (same && flare && pair.has('HOT_WORK')) {
        severity = 'CRITICAL';
        reasonAr = 'عمل ساخن داخل منطقة المشاعل (26) بالتزامن مع تصريح آخر';
        reasonEn = 'Hot Work in Flare Zone 26 with concurrent permit';
      } else if (same && pair.has('ELECTRICAL') && pair.has('EXCAVATION')) {
        severity = 'CRITICAL';
        reasonAr = `أعمال حفر متزامنة مع أعمال كهربائية في المنطقة ${a.areaId}`;
        reasonEn = `Excavation overlapping Electrical work in Zone ${a.areaId}`;
      } else if (same && a.type === 'HOT_WORK' && b.type === 'HOT_WORK') {
        severity = 'CRITICAL';
        reasonAr = `تصريحا عمل ساخن متزامنان في المنطقة ${a.areaId}`;
        reasonEn = `Multiple Hot Work permits in Zone ${a.areaId}`;
      } else if (same) {
        severity = 'WARNING';
        reasonAr = `تصريحان متزامنان في نفس المنطقة ${a.areaId} — يتطلب تنسيق مشرفين`;
        reasonEn = `Concurrent permits in Zone ${a.areaId} — supervisor coordination needed`;
      } else if (pair.has('HOT_WORK') && (pair.has('CONFINED_SPACE') || flare)) {
        severity = 'CRITICAL';
        reasonAr = `عمل ساخن بمحاذاة فضاء محصور/مشاعل (منطقة ${a.areaId} و${b.areaId})`;
        reasonEn = `Hot Work adjacent to Confined Space/Flare (Zones ${a.areaId} & ${b.areaId})`;
      } else {
        severity = 'WARNING';
        reasonAr = `أعمال متجاورة بين المنطقتين ${a.areaId} و${b.areaId}`;
        reasonEn = `Adjacent simultaneous work between Zones ${a.areaId} & ${b.areaId}`;
      }

      conflicts.push({
        permitAId: a.id, permitANo: a.permitNo,
        permitBId: b.id, permitBNo: b.permitNo,
        areaA: Number(a.areaId), areaB: Number(b.areaId),
        sameArea: same, severity, reasonAr, reasonEn
      });
    }
  }
  return conflicts.sort((x, y) => (y.severity === 'CRITICAL' ? 1 : 0) - (x.severity === 'CRITICAL' ? 1 : 0));
}

export function evaluateGasReading(o2Percent, lelPercent, h2sPpm, coPpm) {
  let level = 'SAFE';
  const rank = { SAFE: 0, WARNING: 1, DANGER: 2 };
  const alertsAr = [];
  const alertsEn = [];
  const raise = (to, ar, en) => {
    if (rank[to] > rank[level]) level = to;
    alertsAr.push(ar);
    alertsEn.push(en);
  };

  if (o2Percent < 19.5 || o2Percent > 23.5) {
    raise('DANGER', `نسبة O2 خارج النطاق الآمن (${o2Percent}%)`, `O2 outside safe range (${o2Percent}%)`);
  }
  if (lelPercent >= 10) raise('DANGER', `LEL تجاوز حد الخطر (${lelPercent}% ≥ 10%)`, `LEL DANGER (${lelPercent}% >= 10%)`);
  else if (lelPercent >= 5) raise('WARNING', `LEL مرتفع (${lelPercent}% ≥ 5%)`, `LEL WARNING (${lelPercent}% >= 5%)`);

  if (h2sPpm >= 10) raise('DANGER', `H2S تجاوز حد الخطر (${h2sPpm} ppm ≥ 10)`, `H2S DANGER (${h2sPpm} ppm >= 10)`);
  else if (h2sPpm >= 5) raise('WARNING', `H2S مرتفع (${h2sPpm} ppm ≥ 5)`, `H2S WARNING (${h2sPpm} ppm >= 5)`);

  if (coPpm >= 35) raise('DANGER', `CO تجاوز حد الخطر (${coPpm} ppm ≥ 35)`, `CO DANGER (${coPpm} ppm >= 35)`);
  else if (coPpm >= 25) raise('WARNING', `CO مرتفع (${coPpm} ppm ≥ 25)`, `CO WARNING (${coPpm} ppm >= 25)`);

  return { level, alertsAr, alertsEn };
}

export const DEFAULT_EMERGENCY_CONTACTS = [
  { id: 'ccr', roleAr: 'غرفة التحكم الرئيسية (CCR)', roleEn: 'Central Control Room (CCR)', phone: '0000', isPlaceholder: true },
  { id: 'fire', roleAr: 'الإطفاء والاستجابة للطوارئ', roleEn: 'Fire Brigade & ERT', phone: '115', isPlaceholder: true },
  { id: 'hse', roleAr: 'مشرف السلامة المناوب (HSE)', roleEn: 'HSE Duty Officer', phone: '0000', isPlaceholder: true },
  { id: 'med', roleAr: 'العيادة / الإسعاف الميداني', roleEn: 'Medical / First Aid', phone: '122', isPlaceholder: true }
];

export function scoreQuizAttempt(correctCount, totalCount, passPercent = 80) {
  if (!totalCount || totalCount <= 0) return { percent: 0, passed: false };
  const percent = Math.floor((correctCount * 100) / totalCount);
  return { percent, passed: percent >= passPercent };
}

export function nextCertificateId(timestampMs, level) {
  const code = String(level || 'GEN').slice(0, 3).toUpperCase();
  const tail = String(Math.floor(timestampMs / 1000) % 100000).padStart(5, '0');
  return `PTW-${code}-${tail}`;
}

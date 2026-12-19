// Pure ES module math engine shared algorithmically with Android PurePlantMath.kt
// Also attaches to window.PlantMath when running in a browser for classic script interop.

export const DEFAULT_WORLD_UNITS_PER_METER = 1.8133;
export const DEFAULT_REFERENCE_POINT = {
  wx: 1875.7,
  wy: 1756.0,
  lat: 30.4131707,
  lon: 47.6091658,
  label: 'جملون / بناية الاستراحة'
};

const polyCache = new Map();
const areaCache = new Map();

export function mapPolygon(zp) {
  if (polyCache.has(zp.id)) return polyCache.get(zp.id);
  const pts = zp.p.map(([x, z]) => [2190 + 10 * x, 1240 + 10 * z]);
  polyCache.set(zp.id, pts);
  return pts;
}

export function polygonArea(points) {
  if (!points || points.length < 3) return 0;
  let a = 0;
  for (let i = 0; i < points.length; i++) {
    const p = points[i];
    const q = points[(i + 1) % points.length];
    a += p[0] * q[1] - q[0] * p[1];
  }
  return Math.abs(a / 2);
}

export function pointInPolygon(x, y, poly) {
  let inside = false;
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
    const pi = poly[i];
    const pj = poly[j];
    if ((pi[1] > y) !== (pj[1] > y) &&
        x < ((pj[0] - pi[0]) * (y - pi[1])) / (pj[1] - pi[1]) + pi[0]) {
      inside = !inside;
    }
  }
  return inside;
}

export function zoneAt(wx, wy, zonePolygons) {
  let bestId = 0;
  let bestArea = Infinity;
  for (const zp of Object.values(zonePolygons)) {
    const mp = mapPolygon(zp);
    let area = areaCache.get(zp.id);
    if (area === undefined) {
      area = polygonArea(mp);
      areaCache.set(zp.id, area);
    }
    if (area < bestArea && pointInPolygon(wx, wy, mp)) {
      bestId = zp.id;
      bestArea = area;
    }
  }
  return bestId;
}

export function enu(lat, lon, originLat, originLon) {
  const latRad = (originLat * Math.PI) / 180;
  const mPerDegLat = 111132.92 - 559.82 * Math.cos(2 * latRad) + 1.175 * Math.cos(4 * latRad);
  const mPerDegLon = 111412.84 * Math.cos(latRad) - 93.5 * Math.cos(3 * latRad);
  const dx = (lon - originLon) * mPerDegLon;
  const dy = (lat - originLat) * mPerDegLat;
  return [dx, dy];
}

export function distanceMeters(lat1, lon1, lat2, lon2) {
  const [dx, dy] = enu(lat2, lon2, lat1, lon1);
  return Math.hypot(dx, dy);
}

export function toUtm(latDeg, lonDeg) {
  const zone = (Math.floor((lonDeg + 180) / 6) % 60) + 1;
  const a = 6378137.0;
  const eccSq = 0.00669438;
  const k0 = 0.9996;
  const latRad = (latDeg * Math.PI) / 180;
  const lonRad = (lonDeg * Math.PI) / 180;
  const lonOriginRad = (((zone - 1) * 6 - 180 + 3) * Math.PI) / 180;
  const eccPrimeSq = eccSq / (1 - eccSq);
  const n = a / Math.sqrt(1 - eccSq * Math.sin(latRad) ** 2);
  const t = Math.tan(latRad) ** 2;
  const c = eccPrimeSq * Math.cos(latRad) ** 2;
  const aa = Math.cos(latRad) * (lonRad - lonOriginRad);
  const m = a * (
    (1 - eccSq / 4 - 3 * eccSq ** 2 / 64 - 5 * eccSq ** 3 / 256) * latRad -
    (3 * eccSq / 8 + 3 * eccSq ** 2 / 32 + 45 * eccSq ** 3 / 1024) * Math.sin(2 * latRad) +
    (15 * eccSq ** 2 / 256 + 45 * eccSq ** 3 / 1024) * Math.sin(4 * latRad) -
    (35 * eccSq ** 3 / 3072) * Math.sin(6 * latRad)
  );
  const easting = k0 * n * (
    aa + (1 - t + c) * aa ** 3 / 6 +
    (5 - 18 * t + t ** 2 + 72 * c - 58 * eccPrimeSq) * aa ** 5 / 120
  ) + 500000.0;
  let northing = k0 * (
    m + n * Math.tan(latRad) * (
      aa ** 2 / 2 + (5 - t + 9 * c + 4 * c ** 2) * aa ** 4 / 24 +
      (61 - 58 * t + t ** 2 + 600 * c - 330 * eccPrimeSq) * aa ** 6 / 720
    )
  );
  if (latDeg < 0) northing += 10000000.0;
  return { zone, easting, northing };
}

export function isInsidePlantBounds(wx, wy) {
  return wx >= 1100 && wx <= 3300 && wy >= -100 && wy <= 2600;
}

function singlePointTransform(pt) {
  return {
    p: DEFAULT_WORLD_UNITS_PER_METER,
    q: 0,
    tx: pt.wx,
    ty: pt.wy,
    originLat: pt.lat,
    originLon: pt.lon,
    errorMeters: 0
  };
}

export function solveCalibration(cal) {
  if (!cal || cal.length === 0) return null;
  if (cal.length === 1) return singlePointTransform(cal[0]);

  const origin = cal[0];
  let maxSpan = 0;
  for (const c of cal) {
    const d = distanceMeters(origin.lat, origin.lon, c.lat, c.lon);
    if (d > maxSpan) maxSpan = d;
  }
  if (maxSpan < 2.0) return singlePointTransform(cal[cal.length - 1]);

  const m = Array.from({ length: 4 }, () => new Array(5).fill(0));
  const rows = [];
  for (const c of cal) {
    const [ex, ey] = enu(c.lat, c.lon, origin.lat, origin.lon);
    rows.push([[ex, ey, 1, 0], c.wx]);
    rows.push([[-ey, ex, 0, 1], c.wy]);
  }
  for (const [vec, target] of rows) {
    for (let i = 0; i < 4; i++) {
      for (let j = 0; j < 4; j++) m[i][j] += vec[i] * vec[j];
      m[i][4] += vec[i] * target;
    }
  }
  for (let i = 0; i < 4; i++) {
    let pv = i;
    for (let r = i + 1; r < 4; r++) {
      if (Math.abs(m[r][i]) > Math.abs(m[pv][i])) pv = r;
    }
    const tmp = m[i];
    m[i] = m[pv];
    m[pv] = tmp;
    if (Math.abs(m[i][i]) < 1e-6) return singlePointTransform(cal[cal.length - 1]);
    for (let r = 0; r < 4; r++) {
      if (r !== i) {
        const f = m[r][i] / m[i][i];
        for (let j = i; j <= 4; j++) m[r][j] -= f * m[i][j];
      }
    }
  }
  const p = m[0][4] / m[0][0];
  const q = m[1][4] / m[1][1];
  const tx = m[2][4] / m[2][2];
  const ty = m[3][4] / m[3][3];
  let sqErr = 0;
  for (const c of cal) {
    const [ex, ey] = enu(c.lat, c.lon, origin.lat, origin.lon);
    const wx = p * ex + q * ey + tx;
    const wy = q * ex - p * ey + ty;
    sqErr += (wx - c.wx) ** 2 + (wy - c.wy) ** 2;
  }
  const scale = Math.hypot(p, q);
  if (scale < 1e-6) return singlePointTransform(cal[cal.length - 1]);
  return {
    p, q, tx, ty,
    originLat: origin.lat,
    originLon: origin.lon,
    errorMeters: Math.sqrt(sqErr / cal.length) / scale
  };
}

export function toWorld(lat, lon, tf) {
  const [ex, ey] = enu(lat, lon, tf.originLat, tf.originLon);
  return [tf.p * ex + tf.q * ey + tf.tx, tf.q * ex - tf.p * ey + tf.ty];
}

export function auditEquipmentType(tag, desc) {
  const s = `${tag} ${desc}`.toLowerCase();
  if (/pump/.test(s)) return 'مضخة';
  if (/tank|drum|receiver|boot|vessel|separator/.test(s)) return 'خزان / وعاء';
  if (/heater|economizer|cooler|exchanger/.test(s)) return 'مسخن / مبادل';
  if (/filter|coalescer/.test(s)) return 'مرشح';
  if (/package|skid|unit/.test(s)) return 'حزمة / وحدة';
  if (/house|building|shelter|substation|ler/.test(s)) return 'مبنى / مظلة';
  if (/metering/.test(s)) return 'حزمة قياس';
  if (/pond|sump/.test(s)) return 'حوض / تجميع';
  return 'معدة';
}

export function computeOverlapCount(models3d, gap = 0.6) {
  function footprint(q) {
    const t = q.type, a = q.a, b = q.b;
    if (t === 0) { const s = a > 0 ? a : 1; return [2 * s, 0.9 * s]; }
    if (t === 1 || t === 4) return [2 * a, 2 * a];
    if (t === 2 || t === 3) return [a + 2 * b, 2 * b];
    if (t === 10) return [2.2, 2.2];
    if (t === 11) return [2 * a + 1.2, 2 * a];
    return [a, b];
  }
  function corners(q) {
    const [fw, fd] = footprint(q);
    const w = fw + gap, d = fd + gap;
    const c = Math.cos(q.rot), s = Math.sin(q.rot);
    const pts = [[-w / 2, -d / 2], [w / 2, -d / 2], [w / 2, d / 2], [-w / 2, d / 2]];
    return pts.map(([px, pz]) => [q.x + px * c + pz * s, q.z - px * s + pz * c]);
  }
  function hit(a, b) {
    for (const poly of [a, b]) {
      for (let i = 0; i < 4; i++) {
        const p0 = poly[i], p1 = poly[(i + 1) % 4];
        const ex = p1[0] - p0[0], ey = p1[1] - p0[1];
        const len = Math.hypot(ex, ey);
        if (len < 1e-6) continue;
        const nx = -ey / len, ny = ex / len;
        let minA = Infinity, maxA = -Infinity;
        for (const p of a) { const v = p[0] * nx + p[1] * ny; if (v < minA) minA = v; if (v > maxA) maxA = v; }
        let minB = Infinity, maxB = -Infinity;
        for (const p of b) { const v = p[0] * nx + p[1] * ny; if (v < minB) minB = v; if (v > maxB) maxB = v; }
        if (maxA < minB || maxB < minA) return false;
      }
    }
    return true;
  }
  const cbs = models3d.map(q => {
    const cs = corners(q);
    const xs = cs.map(p => p[0]), zs = cs.map(p => p[1]);
    return { cs, minX: Math.min(...xs), maxX: Math.max(...xs), minZ: Math.min(...zs), maxZ: Math.max(...zs) };
  });
  let ov = 0;
  for (let i = 0; i < models3d.length; i++) {
    for (let j = i + 1; j < models3d.length; j++) {
      if (models3d[i].eqIndex >= 0 && models3d[i].eqIndex === models3d[j].eqIndex) continue;
      const A = cbs[i], B = cbs[j];
      if (A.maxX < B.minX || B.maxX < A.minX || A.maxZ < B.minZ || B.maxZ < A.minZ) continue;
      if (hit(A.cs, B.cs)) ov++;
    }
  }
  return ov;
}

export function buildAudit(dataset, activeRecords, activeModels) {
  const linkedSet = new Set(activeModels.filter(m => m.eqIndex >= 0).map(m => m.eqIndex));
  const tagCounts = new Map();
  const missingItems = [];
  let linkedCount = 0;
  let byOthersCount = 0;

  for (const rec of activeRecords) {
    if (/by others/i.test(rec.tag)) byOthersCount++;
    const normTag = rec.tag.toUpperCase().replace(/\s+/g, '');
    tagCounts.set(normTag, (tagCounts.get(normTag) || 0) + 1);
    if (rec.index >= 0 && linkedSet.has(rec.index)) linkedCount++;
    else missingItems.push(rec);
  }

  const duplicateTags = Array.from(tagCounts.entries())
    .filter(([, cnt]) => cnt > 1)
    .sort((a, b) => b[1] - a[1]);

  const areaRows = dataset.zones.map(z => {
    const zItems = activeRecords.filter(r => r.areaId === z.id);
    const zLinked = zItems.filter(r => r.index >= 0 && linkedSet.has(r.index)).length;
    const notes = dataset.areaRef[String(z.id)] || [];
    return { id: z.id, nameAr: z.nameAr, items: zItems.length, linked: zLinked, missing: zItems.length - zLinked, notes };
  });

  const total = activeRecords.length;
  return {
    totalRecords: total,
    linkedCount,
    missingItems,
    duplicateTags,
    byOthersCount,
    overlapCount: computeOverlapCount(activeModels, 0.6),
    coveragePercent: total > 0 ? Math.floor((linkedCount * 100) / total) : 0,
    areaRows
  };
}

export function parseHexToRgb(hex) {
  const clean = (hex || '#607D8B').trim().replace('#', '');
  const num = parseInt(clean.length === 6 ? clean : '607D8B', 16);
  return [(num >> 16) & 255, (num >> 8) & 255, num & 255];
}

export function isDarkHex(hex) {
  const [r, g, b] = parseHexToRgb(hex);
  return (0.299 * r + 0.587 * g + 0.114 * b) / 255 < 0.52;
}

export function buildGpxXml(track, name = 'PTW_Track') {
  const nowIso = new Date().toISOString();
  let xml = `<?xml version="1.0" encoding="UTF-8"?><gpx version="1.1" creator="PTW DGS ZME" xmlns="http://www.topografix.com/GPX/1/1"><metadata><name>${name}</name><time>${nowIso}</time></metadata><trk><name>${name}</name><trkseg>`;
  let prevT = 0;
  track.forEach((pt, idx) => {
    if (idx > 0 && pt.timeMs - prevT > 60000) xml += '</trkseg><trkseg>';
    xml += `<trkpt lat="${pt.lat}" lon="${pt.lon}"><time>${new Date(pt.timeMs).toISOString()}</time><extensions><accuracy_m>${pt.accMeters}</accuracy_m></extensions></trkpt>`;
    prevT = pt.timeMs;
  });
  xml += '</trkseg></trk></gpx>';
  return xml;
}

export function buildRegisterCsv(rows) {
  const q = s => `"${String(s || '').replace(/"/g, '""')}"`;
  const lines = ['Area,POS,Tag,Description,Type,Supplier,Model status,Position status,Record status'];
  for (const r of rows) {
    const type = auditEquipmentType(r.tag, r.desc);
    const supplier = /by others/i.test(r.tag) ? 'BY OTHERS' : '';
    const modelStatus = r.hasModel ? 'Modeled (Linked)' : 'No 3D model';
    const recStatus = r.isAdded ? 'Added' : r.isDeleted ? 'Deleted' : r.isModified ? 'Modified' : 'Original';
    lines.push([r.areaId, r.pos, r.tag, r.desc, type, supplier, modelStatus, 'Proposed / Unverified', recStatus].map(q).join(','));
  }
  return '\uFEFF' + lines.join('\r\n');
}

export function parseCsv(text) {
  const rows = [];
  let row = [];
  let cell = '';
  let inQuotes = false;
  const clean = text.replace(/^\uFEFF/, '');
  for (let i = 0; i < clean.length; i++) {
    const ch = clean[i];
    if (inQuotes) {
      if (ch === '"' && clean[i + 1] === '"') {
        cell += '"';
        i++;
      } else if (ch === '"') {
        inQuotes = false;
      } else {
        cell += ch;
      }
    } else {
      if (ch === '"') inQuotes = true;
      else if (ch === ',') { row.push(cell); cell = ''; }
      else if (ch === '\n' || ch === '\r') {
        if (ch === '\r' && clean[i + 1] === '\n') i++;
        row.push(cell);
        if (row.some(c => c.trim().length > 0)) rows.push(row);
        row = [];
        cell = '';
      } else {
        cell += ch;
      }
    }
  }
  if (cell.length > 0 || row.length > 0) {
    row.push(cell);
    if (row.some(c => c.trim().length > 0)) rows.push(row);
  }
  return rows;
}

// ------------------------------------------------------------------
// Phase (ج): GPS, Calibration Outliers, Muster, Wind & Confidence
// ------------------------------------------------------------------

export function analyzeCalibration(cal) {
  const tf = solveCalibration(cal);
  if (!tf) return { transform: null, rmsMeters: 0, maxMeters: 0, residuals: [], outlierIndices: [] };
  if (cal.length <= 1) {
    return {
      transform: tf,
      rmsMeters: 0,
      maxMeters: 0,
      residuals: cal.map((_, index) => ({ index, residualMeters: 0, isOutlier: false })),
      outlierIndices: []
    };
  }
  const ppm = Math.max(1e-6, Math.hypot(tf.p, tf.q));
  const rawMeters = cal.map(pt => {
    const [px, py] = toWorld(pt.lat, pt.lon, tf);
    return Math.hypot(px - pt.wx, py - pt.wy) / ppm;
  });
  const rms = Math.sqrt(rawMeters.reduce((s, v) => s + v * v, 0) / rawMeters.length);
  const maxMeters = Math.max(...rawMeters);
  const sorted = rawMeters.slice().sort((a, b) => a - b);
  const median = sorted.length % 2 === 1
    ? sorted[Math.floor(sorted.length / 2)]
    : (sorted[sorted.length / 2 - 1] + sorted[sorted.length / 2]) / 2;
  const medThreshold = Math.max(8.0, median * 2.5);
  const subRmsList = (cal.length >= 4 && rms > 5.0)
    ? cal.map((_, index) => {
        const subset = cal.filter((__, j) => j !== index);
        const subTf = solveCalibration(subset);
        if (!subTf) return null;
        const subPpm = Math.max(1e-6, Math.hypot(subTf.p, subTf.q));
        const subErrSq = subset.reduce((acc, pt) => {
          const [px, py] = toWorld(pt.lat, pt.lon, subTf);
          const e = Math.hypot(px - pt.wx, py - pt.wy) / subPpm;
          return acc + e * e;
        }, 0);
        return Math.sqrt(subErrSq / subset.length);
      })
    : [];
  const validSubRms = subRmsList.filter(v => v !== null);
  const minSubRms = validSubRms.length > 0 ? Math.min(...validSubRms) : Infinity;
  const residuals = rawMeters.map((residualMeters, index) => {
    let isOutlier = false;
    if (cal.length >= 4 && rms > 5.0) {
      const subRms = subRmsList[index];
      if (subRms !== null && subRms !== undefined) {
        const isCollapse = subRms < rms * 0.45 && subRms <= minSubRms * 1.5 + 0.5;
        const isResidualOutlier = residualMeters > medThreshold && subRms < rms * 0.70;
        isOutlier = isCollapse || isResidualOutlier;
      }
    } else if (cal.length === 3) {
      isOutlier = residualMeters > medThreshold;
    }
    return { index, residualMeters, isOutlier };
  });
  return {
    transform: tf,
    rmsMeters: rms,
    maxMeters,
    residuals,
    outlierIndices: residuals.filter(r => r.isOutlier).map(r => r.index)
  };
}

export function gpsConfidence(accMeters, ageMs = 0) {
  const stale = ageMs > 20000;
  if (stale || accMeters > 45) {
    const scorePercent = stale ? 15 : accMeters > 90 ? 10 : 25;
    return {
      level: 'WEAK',
      labelAr: stale ? 'إشارة قديمة/متوقفة' : `ضعيف (±${Math.round(accMeters)} م)`,
      labelEn: stale ? 'Stale signal' : `Weak (±${Math.round(accMeters)} m)`,
      scorePercent,
      isWeakOrStale: true
    };
  }
  if (accMeters <= 8) {
    return { level: 'EXCELLENT', labelAr: `ممتاز (±${Math.round(accMeters)} م)`, labelEn: `Excellent (±${Math.round(accMeters)} m)`, scorePercent: 95, isWeakOrStale: false };
  }
  if (accMeters <= 20) {
    return { level: 'GOOD', labelAr: `جيد (±${Math.round(accMeters)} م)`, labelEn: `Good (±${Math.round(accMeters)} m)`, scorePercent: 76, isWeakOrStale: false };
  }
  return { level: 'FAIR', labelAr: `متوسط (±${Math.round(accMeters)} م)`, labelEn: `Fair (±${Math.round(accMeters)} m)`, scorePercent: 50, isWeakOrStale: false };
}

export const SCHEMATIC_MUSTER_POINTS = [
  { id: 'MP-1', zoneId: 1, labelAr: 'نقطة تجمع الاستراحة / الإدارة (تخطيطي)', labelEn: 'Admin / Rest Muster (Schematic)', wx: 1875.7, wy: 1756.0, isSchematic: true },
  { id: 'MP-2', zoneId: 28, labelAr: 'نقطة تجمع البوابة الرئيسية (تخطيطي)', labelEn: 'Main Gate Muster (Schematic)', wx: 1967.0, wy: 2119.0, isSchematic: true }
];

export const FLARE_ZONE_26_WX = 1776.0;
export const FLARE_ZONE_26_WY = 343.0;

export function cardinalAr(bearingDeg) {
  const dirs = ['شمال', 'شمال شرق', 'شرق', 'جنوب شرق', 'جنوب', 'جنوب غرب', 'غرب', 'شمال غرب'];
  const norm = ((bearingDeg % 360) + 360) % 360;
  return dirs[Math.floor((norm + 22.5) / 45) % 8];
}

export function nearestMusterPoint(wx, wy, tf) {
  const ppm = tf ? Math.hypot(tf.p, tf.q) : DEFAULT_WORLD_UNITS_PER_METER;
  const safePpm = ppm > 0.05 ? ppm : DEFAULT_WORLD_UNITS_PER_METER;
  let best = SCHEMATIC_MUSTER_POINTS[0];
  let bestD = Infinity;
  for (const mp of SCHEMATIC_MUSTER_POINTS) {
    const d = Math.hypot(mp.wx - wx, mp.wy - wy);
    if (d < bestD) { bestD = d; best = mp; }
  }
  const dx = best.wx - wx;
  const dy = best.wy - wy;
  const distanceMeters = bestD / safePpm;
  let bearingDeg;
  if (tf) {
    const det = tf.p * tf.p + tf.q * tf.q;
    const east = (tf.p * dx + tf.q * dy) / det;
    const north = (tf.q * dx - tf.p * dy) / det;
    bearingDeg = ((Math.atan2(east, north) * 180) / Math.PI + 360) % 360;
  } else {
    bearingDeg = ((Math.atan2(dx, -dy) * 180) / Math.PI + 360) % 360;
  }
  return { point: best, distanceMeters, bearingDeg, cardinalAr: cardinalAr(bearingDeg) };
}

export function isDownwindOfFlare(wx, wy, windFromDeg, tf, maxDistanceMeters = 260, halfAngleDeg = 32) {
  const ppm = tf ? Math.hypot(tf.p, tf.q) : DEFAULT_WORLD_UNITS_PER_METER;
  const safePpm = ppm > 0.05 ? ppm : DEFAULT_WORLD_UNITS_PER_METER;
  const dx = wx - FLARE_ZONE_26_WX;
  const dy = wy - FLARE_ZONE_26_WY;
  const distM = Math.hypot(dx, dy) / safePpm;
  if (distM > maxDistanceMeters || distM < 1) return false;
  const blowToDeg = (windFromDeg + 180) % 360;
  let userDeg;
  if (tf) {
    const det = tf.p * tf.p + tf.q * tf.q;
    const east = (tf.p * dx + tf.q * dy) / det;
    const north = (tf.q * dx - tf.p * dy) / det;
    userDeg = ((Math.atan2(east, north) * 180) / Math.PI + 360) % 360;
  } else {
    userDeg = ((Math.atan2(dx, -dy) * 180) / Math.PI + 360) % 360;
  }
  const diff = Math.abs(((userDeg - blowToDeg + 540) % 360) - 180);
  return diff <= halfAngleDeg;
}

export function stepHazardHysteresis(state, candidateKey, confirmRequired = 2, clearRequired = 3) {
  const cReq = Math.max(1, confirmRequired);
  const clrReq = Math.max(1, clearRequired);
  if (candidateKey) {
    if (candidateKey === state.activeKey) {
      return { ...state, pendingKey: '', pendingHits: 0, missCount: 0 };
    }
    const hits = state.pendingKey === candidateKey ? state.pendingHits + 1 : 1;
    if (hits >= cReq) {
      return { activeKey: candidateKey, pendingKey: '', pendingHits: 0, missCount: 0 };
    }
    return { ...state, pendingKey: candidateKey, pendingHits: hits, missCount: 0 };
  }
  if (!state.activeKey) return { activeKey: '', pendingKey: '', pendingHits: 0, missCount: 0 };
  const misses = state.missCount + 1;
  if (misses >= clrReq) return { activeKey: '', pendingKey: '', pendingHits: 0, missCount: 0 };
  return { ...state, pendingKey: '', pendingHits: 0, missCount: misses };
}

export const PlantMath = {
  DEFAULT_WORLD_UNITS_PER_METER,
  DEFAULT_REFERENCE_POINT,
  SCHEMATIC_MUSTER_POINTS,
  FLARE_ZONE_26_WX,
  FLARE_ZONE_26_WY,
  mapPolygon,
  polygonArea,
  pointInPolygon,
  zoneAt,
  enu,
  distanceMeters,
  toUtm,
  isInsidePlantBounds,
  solveCalibration,
  analyzeCalibration,
  gpsConfidence,
  cardinalAr,
  nearestMusterPoint,
  isDownwindOfFlare,
  stepHazardHysteresis,
  toWorld,
  auditEquipmentType,
  computeOverlapCount,
  buildAudit,
  parseHexToRgb,
  isDarkHex,
  buildGpxXml,
  buildRegisterCsv,
  parseCsv
};

if (typeof window !== 'undefined') {
  window.PlantMath = PlantMath;
}

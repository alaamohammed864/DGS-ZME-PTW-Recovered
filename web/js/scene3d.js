// Interactive HTML5 Canvas 3D Plant Model Renderer (ported from Scene3DEngine.kt)
(function (global) {
  const AC = ['#607D8B', '#C0392B', '#E67E22', '#2F80C8', '#E0B400', '#2E9E5B', '#9AA7B0'];
  const TRC = ['#2F80C8', '#E67E22', '#2E9E5B', '#C0392B'];
  const ZOOM3D = {
    1: 0.90, 3: 0.90, 4: 0.90, 5: 0.90, 6: 0.90, 7: 0.86, 8: 0.90, 9: 0.86, 10: 0.86,
    11: 0.90, 12: 0.86, 13: 0.90, 14: 0.90, 16: 0.90, 17: 0.78, 18: 0.90, 19: 0.90,
    20: 0.80, 21: 0.90, 22: 0.90, 23: 0.82, 24: 0.90, 26: 0.90, 27: 0.90
  };
  const HT = { 0: 1.4, 1: 3.4, 2: 3, 3: 3, 4: 4.5, 5: 2, 6: 2.6, 7: 4.5, 8: 0.6, 9: 0.6, 10: 13, 11: 7 };
  const LIGHT_LEN = Math.hypot(-90, 160, 70);
  const LIGHT = [-90 / LIGHT_LEN, 160 / LIGHT_LEN, 70 / LIGHT_LEN];

  function shadeColor(hex, shade, alpha = 1) {
    const [r, g, b] = PlantMath.parseHexToRgb(hex);
    const sr = Math.max(0, Math.min(255, Math.round(r * shade)));
    const sg = Math.max(0, Math.min(255, Math.round(g * shade)));
    const sb = Math.max(0, Math.min(255, Math.round(b * shade)));
    return `rgba(${sr},${sg},${sb},${alpha})`;
  }

  function hexAlpha(hex, alpha = 1) {
    const [r, g, b] = PlantMath.parseHexToRgb(hex);
    return `rgba(${r},${g},${b},${alpha})`;
  }

  function computeShade(p0, p1, p2) {
    const ax = p1[0] - p0[0], ay = p1[1] - p0[1], az = p1[2] - p0[2];
    const bx = p2[0] - p0[0], by = p2[1] - p0[1], bz = p2[2] - p0[2];
    const nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
    const len = Math.max(1e-5, Math.hypot(nx, ny, nz));
    const dot = Math.abs((nx / len) * LIGHT[0] + (ny / len) * LIGHT[1] + (nz / len) * LIGHT[2]);
    return Math.max(0.45, Math.min(1.0, 0.52 + 0.48 * dot));
  }

  function rotY(p, c, s) {
    return [p[0] * c + p[2] * s, p[1], -p[0] * s + p[2] * c];
  }

  class LocalGroup {
    constructor(zoneId, eqIndex, layer, opts = {}) {
      this.zoneId = zoneId;
      this.eqIndex = eqIndex;
      this.layer = layer;
      this.scale = opts.scale ?? 1;
      this.posX = opts.posX ?? 0;
      this.posY = opts.posY ?? 0;
      this.posZ = opts.posZ ?? 0;
      this.rotRad = opts.rotRad ?? 0;
      this.explodeOffset = !!opts.explodeOffset;
      this.parts = [];
    }

    addBox(w, h, d, color, cx, cy, cz, rz = 0, ry = 0, alpha = 1) {
      const hw = w / 2, hh = h / 2, hd = d / 2;
      const raw = [
        [-hw, -hh, -hd], [hw, -hh, -hd], [hw, hh, -hd], [-hw, hh, -hd],
        [-hw, -hh, hd], [hw, -hh, hd], [hw, hh, hd], [-hw, hh, hd]
      ].map(v => {
        let p = v;
        if (rz !== 0) {
          const c = Math.cos(rz), s = Math.sin(rz);
          p = [p[0] * c - p[1] * s, p[0] * s + p[1] * c, p[2]];
        }
        if (ry !== 0) p = rotY(p, Math.cos(ry), Math.sin(ry));
        return [p[0] + cx, p[1] + cy, p[2] + cz];
      });
      const facesIdx = [[3, 2, 6, 7], [4, 5, 6, 7], [1, 0, 3, 2], [5, 1, 2, 6], [0, 4, 7, 3]];
      const faces = facesIdx.map(idx => {
        const pts = idx.map(i => raw[i]);
        return { pts, color, alpha, shade: computeShade(pts[0], pts[1], pts[2]), layer: this.layer, zoneId: this.zoneId, eqIndex: this.eqIndex };
      });
      this.parts.push({ center: [cx, cy, cz], faces, lines: [] });
    }

    addCyl(r, h, color, cx, cy, cz, horizontalX = false, segs = 8, alpha = 1) {
      const hh = h / 2;
      const topPts = [], botPts = [];
      for (let i = 0; i < segs; i++) {
        const a = (2 * Math.PI * i) / segs;
        const u = r * Math.cos(a), v = r * Math.sin(a);
        topPts.push(horizontalX ? [cx + hh, cy + u, cz + v] : [cx + u, cy + hh, cz + v]);
        botPts.push(horizontalX ? [cx - hh, cy + u, cz + v] : [cx + u, cy - hh, cz + v]);
      }
      const faces = [];
      for (let i = 0; i < segs; i++) {
        const ni = (i + 1) % segs;
        const q = [botPts[i], botPts[ni], topPts[ni], topPts[i]];
        faces.push({ pts: q, color, alpha, shade: computeShade(q[0], q[1], q[2]), layer: this.layer, zoneId: this.zoneId, eqIndex: this.eqIndex });
      }
      faces.push({ pts: topPts, color, alpha, shade: horizontalX ? 0.85 : 1.0, layer: this.layer, zoneId: this.zoneId, eqIndex: this.eqIndex });
      if (horizontalX) faces.push({ pts: botPts, color, alpha, shade: 0.72, layer: this.layer, zoneId: this.zoneId, eqIndex: this.eqIndex });
      this.parts.push({ center: [cx, cy, cz], faces, lines: [] });
    }

    addCone(r, h, color, cx, cy, cz, segs = 8) {
      const apex = [cx, cy + h / 2, cz];
      const base = [];
      for (let i = 0; i < segs; i++) {
        const a = (2 * Math.PI * i) / segs;
        base.push([cx + r * Math.cos(a), cy - h / 2, cz + r * Math.sin(a)]);
      }
      const faces = [];
      for (let i = 0; i < segs; i++) {
        const ni = (i + 1) % segs;
        const tri = [base[i], base[ni], apex];
        faces.push({ pts: tri, color, alpha: 1, shade: computeShade(tri[0], tri[1], tri[2]), layer: this.layer, zoneId: this.zoneId, eqIndex: this.eqIndex });
      }
      this.parts.push({ center: [cx, cy, cz], faces, lines: [] });
    }

    addLine(a, b, color, widthPx = 2) {
      this.parts.push({
        center: [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2],
        faces: [],
        lines: [{ a, b, color, widthPx, dashed: false, layer: this.layer }]
      });
    }

    emitInto(outFaces, outLines) {
      let expCenter = null;
      if (this.explodeOffset && this.parts.length > 0) {
        let sx = 0, sy = 0, sz = 0;
        for (const p of this.parts) { sx += p.center[0]; sy += p.center[1]; sz += p.center[2]; }
        expCenter = [sx / this.parts.length, sy / this.parts.length, sz / this.parts.length];
      }
      const c = Math.cos(-this.rotRad), s = Math.sin(-this.rotRad);
      const xform = (pt, ev) => {
        const px = (pt[0] + ev[0]) * this.scale;
        const py = (pt[1] + ev[1]) * this.scale;
        const pz = (pt[2] + ev[2]) * this.scale;
        const r = rotY([px, py, pz], c, s);
        return [r[0] + this.posX, r[1] + this.posY, r[2] + this.posZ];
      };
      for (const part of this.parts) {
        let ev = [0, 0, 0];
        if (expCenter) {
          let dx = part.center[0] - expCenter[0];
          let dy = (part.center[1] - expCenter[1]) * 1.5;
          let dz = part.center[2] - expCenter[2];
          let len = Math.hypot(dx, dy, dz);
          if (len < 0.01) { dx = 0; dy = 1; dz = 0; len = 1; }
          ev = [(dx / len) * 1.2, (dy / len) * 1.2, (dz / len) * 1.2];
        }
        for (const f of part.faces) {
          outFaces.push({ ...f, pts: f.pts.map(p => xform(p, ev)) });
        }
        for (const l of part.lines) {
          outLines.push({ ...l, a: xform(l.a, ev), b: xform(l.b, ev) });
        }
      }
    }
  }

  function buildEquipmentGeometry(lg, q, eq) {
    const ac = AC[Math.max(0, Math.min(AC.length - 1, q.colorIdx || 0))];
    const t = q.type, a = q.a, b = q.b;
    if (t === 0) {
      lg.addBox(1.8, 0.12, 0.9, '#4A535A', 0, 0.06, 0);
      lg.addCyl(0.32, 0.9, '#37474F', -0.4, 0.5, 0, true);
      lg.addCyl(0.34, 0.12, ac, -0.85, 0.5, 0, true);
      lg.addCyl(0.30, 0.45, ac, 0.5, 0.5, 0, true);
      lg.addCyl(0.07, 0.6, '#9AA5AD', 0.55, 0.9, 0);
      lg.addBox(0.3, 0.3, 0.3, '#2B343A', 0.1, 0.95, 0);
      lg.addBox(0.3, 0.35, 0.5, '#E0B400', -0.05, 0.55, 0);
    } else if (t === 1) {
      const r = a, h = b;
      lg.addCyl(r * 1.03, 0.15, '#888F94', 0, 0.07, 0, false, 12);
      lg.addCyl(r, h, '#E9EEF1', 0, h / 2, 0, false, 12);
      if ([1, 2, 3].includes(q.colorIdx)) lg.addCyl(r * 1.005, 0.35, ac, 0, h * 0.72, 0, false, 12);
      lg.addCone(r, h * 0.07 + 0.15, '#9AA5AD', 0, h + h * 0.035, 0, 12);
      lg.addBox(0.14, h, 0.5, '#6B747B', r + 0.1, h / 2, 0);
      lg.addCyl(0.12, 0.8, '#6B747B', -r * 0.6, h + 0.4, 0);
    } else if (t === 2 || t === 3) {
      const l = a, r = b;
      const bodyCol = t === 3 ? '#A9B4BD' : '#B9C3CB';
      lg.addCyl(r, l, bodyCol, 0, r + 0.45, 0, true, 10);
      if (t === 2) {
        lg.addCyl(r * 0.85, r * 0.6, bodyCol, -l / 2 - r * 0.25, r + 0.45, 0, true, 8);
        lg.addCyl(r * 0.85, r * 0.6, bodyCol, l / 2 + r * 0.25, r + 0.45, 0, true, 8);
        if (q.colorIdx > 0) lg.addCyl(r * 1.02, 0.18, ac, l * 0.3, r + 0.45, 0, true, 10);
      } else {
        lg.addCyl(r * 1.18, l * 0.14, ac, -l / 2 + l * 0.07, r + 0.45, 0, true, 10);
        lg.addCyl(r * 1.05, 0.12, '#777F86', l / 2, r + 0.45, 0, true, 10);
      }
      const sr = r + 0.45;
      lg.addBox(0.35, sr * 0.9, sr * 1.6, '#555E66', -0.32 * l, sr * 0.45, 0);
      lg.addBox(0.35, sr * 0.9, sr * 1.6, '#555E66', 0.32 * l, sr * 0.45, 0);
      lg.addCyl(0.12, 0.7, '#6B747B', -l * 0.2, 2 * r + 0.85, 0);
      lg.addCyl(0.12, 0.7, '#6B747B', l * 0.22, 2 * r + 0.85, 0);
    } else if (t === 4) {
      const r = a, h = b;
      for (let i = 0; i < 3; i++) {
        const an = i * 2.094;
        lg.addBox(0.12, 0.7, 0.12, '#555E66', Math.cos(an) * r * 0.8, 0.35, Math.sin(an) * r * 0.8);
      }
      lg.addCyl(r, h, '#B9C3CB', 0, h / 2 + 0.7, 0, false, 10);
      if (q.colorIdx > 0) lg.addCyl(r * 1.02, 0.2, ac, 0, h * 0.6 + 0.7, 0, false, 10);
      lg.addBox(0.1, h * 0.8, 0.35, '#6B747B', r + 0.05, h * 0.45 + 0.7, 0);
      lg.addCyl(0.1, 0.6, '#6B747B', 0, h + 1.3, 0);
    } else if (t === 5) {
      const w = a, d = b;
      lg.addBox(w, 0.2, d, ac, 0, 0.1, 0);
      for (const sx of [-1, 1]) for (const sz of [-1, 1]) lg.addBox(0.1, 1.5, 0.1, ac, sx * (w / 2 - 0.1), 0.95, sz * (d / 2 - 0.1));
      lg.addBox(w, 0.1, d, ac, 0, 1.7, 0);
      lg.addCyl(Math.min(d, w) * 0.22, 1.2, '#EEF1F3', -w * 0.22, 0.8, 0);
      lg.addCyl(Math.min(d, w) * 0.16, 1.0, '#DFE5E8', w * 0.12, 0.7, -d * 0.15);
      lg.addBox(w * 0.18, 1.0, d * 0.25, '#37474F', w * 0.32, 0.7, d * 0.2);
    } else if (t === 6) {
      const w = a, d = b;
      lg.addBox(w, 1.9, d, '#E6DFD0', 0, 0.95, 0);
      lg.addBox(w + 0.3, 0.2, d + 0.3, '#8C8F91', 0, 2.0, 0);
      lg.addBox(0.9, 1.3, 0.1, '#4A535A', -w / 4, 0.65, d / 2 + 0.02);
      lg.addBox(1.1, 0.5, 1.1, '#AAB3BA', w / 4, 2.35, 0);
    } else if (t === 7) {
      const w = a, d = b;
      lg.addBox(w, 2.3, d, '#3F6F5F', 0, 1.35, 0);
      lg.addBox(w, 0.15, d, '#2F4F45', 0, 0.1, 0);
      lg.addCyl(0.18, 1.8, '#333B40', w / 3, 3.2, 0);
      lg.addCyl(0.26, 0.12, '#333B40', w / 3, 4.15, 0);
    } else if (t === 8) {
      const w = a, d = b;
      lg.addBox(w, 0.12, d, '#37474F', 0, 0.06, 0);
      lg.addBox(w + 0.2, 0.3, 0.2, '#8C8F91', 0, 0.15, d / 2);
      lg.addBox(w + 0.2, 0.3, 0.2, '#8C8F91', 0, 0.15, -d / 2);
      lg.addCyl(0.45, 0.15, '#555E66', 0, 0.28, 0);
    } else if (t === 9) {
      const w = a, d = b;
      lg.addBox(w, 0.12, d, '#2F80C8', 0, 0.06, 0);
      lg.addBox(w + 0.5, 0.5, 0.4, '#7A6F5C', 0, 0.25, d / 2);
      lg.addBox(w + 0.5, 0.5, 0.4, '#7A6F5C', 0, 0.25, -d / 2);
      lg.addBox(0.4, 0.5, d, '#7A6F5C', w / 2, 0.25, 0);
      lg.addBox(0.4, 0.5, d, '#7A6F5C', -w / 2, 0.25, 0);
    } else if (t === 10) {
      const h = a;
      lg.addBox(2.2, 0.4, 2.2, '#555E66', 0, 0.2, 0);
      lg.addCyl(0.28, h, '#C8C8C8', 0, h / 2, 0);
      for (let i = 0; i < 3; i++) {
        const an = i * 2.094;
        lg.addLine([0, h * 0.8, 0], [Math.cos(an) * 5, 0, Math.sin(an) * 5], '#666666', 1.5);
      }
      lg.addCone(0.55, 1.9, '#FF7A1A', 0, h + 0.9, 0);
      lg.addCone(0.30, 1.2, '#FFE066', 0, h + 0.65, 0);
    } else if (t === 11) {
      const r = a, h = b;
      lg.addCyl(r, h, '#B5651D', 0, h / 2, 0, false, 10);
      lg.addCyl(0.38, 3, '#555E66', 0, h + 1.5, 0);
      lg.addBox(1.2, 0.8, 1.2, '#37474F', r + 0.3, 0.6, 0);
      lg.addBox(0.12, h * 0.7, 0.4, '#6B747B', -r - 0.1, h * 0.4, 0);
    }
    if (eq) {
      const m = `${eq.tag} ${eq.desc}`.toUpperCase().match(/TRAIN\s+(\d)/);
      if (m) {
        const tc = TRC[(parseInt(m[1], 10) - 1) % 4];
        if (t === 2 || t === 3) lg.addCyl(b * 1.1, 0.25, tc, -a * 0.3, b + 0.45, 0, true, 10);
        else if (t === 5) lg.addBox(a, 0.1, 0.14, tc, 0, 1.78, b / 2);
      }
    }
  }

  function buildScene(dataset, models3d, equipmentRows, selectedZoneId, selectedEqIndex, isolate, explode) {
    const faces = [], lines = [], labels = [];
    for (let i = 0; i <= 24; i++) {
      const t = -120 + i * 10;
      const col = i === 12 ? '#444444' : '#888888';
      lines.push({ a: [16 + t, 0.12, -120], b: [16 + t, 0.12, 120], color: col, widthPx: 1.1, dashed: false, layer: 5 });
      lines.push({ a: [16 - 120, 0.12, t], b: [16 + 120, 0.12, t], color: col, widthPx: 1.1, dashed: false, layer: 5 });
    }

    const sortedZones = Object.values(dataset.zonePolygons)
      .slice()
      .sort((a, b) => PlantMath.polygonArea(b.p) - PlantMath.polygonArea(a.p));

    sortedZones.forEach((zp, idx) => {
      const y = 0.08 + idx * 0.004;
      const isSel = selectedZoneId === zp.id && selectedEqIndex == null;
      faces.push({
        pts: zp.p.map(([x, z]) => [x, y, z]),
        color: zp.c,
        alpha: isSel ? 0.58 : zp.id === 25 ? 0.16 : 0.35,
        stroke: isSel ? '#C2410C' : zp.id === 25 ? '#666666' : '#222222',
        shade: 1,
        layer: 0,
        zoneId: zp.id,
        eqIndex: -1
      });
      labels.push({ pos: [zp.l[0], 7, zp.l[1]], text: String(zp.id), kind: 0, color: zp.c, zoneId: zp.id });
    });

    const seenPos = new Set();
    const eqByIdx = new Map(equipmentRows.map(e => [e.index, e]));
    for (const q of models3d) {
      const eqRec = q.eqIndex >= 0 ? eqByIdx.get(q.eqIndex) : null;
      const isTarget = selectedEqIndex != null ? q.eqIndex === selectedEqIndex : selectedZoneId != null ? q.areaId === selectedZoneId : false;
      if (!isolate || (selectedZoneId == null && selectedEqIndex == null) || isTarget) {
        const baseScale = ZOOM3D[q.areaId] || 1;
        const tScale = q.type === 0 && q.a > 0 ? baseScale * q.a : baseScale;
        const lg = new LocalGroup(q.areaId, q.eqIndex, 1, {
          scale: tScale, posX: q.x, posZ: q.z, rotRad: q.rot, explodeOffset: explode && isTarget
        });
        buildEquipmentGeometry(lg, q, eqRec);
        lg.emitInto(faces, lines);
      }
      if (q.eqIndex >= 0 && !seenPos.has(q.eqIndex)) {
        seenPos.add(q.eqIndex);
        if (eqRec && eqRec.pos) {
          labels.push({ pos: [q.x, (HT[q.type] || 2) + 1.2, q.z], text: eqRec.pos, kind: 1, color: '#FFFFFF', zoneId: q.areaId, eqIndex: q.eqIndex });
        }
      }
    }

    for (const b of dataset.buildings1) {
      const isTarget = selectedZoneId === 1 && selectedEqIndex == null;
      if (!isolate || selectedZoneId == null || isTarget) {
        const lg = new LocalGroup(1, -1, 1, { scale: 0.90, posX: b.x, posZ: b.z, explodeOffset: explode && isTarget });
        const wh = b.kind === 'c' ? 3.4 : 2.8, rh = wh + 1, o = 0.3, gr = '#1F7A4A';
        if (b.kind === 'f') {
          lg.addBox(b.w, wh * 0.72, b.d * 0.35, '#F2F2EE', 0, wh * 0.36, -b.d * 0.325);
          lg.addBox(b.w + 0.02, wh * 0.28, b.d * 0.35 + 0.02, '#E5DCC2', 0, wh * 0.86, -b.d * 0.325);
          for (const sx of [-1, 1]) for (const sz of [-1, 1]) lg.addBox(0.18, rh, 0.18, gr, sx * (b.w / 2 - 0.1), rh / 2, sz * (b.d / 2 - 0.1));
          lg.addBox(b.w + 2 * o, 0.18, b.d + 2 * o, '#D8D8D0', 0, rh + 0.08, 0);
          lg.addBox(1.1, 1, 2, '#C0392B', -b.w * 0.22, 0.55, b.d * 0.14);
          lg.addBox(1.1, 0.95, 1.7, '#A93226', b.w * 0.22, 0.5, b.d * 0.14);
        } else {
          lg.addBox(b.w, wh * 0.72, b.d, '#F2F2EE', 0, wh * 0.36, 0);
          lg.addBox(b.w + 0.02, wh * 0.28, b.d + 0.02, '#E5DCC2', 0, wh * 0.86, 0);
          lg.addBox(0.8, 1.8, 0.08, '#9AA4AD', -b.w * 0.3, 0.9, b.d / 2 + 0.03);
          lg.addBox(b.w + 2 * o, 0.18, b.d + 2 * o, '#D8D8D0', 0, rh + 0.08, 0);
          lg.addBox(b.w + 2 * o, 0.1, 0.14, gr, 0, wh + 0.9, b.d / 2 + o);
        }
        lg.emitInto(faces, lines);
      }
      labels.push({ pos: [b.x, (b.kind === 'c' ? 3.4 : 2.8) + 2.6, b.z], text: b.label, kind: 2, color: '#1F7A4A', zoneId: 1 });
    }

    if (!isolate || selectedZoneId == null || (selectedZoneId === 26 && selectedEqIndex == null)) {
      const lg = new LocalGroup(26, -1, 1, { posX: -6, posZ: -47.5 });
      lg.addBox(1.8, 2.2, 0.65, '#B3261E', 0, 1.1, 0);
      lg.addBox(0.5, 0.8, 0.12, '#8B1714', 0, 1.2, 0.39);
      lg.addCyl(0.2, 1.4, '#C0392B', 2, 0.7, 0.4);
      lg.emitInto(faces, lines);
    }

    // Photo racks & sheds
    const green = '#286B4D', steel = '#9BA8AD';
    for (const rk of dataset.photoRacks) {
      if (isolate && selectedZoneId != null && rk.areaId !== selectedZoneId) continue;
      const lg = new LocalGroup(rk.areaId, -1, 2, { posX: rk.cx, posZ: rk.cz, rotRad: rk.turn });
      const n = Math.max(2, Math.min(6, Math.round(rk.len / 6)));
      const step = rk.len / n;
      for (let i = 0; i <= n; i++) {
        const x = -rk.len / 2 + i * step;
        for (const z of [-rk.depth / 2, rk.depth / 2]) lg.addBox(0.24, rk.h, 0.24, green, x, rk.h / 2, z);
        lg.addBox(0.24, 0.26, rk.depth, green, x, rk.h, 0);
      }
      for (const z of [-rk.depth / 2, rk.depth / 2]) lg.addBox(rk.len, 0.22, 0.22, green, 0, rk.h, z);
      for (let j = 0; j < rk.levels; j++) {
        const y = rk.h + 0.45 + j * 0.7;
        const off = (j - (rk.levels - 1) / 2) * Math.min(1.25, rk.depth / (rk.levels + 1));
        lg.addCyl(0.18 + j * 0.03, rk.len - 0.4, steel, 0, y, off, true);
      }
      lg.emitInto(faces, lines);
    }

    const sheds = [
      { id: 8, cx: 0.3, cz: 37.5, w: 8.4, d: 8.5, h: 4.3, cabs: 5, raised: false },
      { id: 11, cx: 37.3, cz: 28, w: 7.6, d: 21, h: 5, cabs: 8, raised: true },
      { id: 12, cx: 48, cz: 44.8, w: 10.2, d: 14.5, h: 5.1, cabs: 6, raised: true }
    ];
    for (const sh of sheds) {
      if (!isolate || selectedZoneId == null || sh.id === selectedZoneId) {
        const lg = new LocalGroup(sh.id, -1, 2, { posX: sh.cx, posZ: sh.cz });
        for (const x of [-sh.w / 2, sh.w / 2]) for (const z of [-sh.d / 2, sh.d / 2]) lg.addBox(0.22, sh.h, 0.22, green, x, sh.h / 2, z);
        lg.addBox(sh.w, 0.18, sh.d, '#61766B', 0, sh.h, 0);
        lg.addBox(sh.w, 0.12, sh.d, '#E4E6E5', 0, sh.h + 0.18, 0);
        if (sh.raised) lg.addBox(sh.w, 2.1, sh.d * 0.42, '#E4E6E5', 0, sh.h + 1.28, -sh.d * 0.28);
        lg.emitInto(faces, lines);
        const eqG = new LocalGroup(sh.id, -1, 1, { posX: sh.cx, posZ: sh.cz });
        for (let i = 0; i < sh.cabs; i++) {
          const x0 = -sh.w * 0.38 + i * ((sh.w * 0.76) / Math.max(1, sh.cabs - 1));
          eqG.addBox(Math.min(1.25, sh.w / (sh.cabs + 1)), 2.1, 0.75, '#1976B9', x0, 1.15, sh.d * 0.12);
        }
        eqG.emitInto(faces, lines);
      }
    }

    // Pipes
    dataset.pipes.forEach((net, si) => {
      const col = '#' + (net.color & 0xFFFFFF).toString(16).padStart(6, '0');
      for (const pl of net.paths) {
        for (let i = 1; i < pl.length; i++) {
          const a = pl[i - 1], b = pl[i];
          const dx = b[0] - a[0], dz = b[1] - a[1], len = Math.hypot(dx, dz);
          if (len < 0.01) continue;
          const lg = new LocalGroup(-1, -1, 3, { posX: (a[0] + b[0]) / 2, posY: 0.35 + si * 0.12, posZ: (a[1] + b[1]) / 2, rotRad: Math.atan2(dz, dx) });
          lg.addBox(len, 0.35, 0.35, col, 0, 0, 0);
          lg.emitInto(faces, lines);
        }
      }
    });

    // Proposed props
    const propLg = new LocalGroup(-1, -1, 4);
    for (const z of [55.5, 68]) {
      propLg.addCyl(0.5, 8, '#8D99A3', 60, 0.9, z, true, 8, 0.7);
      propLg.addBox(0.4, 0.7, 0.9, '#555E66', 57, 0.35, z, 0, 0, 0.7);
      propLg.addBox(0.4, 0.7, 0.9, '#555E66', 63, 0.35, z, 0, 0, 0.7);
    }
    for (const z of [73.5, 75.5, 77.5, 79.5]) {
      propLg.addCyl(0.22, 56, '#E67E22', 40, 0.5, z, true, 8, 0.7);
    }
    const addDashedLoop = (pts, col, y) => {
      for (let i = 0; i < pts.length; i++) {
        const a = pts[i], b = pts[(i + 1) % pts.length];
        lines.push({ a: [a[0], y, a[1]], b: [b[0], y, b[1]], color: col, widthPx: 2.2, dashed: true, layer: 4 });
      }
    };
    [15, 27, 29, 26].forEach(zid => {
      const zp = dataset.zonePolygons[String(zid)];
      if (zp) addDashedLoop(zp.p, zid === 26 ? '#FF0000' : zp.c, 0.35);
    });
    propLg.emitInto(faces, lines);

    labels.push({ pos: [11.5, 7.3, 2.5], text: 'أنابيب ربط حقن المياه والنفط', kind: 3, color: '#C76522', interZoneKey: 'inter_pipes', subNums: [10, 18, 21, 25, 20, 17] });
    labels.push({ pos: [50, 7.3, 25], text: 'المولدات والمحولات الكهربائية', kind: 3, color: '#315B80', interZoneKey: 'inter_generators', subNums: [11, 12, 14, 19] });

    return { faces, lines, labels };
  }

  function createProjection(cam, width, height) {
    const sp = Math.sin(cam.ph), cp = Math.cos(cam.ph), st = Math.sin(cam.th), ct = Math.cos(cam.th);
    const camPos = [cam.tx + cam.ds * sp * st, cam.ds * cp, cam.tz + cam.ds * sp * ct];
    const fx = cam.tx - camPos[0], fy = -camPos[1], fz = cam.tz - camPos[2];
    const fl = Math.max(1e-5, Math.hypot(fx, fy, fz));
    const fwd = [fx / fl, fy / fl, fz / fl];
    const rl = Math.hypot(-fwd[2], fwd[0]);
    const right = rl > 1e-4 ? [-fwd[2] / rl, 0, fwd[0] / rl] : [1, 0, 0];
    const up = [
      right[1] * fwd[2] - right[2] * fwd[1],
      right[2] * fwd[0] - right[0] * fwd[2],
      right[0] * fwd[1] - right[1] * fwd[0]
    ];
    const focal = (height / 2) / Math.tan((20 * Math.PI) / 180);

    return {
      project(p) {
        const dx = p[0] - camPos[0], dy = p[1] - camPos[1], dz = p[2] - camPos[2];
        const vz = dx * fwd[0] + dy * fwd[1] + dz * fwd[2];
        if (vz <= 1.2) return null;
        const vx = dx * right[0] + dy * right[1] + dz * right[2];
        const vy = dx * up[0] + dy * up[1] + dz * up[2];
        return [width / 2 + (vx / vz) * focal, height / 2 - (vy / vz) * focal, vz];
      },
      groundHit(sx, sy) {
        const ndcX = (sx - width / 2) / focal;
        const ndcY = -(sy - height / 2) / focal;
        const dirX = fwd[0] + right[0] * ndcX + up[0] * ndcY;
        const dirY = fwd[1] + right[1] * ndcX + up[1] * ndcY;
        const dirZ = fwd[2] + right[2] * ndcX + up[2] * ndcY;
        if (Math.abs(dirY) < 1e-4) return null;
        const t = -camPos[1] / dirY;
        if (t <= 0) return null;
        return [camPos[0] + dirX * t, camPos[2] + dirZ * t];
      },
      focal
    };
  }

  function drawTexturedTriangle(ctx, img, s0, s1, s2, d0, d1, d2) {
    const denom = (s0[0] - s2[0]) * (s1[1] - s2[1]) - (s1[0] - s2[0]) * (s0[1] - s2[1]);
    if (Math.abs(denom) < 1e-3) return;
    ctx.save();
    ctx.beginPath();
    ctx.moveTo(d0[0], d0[1]);
    ctx.lineTo(d1[0], d1[1]);
    ctx.lineTo(d2[0], d2[1]);
    ctx.closePath();
    ctx.clip();
    const a = ((d0[0] - d2[0]) * (s1[1] - s2[1]) - (d1[0] - d2[0]) * (s0[1] - s2[1])) / denom;
    const b = ((d0[1] - d2[1]) * (s1[1] - s2[1]) - (d1[1] - d2[1]) * (s0[1] - s2[1])) / denom;
    const c = ((s0[0] - s2[0]) * (d1[0] - d2[0]) - (s1[0] - s2[0]) * (d0[0] - d2[0])) / denom;
    const d = ((s0[0] - s2[0]) * (d1[1] - d2[1]) - (s1[0] - s2[0]) * (d0[1] - d2[1])) / denom;
    const e = d2[0] - a * s2[0] - c * s2[1];
    const f = d2[1] - b * s2[0] - d * s2[1];
    ctx.transform(a, b, c, d, e, f);
    ctx.drawImage(img, 0, 0);
    ctx.restore();
  }

  function render3D(ctx, width, height, scene, cam, vis, mapImage, measurePoints, hitTargetsOut, zoneColorOverrides, eqLayerMap) {
    hitTargetsOut.length = 0;
    if (width <= 10 || height <= 10) return;
    const proj = createProjection(cam, width, height);

    ctx.fillStyle = '#D5DDE2';
    ctx.fillRect(0, 0, width, height);

    const earthPts = [[-350, -0.1, -350], [350, -0.1, -350], [350, -0.1, 350], [-350, -0.1, 350]].map(p => proj.project(p));
    ctx.fillStyle = '#C4BFAE';
    if (earthPts.every(Boolean)) {
      ctx.beginPath();
      earthPts.forEach((p, i) => (i === 0 ? ctx.moveTo(p[0], p[1]) : ctx.lineTo(p[0], p[1])));
      ctx.closePath();
      ctx.fill();
    } else {
      ctx.fillRect(0, height * 0.25, width, height);
    }

    if (vis.baseMap && mapImage && mapImage.complete && mapImage.naturalWidth > 0) {
      const iw = mapImage.naturalWidth, ih = mapImage.naturalHeight;
      const n = 6;
      for (let ix = 0; ix < n; ix++) {
        const u0 = ix / n, u1 = (ix + 1) / n;
        const x0 = -83 + u0 * 166, x1 = -83 + u1 * 166;
        for (let iz = 0; iz < n; iz++) {
          const v0 = iz / n, v1 = (iz + 1) / n;
          const z0 = -110 + v0 * 220, z1 = -110 + v1 * 220;
          const da = proj.project([x0, 0, z0]);
          const db = proj.project([x1, 0, z0]);
          const dc = proj.project([x1, 0, z1]);
          const dd = proj.project([x0, 0, z1]);
          if (!da || !db || !dc || !dd) continue;
          const sa = [u0 * iw, v0 * ih], sb = [u1 * iw, v0 * ih], sc = [u1 * iw, v1 * ih], sd = [u0 * iw, v1 * ih];
          drawTexturedTriangle(ctx, mapImage, sa, sb, sc, da, db, dc);
          drawTexturedTriangle(ctx, mapImage, sa, sc, sd, da, dc, dd);
        }
      }
    }

    if (vis.zones) {
      for (const f of scene.faces) {
        if (f.layer !== 0) continue;
        const p2d = f.pts.map(p => proj.project(p));
        if (p2d.some(p => !p)) continue;
        ctx.beginPath();
        p2d.forEach((p, i) => (i === 0 ? ctx.moveTo(p[0], p[1]) : ctx.lineTo(p[0], p[1])));
        ctx.closePath();
        const zoneCol = (vis.colorMode && vis.colorMode !== 'CAD' && zoneColorOverrides && zoneColorOverrides[f.zoneId])
          ? zoneColorOverrides[f.zoneId]
          : f.color;
        ctx.fillStyle = hexAlpha(zoneCol, (vis.colorMode && vis.colorMode !== 'CAD') ? 0.50 : f.alpha);
        ctx.fill();
        if (f.stroke) {
          ctx.strokeStyle = f.stroke;
          ctx.lineWidth = 1.6;
          ctx.stroke();
        }
      }
    }

    const draws = [];
    for (const f of scene.faces) {
      if (f.layer === 0) continue;
      if (f.layer === 1 && !vis.equipment) continue;
      if (f.layer === 2 && !vis.photoStructs) continue;
      if (f.layer === 3 && !vis.pipes) continue;
      if (f.layer === 4 && !vis.proposed) continue;
      if (vis.disciplineFilter && vis.disciplineFilter !== 'ALL' && f.layer === 1 && eqLayerMap) {
        const lyr = eqLayerMap[f.eqIndex] || 'MECHANICAL';
        if (lyr !== vis.disciplineFilter) continue;
      }
      if (vis.sectionPlaneEnabled && f.pts.some(p => p[1] > (vis.sectionPlaneY ?? 8))) continue;
      const p2d = f.pts.map(p => proj.project(p));
      if (p2d.some(p => !p)) continue;
      let sx = 0, sy = 0, sd = 0;
      for (const p of p2d) { sx += p[0]; sy += p[1]; sd += p[2]; }
      const n = p2d.length, avgD = sd / n;
      draws.push({ depth: avgD, face: f, p2d });
      if (f.zoneId > 0) {
        hitTargetsOut.push({ cx: sx / n, cy: sy / n, radius: 22, depth: avgD, zoneId: f.zoneId, eqIndex: f.eqIndex, interZoneKey: null });
      }
    }

    for (const l of scene.lines) {
      if (l.layer === 5 && !vis.grid) continue;
      if (l.layer === 1 && !vis.equipment) continue;
      if (l.layer === 2 && !vis.photoStructs) continue;
      if (l.layer === 4 && !vis.proposed) continue;
      if (vis.sectionPlaneEnabled && (l.a[1] > (vis.sectionPlaneY ?? 8) || l.b[1] > (vis.sectionPlaneY ?? 8))) continue;
      const a = proj.project(l.a), b = proj.project(l.b);
      if (!a || !b) continue;
      draws.push({ depth: (a[2] + b[2]) / 2, line: l, a, b });
    }

    draws.sort((a, b) => b.depth - a.depth);
    for (const d of draws) {
      if (d.face) {
        ctx.beginPath();
        d.p2d.forEach((p, i) => (i === 0 ? ctx.moveTo(p[0], p[1]) : ctx.lineTo(p[0], p[1])));
        ctx.closePath();
        const fCol = (vis.colorMode && vis.colorMode !== 'CAD' && d.face.layer === 1 && zoneColorOverrides && zoneColorOverrides[d.face.zoneId])
          ? zoneColorOverrides[d.face.zoneId]
          : d.face.color;
        ctx.fillStyle = shadeColor(fCol, d.face.shade, d.face.alpha);
        ctx.fill();
        if (d.face.layer === 1) {
          ctx.strokeStyle = 'rgba(0,0,0,0.16)';
          ctx.lineWidth = 0.8;
          ctx.stroke();
        }
      } else if (d.line) {
        ctx.save();
        ctx.beginPath();
        if (d.line.dashed) ctx.setLineDash([8, 6]);
        ctx.moveTo(d.a[0], d.a[1]);
        ctx.lineTo(d.b[0], d.b[1]);
        ctx.strokeStyle = d.line.color;
        ctx.lineWidth = d.line.widthPx;
        ctx.stroke();
        ctx.restore();
      }
    }

    if (measurePoints.length > 0) {
      const m2d = measurePoints.map(([mx, mz]) => proj.project([mx, 0.5, mz])).filter(Boolean);
      if (m2d.length > 1) {
        ctx.strokeStyle = '#E11D48';
        ctx.lineWidth = 3;
        ctx.beginPath();
        m2d.forEach((p, i) => (i === 0 ? ctx.moveTo(p[0], p[1]) : ctx.lineTo(p[0], p[1])));
        if (m2d.length > 2) ctx.lineTo(m2d[0][0], m2d[0][1]);
        ctx.stroke();
      }
      for (const p of m2d) {
        ctx.beginPath(); ctx.arc(p[0], p[1], 7, 0, Math.PI * 2); ctx.fillStyle = '#E11D48'; ctx.fill();
        ctx.beginPath(); ctx.arc(p[0], p[1], 3, 0, Math.PI * 2); ctx.fillStyle = '#FFFFFF'; ctx.fill();
      }
    }

    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    for (const lb of scene.labels) {
      const show = lb.kind === 0 || lb.kind === 2 ? vis.labels : lb.kind === 1 ? vis.posTags : lb.kind === 3 ? vis.interArea : false;
      if (!show) continue;
      const p = proj.project(lb.pos);
      if (!p) continue;
      const [sx, sy, depth] = p;
      if (sx < -80 || sx > width + 80 || sy < -80 || sy > height + 80) continue;

      if (lb.kind === 0) {
        const r = Math.max(11, Math.min(20, 1400 / depth));
        ctx.beginPath(); ctx.arc(sx, sy, r, 0, Math.PI * 2);
        ctx.fillStyle = lb.color; ctx.fill();
        ctx.strokeStyle = '#111111'; ctx.lineWidth = 2; ctx.stroke();
        ctx.fillStyle = PlantMath.isDarkHex(lb.color) ? '#FFFFFF' : '#111111';
        ctx.font = `700 ${Math.round(r * 1.05)}px "JetBrains Mono", monospace`;
        ctx.fillText(lb.text, sx, sy + 0.5);
        hitTargetsOut.push({ cx: sx, cy: sy, radius: r + 10, depth: depth - 50, zoneId: lb.zoneId, eqIndex: -1, interZoneKey: null });
      } else if (lb.kind === 1) {
        if (depth > 190) continue;
        ctx.fillStyle = 'rgba(255,255,255,0.92)';
        ctx.fillRect(sx - 24, sy - 10, 48, 20);
        ctx.strokeStyle = '#111111'; ctx.lineWidth = 1.4;
        ctx.strokeRect(sx - 24, sy - 10, 48, 20);
        ctx.fillStyle = '#111111';
        ctx.font = '700 11px "JetBrains Mono", monospace';
        ctx.fillText(lb.text, sx, sy + 0.5);
      } else if (lb.kind === 2) {
        if (depth > 230) continue;
        ctx.font = '700 12px Cairo, sans-serif';
        const tw = ctx.measureText(lb.text).width + 14;
        ctx.fillStyle = 'rgba(255,255,255,0.94)';
        ctx.strokeStyle = lb.color;
        ctx.lineWidth = 1.8;
        ctx.beginPath(); ctx.roundRect(sx - tw / 2, sy - 12, tw, 24, 6); ctx.fill(); ctx.stroke();
        ctx.fillStyle = '#1D2A33';
        ctx.fillText(lb.text, sx, sy + 0.5);
      } else if (lb.kind === 3) {
        ctx.font = '700 12px Cairo, sans-serif';
        const tw = Math.max(ctx.measureText(lb.text).width + 24, 145);
        ctx.fillStyle = 'rgba(255,255,255,0.95)';
        ctx.strokeStyle = lb.color;
        ctx.lineWidth = 2.2;
        ctx.beginPath(); ctx.roundRect(sx - tw / 2, sy - 22, tw, 44, 10); ctx.fill(); ctx.stroke();
        ctx.fillStyle = lb.color;
        ctx.fillText(lb.text, sx, sy - 8);
        const nums = lb.subNums || [];
        const spacing = 19, startX = sx - ((nums.length - 1) * spacing) / 2;
        nums.forEach((n, idx) => {
          const nx = startX + idx * spacing, ny = sy + 10;
          ctx.beginPath(); ctx.arc(nx, ny, 7.5, 0, Math.PI * 2); ctx.fillStyle = lb.color; ctx.fill();
          ctx.fillStyle = '#FFFFFF';
          ctx.font = '700 10px "JetBrains Mono", monospace';
          ctx.fillText(String(n), nx, ny + 0.5);
        });
        hitTargetsOut.push({ cx: sx, cy: sy, radius: tw / 2, depth: depth - 100, zoneId: -1, eqIndex: -1, interZoneKey: lb.interZoneKey });
      }
    }
    return proj;
  }

  global.Scene3DEngine = { buildScene, render3D, createProjection };
})(window);

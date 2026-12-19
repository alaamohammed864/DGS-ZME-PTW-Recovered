// Interactive 2D Plant Map + Browser GPS & Calibration Engine
(function (global) {
  function draw2DMap(ctx, width, height, state) {
    const {
      dataset, mapImage, viewX, viewY, viewScale,
      selectedZoneId, selectedEqIndex, activeModels3d,
      calibrationPoints, pendingCalWorld, trackPoints, gpsFix, compassHeading,
      windOverlayEnabled = true, windFromDeg = 315
    } = state;

    ctx.fillStyle = '#EAE6DC';
    ctx.fillRect(0, 0, width, height);
    ctx.imageSmoothingEnabled = true;
    ctx.imageSmoothingQuality = 'high';

    ctx.save();
    ctx.translate(width / 2, height / 2);
    ctx.scale(viewScale, viewScale);
    ctx.translate(-viewX, -viewY);

    // 1. Base plant_map.png mapped onto [1360..3020] x [140..2340]
    if (mapImage && mapImage.complete && mapImage.naturalWidth > 0) {
      ctx.drawImage(mapImage, 1360, 140, 1660, 2200);
    }

    // 2. Zone polygons sorted largest-first so smaller overlapping zones draw on top
    const sorted = Object.values(dataset.zonePolygons)
      .slice()
      .sort((a, b) => PlantMath.polygonArea(PlantMath.mapPolygon(b)) - PlantMath.polygonArea(PlantMath.mapPolygon(a)));

    for (const zp of sorted) {
      const mp = PlantMath.mapPolygon(zp);
      const isSel = selectedZoneId === zp.id;
      const [r, g, b] = PlantMath.parseHexToRgb(zp.c);
      ctx.beginPath();
      mp.forEach(([px, py], idx) => (idx === 0 ? ctx.moveTo(px, py) : ctx.lineTo(px, py)));
      ctx.closePath();
      ctx.fillStyle = `rgba(${r},${g},${b},${isSel ? 0.56 : zp.id === 25 ? 0.14 : 0.28})`;
      ctx.fill();
      ctx.strokeStyle = isSel ? '#C2410C' : zp.c;
      ctx.lineWidth = (isSel ? 5 : 2) / viewScale;
      ctx.stroke();
    }

    // 3. Equipment pins
    if (viewScale > 0.22) {
      const seen = new Set();
      for (const m of activeModels3d) {
        if (m.eqIndex < 0 || seen.has(m.eqIndex)) continue;
        seen.add(m.eqIndex);
        const ex = 2190 + 10 * m.x;
        const ey = 1240 + 10 * m.z;
        const isHi = m.eqIndex === selectedEqIndex;
        ctx.beginPath();
        ctx.arc(ex, ey, (isHi ? 10 : 4.5) / viewScale, 0, Math.PI * 2);
        ctx.fillStyle = isHi ? '#C2410C' : '#0F172A';
        ctx.fill();
        if (isHi) {
          ctx.strokeStyle = '#FFFFFF';
          ctx.lineWidth = 2.5 / viewScale;
          ctx.stroke();
        }
      }
    }

    // 4. Zone number circles
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    for (const zp of sorted) {
      const lx = 2190 + 10 * zp.l[0];
      const ly = 1240 + 10 * zp.l[1];
      const rad = Math.max(10, Math.min(20, 14 / Math.sqrt(Math.max(0.25, viewScale)))) / viewScale;
      ctx.beginPath();
      ctx.arc(lx, ly, rad, 0, Math.PI * 2);
      ctx.fillStyle = zp.c;
      ctx.fill();
      ctx.strokeStyle = '#111111';
      ctx.lineWidth = 1.8 / viewScale;
      ctx.stroke();
      ctx.fillStyle = PlantMath.isDarkHex(zp.c) ? '#FFFFFF' : '#111111';
      ctx.font = `700 ${rad * 1.08}px "JetBrains Mono", monospace`;
      ctx.fillText(String(zp.id), lx, ly + rad * 0.04);
    }

    // 5. Recorded GPS Track
    if (state.transform && trackPoints.length > 1) {
      ctx.beginPath();
      trackPoints.forEach((pt, i) => {
        const [wx, wy] = PlantMath.toWorld(pt.lat, pt.lon, state.transform);
        if (i === 0) ctx.moveTo(wx, wy);
        else ctx.lineTo(wx, wy);
      });
      ctx.strokeStyle = '#0284C7';
      ctx.lineWidth = 4 / viewScale;
      ctx.stroke();
    }

    // 6. Calibration points
    calibrationPoints.forEach((cp, idx) => {
      const r = 10 / viewScale;
      ctx.beginPath();
      ctx.arc(cp.wx, cp.wy, r, 0, Math.PI * 2);
      ctx.fillStyle = '#16A34A';
      ctx.fill();
      ctx.strokeStyle = '#FFFFFF';
      ctx.lineWidth = 2.5 / viewScale;
      ctx.stroke();
      const lbl = cp.label ? `${cp.label} (#${idx + 1})` : `C${idx + 1}`;
      ctx.font = `700 ${11 / viewScale}px "Cairo", "JetBrains Mono", sans-serif`;
      ctx.lineWidth = 3 / viewScale;
      ctx.strokeStyle = '#FFFFFF';
      ctx.strokeText(lbl, cp.wx, cp.wy - r * 1.6);
      ctx.fillStyle = '#B45309';
      ctx.fillText(lbl, cp.wx, cp.wy - r * 1.6);
    });

    if (pendingCalWorld) {
      const [px, py] = pendingCalWorld;
      const r = 12 / viewScale;
      ctx.beginPath();
      ctx.arc(px, py, r, 0, Math.PI * 2);
      ctx.strokeStyle = '#EA580C';
      ctx.lineWidth = 3 / viewScale;
      ctx.stroke();
    }

    // 6b. Wind direction plume cone from Zone 26 Flare (Item 28)
    if (windOverlayEnabled && PlantMath.FLARE_ZONE_26_WX != null) {
      const fx = PlantMath.FLARE_ZONE_26_WX;
      const fy = PlantMath.FLARE_ZONE_26_WY;
      const ppmW = state.transform ? Math.hypot(state.transform.p, state.transform.q) : PlantMath.DEFAULT_WORLD_UNITS_PER_METER;
      const coneR = 260 * ppmW;
      const blowToRad = (((windFromDeg + 180) % 360) * Math.PI) / 180;
      let ang;
      if (state.transform) {
        const dx = state.transform.p * Math.sin(blowToRad) + state.transform.q * Math.cos(blowToRad);
        const dy = state.transform.q * Math.sin(blowToRad) - state.transform.p * Math.cos(blowToRad);
        ang = Math.atan2(dy, dx);
      } else {
        ang = Math.atan2(-Math.cos(blowToRad), Math.sin(blowToRad));
      }
      const half = (32 * Math.PI) / 180;
      ctx.beginPath();
      ctx.moveTo(fx, fy);
      ctx.arc(fx, fy, coneR, ang - half, ang + half);
      ctx.closePath();
      ctx.fillStyle = 'rgba(234, 88, 12, 0.16)';
      ctx.fill();
      ctx.strokeStyle = 'rgba(234, 88, 12, 0.72)';
      ctx.lineWidth = 2 / viewScale;
      ctx.stroke();

      const ax = fx + Math.min(coneR, 140) * Math.cos(ang);
      const ay = fy + Math.min(coneR, 140) * Math.sin(ang);
      ctx.beginPath();
      ctx.moveTo(fx, fy);
      ctx.lineTo(ax, ay);
      ctx.strokeStyle = '#9A3412';
      ctx.lineWidth = 2.6 / viewScale;
      ctx.stroke();
      ctx.font = `700 ${11 / viewScale}px "Cairo", sans-serif`;
      ctx.fillStyle = '#9A3412';
      ctx.fillText(`رياح من ${Math.round(windFromDeg)}°`, ax, ay - 10 / viewScale);
    }

    // 6c. Schematic Muster Points (E2) (Item 27)
    if (Array.isArray(PlantMath.SCHEMATIC_MUSTER_POINTS)) {
      for (const mp of PlantMath.SCHEMATIC_MUSTER_POINTS) {
        const r = 11 / viewScale;
        ctx.beginPath();
        ctx.arc(mp.wx, mp.wy, r, 0, Math.PI * 2);
        ctx.fillStyle = '#15803D';
        ctx.fill();
        ctx.strokeStyle = '#FFFFFF';
        ctx.lineWidth = 2 / viewScale;
        ctx.stroke();
        ctx.fillStyle = '#FFFFFF';
        ctx.font = `700 ${9 / viewScale}px "JetBrains Mono", sans-serif`;
        ctx.fillText('E2', mp.wx, mp.wy + r * 0.08);
      }
    }

    // 7. Live GPS marker (only inside plant bounds)
    if (gpsFix && gpsFix.wx != null && gpsFix.wy != null && PlantMath.isInsidePlantBounds(gpsFix.wx, gpsFix.wy)) {
      const { wx, wy, acc } = gpsFix;
      if (PlantMath.nearestMusterPoint) {
        const muster = PlantMath.nearestMusterPoint(wx, wy, state.transform);
        ctx.save();
        ctx.setLineDash([10 / viewScale, 8 / viewScale]);
        ctx.beginPath();
        ctx.moveTo(wx, wy);
        ctx.lineTo(muster.point.wx, muster.point.wy);
        ctx.strokeStyle = 'rgba(21, 128, 61, 0.85)';
        ctx.lineWidth = 2.5 / viewScale;
        ctx.stroke();
        ctx.restore();
      }
      if (state.transform) {
        const ppm = Math.hypot(state.transform.p, state.transform.q);
        const accR = Math.min(acc * ppm, 320);
        ctx.beginPath();
        ctx.arc(wx, wy, accR, 0, Math.PI * 2);
        ctx.fillStyle = 'rgba(37, 99, 235, 0.16)';
        ctx.fill();
        ctx.strokeStyle = 'rgba(37, 99, 235, 0.5)';
        ctx.lineWidth = 1.5 / viewScale;
        ctx.stroke();
      }
      const hdgDeg = (gpsFix.heading != null && !Number.isNaN(gpsFix.heading) && (gpsFix.speed || 0) > 0.5)
        ? gpsFix.heading
        : compassHeading;
      if (hdgDeg != null && !Number.isNaN(hdgDeg) && state.transform) {
        const hr = (hdgDeg * Math.PI) / 180;
        const dx = state.transform.p * Math.sin(hr) + state.transform.q * Math.cos(hr);
        const dy = state.transform.q * Math.sin(hr) - state.transform.p * Math.cos(hr);
        const ang = Math.atan2(dy, dx);
        ctx.beginPath();
        ctx.moveTo(wx, wy);
        ctx.arc(wx, wy, 34 / viewScale, ang - 0.45, ang + 0.45);
        ctx.closePath();
        ctx.fillStyle = 'rgba(37, 99, 235, 0.28)';
        ctx.fill();
      }
      ctx.beginPath();
      ctx.arc(wx, wy, 10 / viewScale, 0, Math.PI * 2);
      ctx.fillStyle = '#FFFFFF';
      ctx.fill();
      ctx.beginPath();
      ctx.arc(wx, wy, 7 / viewScale, 0, Math.PI * 2);
      ctx.fillStyle = '#2563EB';
      ctx.fill();
    }

    ctx.restore();
  }

  global.Map2DEngine = { draw2DMap };
})(window);

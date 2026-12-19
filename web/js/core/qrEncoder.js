// Zero-dependency ISO/IEC 18004 QR Code matrix generator (Byte mode, ECC level M, Versions 1..4).
// Mirrors app/src/main/java/com/example/core/qr/QrEncoder.kt identically.

const VERSION_SPECS = [
  { version: 1, size: 21, totalDataCodewords: 16, eccCodewordsPerBlock: 10, alignmentCenters: [] },
  { version: 2, size: 25, totalDataCodewords: 28, eccCodewordsPerBlock: 16, alignmentCenters: [6, 18] },
  { version: 3, size: 29, totalDataCodewords: 44, eccCodewordsPerBlock: 26, alignmentCenters: [6, 22] },
  { version: 4, size: 33, totalDataCodewords: 64, eccCodewordsPerBlock: 18, alignmentCenters: [6, 26] }
];

const GF_EXP = new Int32Array(512);
const GF_LOG = new Int32Array(256);
(() => {
  let x = 1;
  for (let i = 0; i < 255; i++) {
    GF_EXP[i] = x;
    GF_LOG[x] = i;
    x <<= 1;
    if (x >= 256) x ^= 0x11d;
  }
  for (let i = 255; i < 512; i++) GF_EXP[i] = GF_EXP[i - 255];
})();

const gfMul = (a, b) => (a === 0 || b === 0 ? 0 : GF_EXP[GF_LOG[a] + GF_LOG[b]]);

function polyMul(p, q) {
  const out = new Int32Array(p.length + q.length - 1);
  for (let i = 0; i < p.length; i++) {
    for (let j = 0; j < q.length; j++) out[i + j] ^= gfMul(p[i], q[j]);
  }
  return out;
}

function rsGeneratorPoly(degree) {
  let g = Int32Array.from([1]);
  for (let i = 0; i < degree; i++) g = polyMul(g, Int32Array.from([1, GF_EXP[i]]));
  return g;
}

function rsComputeEcc(data, eccCount) {
  const gen = rsGeneratorPoly(eccCount);
  const buf = new Int32Array(data.length + eccCount);
  buf.set(data, 0);
  for (let i = 0; i < data.length; i++) {
    const coef = buf[i];
    if (coef !== 0) {
      for (let j = 1; j < gen.length; j++) buf[i + j] ^= gfMul(gen[j], coef);
    }
  }
  return buf.slice(data.length);
}

function formatBitsForMask(mask) {
  const data = (0b00 << 3) | (mask & 0b111); // ECC-M = 00
  let rem = data << 10;
  const poly = 0b10100110111;
  for (let i = 14; i >= 10; i--) {
    if (((rem >>> i) & 1) !== 0) rem ^= poly << (i - 10);
  }
  return ((data << 10) | rem) ^ 0b101010000010010;
}

function writeFormatBits(mat, mask) {
  const n = mat.length;
  const bits = formatBitsForMask(mask);
  const bit = idx => ((bits >>> idx) & 1) === 1;
  const cCoords = [0, 1, 2, 3, 4, 5, 7, 8, 8, 8, 8, 8, 8, 8, 8];
  const rCoords = [8, 8, 8, 8, 8, 8, 8, 8, 7, 5, 4, 3, 2, 1, 0];
  for (let i = 0; i < 15; i++) mat[rCoords[i]][cCoords[i]] = bit(14 - i);
  for (let i = 0; i < 7; i++) mat[n - 1 - i][8] = bit(14 - i);
  for (let i = 0; i < 8; i++) mat[8][n - 8 + i] = bit(7 - i);
}

function penaltyScore(mat) {
  const n = mat.length;
  let score = 0;
  for (let r = 0; r < n; r++) {
    let run = 1;
    for (let c = 1; c < n; c++) {
      if (mat[r][c] === mat[r][c - 1]) run++;
      else { if (run >= 5) score += 3 + (run - 5); run = 1; }
    }
    if (run >= 5) score += 3 + (run - 5);
  }
  for (let c = 0; c < n; c++) {
    let run = 1;
    for (let r = 1; r < n; r++) {
      if (mat[r][c] === mat[r - 1][c]) run++;
      else { if (run >= 5) score += 3 + (run - 5); run = 1; }
    }
    if (run >= 5) score += 3 + (run - 5);
  }
  for (let r = 0; r < n - 1; r++) {
    for (let c = 0; c < n - 1; c++) {
      const v = mat[r][c];
      if (v === mat[r][c + 1] && v === mat[r + 1][c] && v === mat[r + 1][c + 1]) score += 3;
    }
  }
  return score;
}

export function encodeQr(text) {
  const encoder = new TextEncoder();
  const payload = encoder.encode(String(text || ''));
  const spec = VERSION_SPECS.find(v => (v.totalDataCodewords - 2) >= payload.length);
  if (!spec) throw new Error(`QR payload too long (${payload.length} bytes; max 62 for v4-M)`);

  const bits = [];
  const pushBits = (val, cnt) => {
    for (let i = cnt - 1; i >= 0; i--) bits.push((val >>> i) & 1);
  };
  pushBits(0b0100, 4);
  pushBits(payload.length, 8);
  for (const b of payload) pushBits(b, 8);

  const capBits = spec.totalDataCodewords * 8;
  pushBits(0, Math.min(4, capBits - bits.length));
  while (bits.length % 8 !== 0) bits.push(0);

  const dataCw = new Int32Array(spec.totalDataCodewords);
  const byteCount = bits.length / 8;
  for (let i = 0; i < byteCount; i++) {
    let v = 0;
    for (let k = 0; k < 8; k++) v = (v << 1) | bits[i * 8 + k];
    dataCw[i] = v;
  }
  for (let i = byteCount, p = 0; i < spec.totalDataCodewords; i++, p++) {
    dataCw[i] = p % 2 === 0 ? 0xEC : 0x11;
  }

  let stream;
  if (spec.version === 4) {
    const b1 = dataCw.slice(0, 32);
    const b2 = dataCw.slice(32, 64);
    const e1 = rsComputeEcc(b1, spec.eccCodewordsPerBlock);
    const e2 = rsComputeEcc(b2, spec.eccCodewordsPerBlock);
    stream = new Int32Array(dataCw.length + e1.length + e2.length);
    let p = 0;
    for (let i = 0; i < 32; i++) { stream[p++] = b1[i]; stream[p++] = b2[i]; }
    for (let i = 0; i < e1.length; i++) { stream[p++] = e1[i]; stream[p++] = e2[i]; }
  } else {
    const ecc = rsComputeEcc(dataCw, spec.eccCodewordsPerBlock);
    stream = new Int32Array(dataCw.length + ecc.length);
    stream.set(dataCw, 0);
    stream.set(ecc, dataCw.length);
  }

  const n = spec.size;
  const base = Array.from({ length: n }, () => new Array(n).fill(false));
  const isFunc = Array.from({ length: n }, () => new Array(n).fill(false));
  const setFunc = (r, c, dark) => {
    if (r >= 0 && r < n && c >= 0 && c < n) { base[r][c] = dark; isFunc[r][c] = true; }
  };

  const placeFinder = (top, left) => {
    for (let dr = -1; dr <= 7; dr++) {
      for (let dc = -1; dc <= 7; dc++) {
        const inBox = dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6;
        const dark = inBox && (dr === 0 || dr === 6 || dc === 0 || dc === 6 || (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4));
        setFunc(top + dr, left + dc, dark);
      }
    }
  };
  placeFinder(0, 0);
  placeFinder(0, n - 7);
  placeFinder(n - 7, 0);

  for (let i = 8; i < n - 8; i++) {
    setFunc(6, i, i % 2 === 0);
    setFunc(i, 6, i % 2 === 0);
  }

  for (const cr of spec.alignmentCenters) {
    for (const cc of spec.alignmentCenters) {
      if ((cr <= 8 && cc <= 8) || (cr <= 8 && cc >= n - 9) || (cr >= n - 9 && cc <= 8)) continue;
      for (let dr = -2; dr <= 2; dr++) {
        for (let dc = -2; dc <= 2; dc++) setFunc(cr + dr, cc + dc, Math.max(Math.abs(dr), Math.abs(dc)) !== 1);
      }
    }
  }

  for (let i = 0; i <= 8; i++) {
    if (!isFunc[8][i]) setFunc(8, i, false);
    if (!isFunc[i][8]) setFunc(i, 8, false);
  }
  for (let i = 0; i <= 7; i++) {
    if (!isFunc[8][n - 1 - i]) setFunc(8, n - 1 - i, false);
    if (!isFunc[n - 1 - i][8]) setFunc(n - 1 - i, 8, false);
  }
  setFunc(n - 8, 8, true);

  const totalBits = stream.length * 8;
  let bitIdx = 0;
  let col = n - 1;
  let upward = true;
  while (col > 0) {
    if (col === 6) col--;
    for (let step = 0; step < n; step++) {
      const r = upward ? n - 1 - step : step;
      for (let offset = 0; offset <= 1; offset++) {
        const c = col - offset;
        if (!isFunc[r][c]) {
          let dark = false;
          if (bitIdx < totalBits) {
            const cw = stream[bitIdx >>> 3];
            dark = ((cw >>> (7 - (bitIdx & 7))) & 1) === 1;
          }
          base[r][c] = dark;
          bitIdx++;
        }
      }
    }
    upward = !upward;
    col -= 2;
  }

  let best = base;
  let bestScore = Infinity;
  for (let mask = 0; mask < 8; mask++) {
    const mat = base.map(row => row.slice());
    for (let r = 0; r < n; r++) {
      for (let c = 0; c < n; c++) {
        if (isFunc[r][c]) continue;
        let inv = false;
        if (mask === 0) inv = (r + c) % 2 === 0;
        else if (mask === 1) inv = r % 2 === 0;
        else if (mask === 2) inv = c % 3 === 0;
        else if (mask === 3) inv = (r + c) % 3 === 0;
        else if (mask === 4) inv = (Math.floor(r / 2) + Math.floor(c / 3)) % 2 === 0;
        else if (mask === 5) inv = ((r * c) % 2) + ((r * c) % 3) === 0;
        else if (mask === 6) inv = (((r * c) % 2) + ((r * c) % 3)) % 2 === 0;
        else inv = (((r + c) % 2) + ((r * c) % 3)) % 2 === 0;
        if (inv) mat[r][c] = !mat[r][c];
      }
    }
    writeFormatBits(mat, mask);
    const sc = penaltyScore(mat);
    if (sc < bestScore) { bestScore = sc; best = mat; }
  }
  return best;
}

export function qrToSvg(text, sizePx = 160, quietModules = 2) {
  const mat = encodeQr(text);
  const n = mat.length;
  const total = n + quietModules * 2;
  let rects = '';
  for (let r = 0; r < n; r++) {
    for (let c = 0; c < n; c++) {
      if (mat[r][c]) rects += `<rect x="${c + quietModules}" y="${r + quietModules}" width="1" height="1" />`;
    }
  }
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${total} ${total}" width="${sizePx}" height="${sizePx}" shape-rendering="crispEdges" role="img" aria-label="QR Code"><rect width="${total}" height="${total}" fill="#FFFFFF"/><g fill="#0F172A">${rects}</g></svg>`;
}

// Small PNG reader and writer for the game's textures: 8 bits per channel, not interlaced. Pixels are always RGBA.
const zlib = require('node:zlib');

const SIG = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);

function decode(file) {
  if (!file.subarray(0, 8).equals(SIG)) throw new Error('Not a PNG.');
  const w = file.readUInt32BE(16), h = file.readUInt32BE(20), n = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 }[file[25]], type = file[25];
  if (file[24] !== 8 || file[28] || !n || !w || !h || w > 4096 || h > 4096) throw new Error('This kind of PNG is not supported.');
  const parts = [];
  let pal = null, alpha = null;
  for (let at = 8; at + 12 <= file.length;) {
    const len = file.readUInt32BE(at), name = file.toString('latin1', at + 4, at + 8), body = file.subarray(at + 8, at + 8 + len);
    if (name === 'IDAT') parts.push(body); else if (name === 'PLTE') pal = body; else if (name === 'tRNS' && type === 3) alpha = body;
    at += 12 + len;
  }
  const stride = w * n, raw = zlib.inflateSync(Buffer.concat(parts), { maxOutputLength: (stride + 1) * h + 64 });
  if (raw.length < (stride + 1) * h || (type === 3 && !pal)) throw new Error('Damaged PNG.');
  const px = Buffer.alloc(stride * h);
  for (let y = 0; y < h; y++) {
    const filter = raw[y * (stride + 1)], from = y * (stride + 1) + 1, to = y * stride;
    for (let i = 0; i < stride; i++) {
      const a = i >= n ? px[to + i - n] : 0, b = y ? px[to + i - stride] : 0, c = i >= n && y ? px[to + i - stride - n] : 0;
      let add = 0;
      if (filter === 1) add = a; else if (filter === 2) add = b; else if (filter === 3) add = (a + b) >> 1;
      else if (filter === 4) { const p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c); add = pa <= pb && pa <= pc ? a : pb <= pc ? b : c; }
      px[to + i] = raw[from + i] + add;
    }
  }
  const data = Buffer.alloc(w * h * 4);
  for (let i = 0; i < w * h; i++) {
    const s = i * n;
    let c;
    if (type === 3) { const k = px[s]; c = [pal[k * 3], pal[k * 3 + 1], pal[k * 3 + 2], alpha && k < alpha.length ? alpha[k] : 255]; }
    else if (n < 3) c = [px[s], px[s], px[s], n === 2 ? px[s + 1] : 255];
    else c = [px[s], px[s + 1], px[s + 2], n === 4 ? px[s + 3] : 255];
    data.set(c, i * 4);
  }
  return { w, h, data };
}

function chunk(name, body) {
  const b = Buffer.alloc(12 + body.length);
  b.writeUInt32BE(body.length); b.write(name, 4, 'latin1'); body.copy(b, 8);
  b.writeUInt32BE(zlib.crc32(b.subarray(4, 8 + body.length)), 8 + body.length);
  return b;
}

function encode({ w, h, data }) {
  const head = Buffer.alloc(13);
  head.writeUInt32BE(w); head.writeUInt32BE(h, 4); head[8] = 8; head[9] = 6;
  const raw = Buffer.alloc((w * 4 + 1) * h);
  for (let y = 0; y < h; y++) data.copy(raw, y * (w * 4 + 1) + 1, y * w * 4, (y + 1) * w * 4);
  return Buffer.concat([SIG, chunk('IHDR', head), chunk('IDAT', zlib.deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]);
}

const blank = (w, h) => ({ w, h, data: Buffer.alloc(w * h * 4) });

/** A new picture; fn(r, g, b, a, x, y) gives each pixel's [r, g, b, a]. */
function map(img, fn) {
  const out = blank(img.w, img.h);
  for (let i = 0; i < img.w * img.h; i++) {
    const p = i * 4, d = img.data;
    fn(d[p], d[p + 1], d[p + 2], d[p + 3], i % img.w, Math.floor(i / img.w)).forEach((v, k) => { out.data[p + k] = Math.max(0, Math.min(255, Math.round(v))); });
  }
  return out;
}

module.exports = { decode, encode, blank, map };

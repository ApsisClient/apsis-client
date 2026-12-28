// "Choose a skin", "Import world", "Export": the engine writes a small request file, we show a normal Mac file window
// and write the answer back. Numbers are little-endian, text is UTF-16 with \0 between fields.
//   request   "BPK2", mode (0 open, 1 open several, 2 save), start folder, filter count, then prompt, name, default type, filters…
//   older one mode (0 or 1), then filters…
//   response  0 (or a Windows error code), then the chosen paths; none means cancelled
const fs = require('node:fs');
const path = require('node:path');
const { winPath, writePrivate } = require('./tools');

const MAGIC = 0x324b5042, MAX = 128 * 1024, FAILED = 0x80004005;

function decode(buf) {
  if (buf.length < 8 || buf.length > MAX || buf.length % 2) throw new Error('bad request');
  const first = buf.readUInt32LE(0);
  let mode = first, fields = [], filters;
  if (first === MAGIC) {
    if (buf.length < 24) throw new Error('bad request');
    mode = buf.readUInt32LE(4);
    fields = buf.toString('utf16le', 16).split('\0');
    filters = fields.slice(3, 3 + buf.readUInt32LE(12));
  } else filters = buf.toString('utf16le', 4).split('\0').filter(Boolean);
  if (mode > 2) throw new Error('bad request');
  const ext = filters.map((x) => x.replace(/^\*?\.?/, '').toLowerCase());
  const any = !ext.length || ext.some((x) => !/^[a-z0-9]{1,32}$/.test(x)); // "*" and anything odd: allow every file
  return { save: mode === 2, multiple: mode === 1, name: path.basename((fields[1] || '').replaceAll('\\', '/')), ext: any ? [] : [...new Set(ext)] };
}

function encode(files, code = 0) {
  const head = Buffer.alloc(4);
  head.writeUInt32LE(code >>> 0);
  return Buffer.concat([head, Buffer.from(`${files.map(winPath).join('\0')}\0\0`, 'utf16le')]);
}

/** ask({save, multiple, name, ext}) -> absolute paths ([] = cancelled). Returns a function that stops listening. */
function serve(dir, ask) {
  for (const n of fs.readdirSync(dir)) fs.rmSync(path.join(dir, n), { force: true });
  const seen = new Set();
  let stopped = false;
  const timer = setInterval(async () => {
    let names = [];
    try { names = fs.readdirSync(dir); } catch { return; }
    for (const n of names) {
      if (!/^[0-9a-f-]{36}\.request$/i.test(n) || seen.has(n)) continue;
      seen.add(n);
      const file = path.join(dir, n);
      let answer;
      try {
        if (!fs.lstatSync(file).isFile()) throw new Error('bad request');
        answer = encode(await ask(decode(fs.readFileSync(file))));
      } catch { answer = encode([], FAILED); }
      if (!stopped && fs.existsSync(file)) writePrivate(file.replace(/\.request$/i, '.response'), answer);
    }
  }, 100);
  return () => { stopped = true; clearInterval(timer); };
}

module.exports = { serve, decode, encode };

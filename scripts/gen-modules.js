// Writes client-mods/dist/modules.json: every Apsis module (id, name, category, default, description),
// read from the core sources so the launcher's Mods tab always matches the jars it ships.
const fs = require('node:fs');
const path = require('node:path');

const core = path.join(__dirname, '..', 'client-mods', 'core', 'src', 'dev', 'apsis', 'core');
const out = path.join(__dirname, '..', 'client-mods', 'dist', 'modules.json');

function superCalls(src) {
  const calls = [];
  // A module whose constructor sets `action = true` is a key-only shortcut (no on/off).
  let i = 0;
  while ((i = src.indexOf('super("', i)) >= 0) {
    let depth = 0; let j = i + 5; let inStr = false;
    for (; j < src.length; j++) {
      const c = src[j];
      if (inStr) { if (c === '\\') j++; else if (c === '"') inStr = false; continue; }
      if (c === '"') inStr = true;
      else if (c === '(') depth++;
      else if (c === ')') { depth--; if (depth === 0) break; }
    }
    const body = src.slice(j, src.indexOf('}', j));
    calls.push({ args: src.slice(i + 6, j), action: /\baction\s*=\s*true/.test(body) });
    i = j;
  }
  return calls;
}

function parse(args) {
  const strings = [...args.matchAll(/"((?:[^"\\]|\\.)*)"((?:\s*\+\s*"(?:[^"\\]|\\.)*")*)/g)].map((m) => (m[1] + (m[2] || '').replace(/"\s*\+\s*"/g, '').replace(/^\s*\+\s*"|"$/g, '')).replace(/\\"/g, '"'));
  const id = strings[0]; const name = strings[1];
  if (!id || !/^[a-z0-9_]+$/.test(id) || !name) return null;
  const cat = (args.match(/Category\.([A-Z]+)/) || [])[1] || (/\d+(\.\d+)?f/.test(args) ? 'HUD' : 'GAMEPLAY');
  const def = (args.match(/\b(true|false)\b/) || [])[1];
  return { id, name, category: cat, enabledByDefault: def === 'true', description: strings.length > 2 ? strings[strings.length - 1] : '' };
}

const modules = new Map();
for (const f of fs.readdirSync(core).filter((x) => x.endsWith('.java'))) {
  for (const call of superCalls(fs.readFileSync(path.join(core, f), 'utf8'))) {
    const m = parse(call.args);
    if (m) m.action = call.action;
    if (m && !modules.has(m.id)) modules.set(m.id, m);
  }
}
const list = [...modules.values()].sort((a, b) => a.category.localeCompare(b.category) || a.name.localeCompare(b.name));
fs.mkdirSync(path.dirname(out), { recursive: true });
fs.writeFileSync(out, JSON.stringify(list, null, 2));
console.log(`modules.json: ${list.length} modules`);

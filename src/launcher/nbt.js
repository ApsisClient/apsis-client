// Minimal NBT reader/writer for uncompressed files such as servers.dat. Values keep their tag
// type so a file round-trips exactly: { type, value } for every tag; compounds hold a Map.
const T = { END: 0, BYTE: 1, SHORT: 2, INT: 3, LONG: 4, FLOAT: 5, DOUBLE: 6, BYTE_ARRAY: 7, STRING: 8, LIST: 9, COMPOUND: 10, INT_ARRAY: 11, LONG_ARRAY: 12 };

function read(buf) {
  let o = 0;
  const str = () => { const n = buf.readUInt16BE(o); o += 2; const s = buf.toString('utf8', o, o + n); o += n; return s; };
  const payload = (type) => {
    switch (type) {
      case T.BYTE: { const v = buf.readInt8(o); o += 1; return v; }
      case T.SHORT: { const v = buf.readInt16BE(o); o += 2; return v; }
      case T.INT: { const v = buf.readInt32BE(o); o += 4; return v; }
      case T.LONG: { const v = buf.readBigInt64BE(o); o += 8; return v; }
      case T.FLOAT: { const v = buf.readFloatBE(o); o += 4; return v; }
      case T.DOUBLE: { const v = buf.readDoubleBE(o); o += 8; return v; }
      case T.BYTE_ARRAY: { const n = buf.readInt32BE(o); o += 4; const v = Buffer.from(buf.subarray(o, o + n)); o += n; return v; }
      case T.STRING: return str();
      case T.LIST: {
        const itemType = buf.readUInt8(o); o += 1;
        const n = buf.readInt32BE(o); o += 4;
        const items = [];
        for (let i = 0; i < n; i++) items.push(payload(itemType));
        return { itemType, items };
      }
      case T.COMPOUND: {
        const map = new Map();
        for (;;) {
          const t = buf.readUInt8(o); o += 1;
          if (t === T.END) return map;
          const name = str();
          map.set(name, { type: t, value: payload(t) });
        }
      }
      case T.INT_ARRAY: { const n = buf.readInt32BE(o); o += 4; const v = []; for (let i = 0; i < n; i++, o += 4) v.push(buf.readInt32BE(o)); return v; }
      case T.LONG_ARRAY: { const n = buf.readInt32BE(o); o += 4; const v = []; for (let i = 0; i < n; i++, o += 8) v.push(buf.readBigInt64BE(o)); return v; }
      default: throw new Error(`bad NBT tag ${type}`);
    }
  };
  const type = buf.readUInt8(o); o += 1;
  if (type !== T.COMPOUND) throw new Error('NBT root is not a compound');
  const name = str();
  return { name, value: payload(T.COMPOUND) };
}

function write(root) {
  const parts = [];
  const u8 = (v) => { const b = Buffer.alloc(1); b.writeUInt8(v); parts.push(b); };
  const str = (s) => { const d = Buffer.from(s, 'utf8'); const b = Buffer.alloc(2); b.writeUInt16BE(d.length); parts.push(b, d); };
  const payload = (type, v) => {
    const b = (n, fn) => { const x = Buffer.alloc(n); fn(x); parts.push(x); };
    switch (type) {
      case T.BYTE: return b(1, (x) => x.writeInt8(v));
      case T.SHORT: return b(2, (x) => x.writeInt16BE(v));
      case T.INT: return b(4, (x) => x.writeInt32BE(v));
      case T.LONG: return b(8, (x) => x.writeBigInt64BE(BigInt(v)));
      case T.FLOAT: return b(4, (x) => x.writeFloatBE(v));
      case T.DOUBLE: return b(8, (x) => x.writeDoubleBE(v));
      case T.BYTE_ARRAY: b(4, (x) => x.writeInt32BE(v.length)); return parts.push(Buffer.from(v));
      case T.STRING: return str(v);
      case T.LIST: u8(v.itemType); b(4, (x) => x.writeInt32BE(v.items.length)); return v.items.forEach((it) => payload(v.itemType, it));
      case T.COMPOUND: for (const [k, t] of v) { u8(t.type); str(k); payload(t.type, t.value); } return u8(T.END);
      case T.INT_ARRAY: b(4, (x) => x.writeInt32BE(v.length)); return v.forEach((n) => b(4, (x) => x.writeInt32BE(n)));
      case T.LONG_ARRAY: b(4, (x) => x.writeInt32BE(v.length)); return v.forEach((n) => b(8, (x) => x.writeBigInt64BE(BigInt(n))));
      default: throw new Error(`bad NBT tag ${type}`);
    }
  };
  u8(T.COMPOUND); str(root.name || ''); payload(T.COMPOUND, root.value);
  return Buffer.concat(parts);
}

/** servers.dat -> [{ compound Map, ip, name }] */
function readServers(buf) {
  const root = read(buf);
  const list = root.value.get('servers');
  const items = list && list.type === T.LIST ? list.value.items : [];
  return items.map((m) => ({ compound: m, ip: String(m.get('ip')?.value || ''), name: String(m.get('name')?.value || '') }));
}

function writeServers(entries) {
  const value = new Map([['servers', { type: T.LIST, value: { itemType: T.COMPOUND, items: entries.map((e) => e.compound) } }]]);
  return write({ name: '', value });
}

module.exports = { T, read, write, readServers, writeServers };

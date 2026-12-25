// latest.json: what the publisher uploads and the updater reads.
//   { "signed": { version, notes, date, files: { "mac-arm64": {name,size,sha256}, … } }, "signature": "<base64>" }
// The signature (Ed25519, over the JSON text of "signed") means that even someone who got into the
// GitHub repository couldn't push code to people's machines without the publisher's private key.
const crypto = require('node:crypto');

const VERSION = /^\d+\.\d+\.\d+$/;
const REPO = /^[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})\/[A-Za-z0-9._-]{1,100}$/;
const FILE = /^[A-Za-z0-9._-]{1,120}$/;

/** > 0 when a is newer than b. */
function compare(a, b) {
  const x = a.split('.').map(Number), y = b.split('.').map(Number);
  for (let i = 0; i < 3; i++) if (x[i] !== y[i]) return x[i] - y[i];
  return 0;
}

function generateKeys() {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('ed25519');
  return {
    publicKey: publicKey.export({ type: 'spki', format: 'der' }).toString('base64'),
    privateKey: privateKey.export({ type: 'pkcs8', format: 'der' }).toString('base64'),
  };
}

const privateOf = (b64) => crypto.createPrivateKey({ key: Buffer.from(b64, 'base64'), format: 'der', type: 'pkcs8' });

function publicFromPrivate(b64) {
  return crypto.createPublicKey(privateOf(b64)).export({ type: 'spki', format: 'der' }).toString('base64');
}

function sign(signed, privateKey) {
  return { signed, signature: crypto.sign(null, Buffer.from(JSON.stringify(signed)), privateOf(privateKey)).toString('base64') };
}

/** Returns the checked manifest, or throws. Nothing in it is used before the signature matches. */
function verify(json, publicKey) {
  const key = crypto.createPublicKey({ key: Buffer.from(publicKey, 'base64'), format: 'der', type: 'spki' });
  if (!json || typeof json.signature !== 'string' || !json.signed
    || !crypto.verify(null, Buffer.from(JSON.stringify(json.signed)), key, Buffer.from(json.signature, 'base64'))) {
    throw new Error("The update information isn't signed by the Apsis publisher, so it was ignored.");
  }
  const m = json.signed;
  if (!VERSION.test(m.version) || typeof m.files !== 'object' || !m.files) throw new Error('The update information is damaged.');
  for (const f of Object.values(m.files)) {
    if (!FILE.test(f.name) || !/^[0-9a-f]{64}$/.test(f.sha256) || !Number.isSafeInteger(f.size) || f.size <= 0) throw new Error('The update information is damaged.');
  }
  return { ...m, notes: String(m.notes || '').slice(0, 4000) };
}

module.exports = { VERSION, REPO, compare, generateKeys, publicFromPrivate, sign, verify };

// @xmcl/unzip@2.2.0 was published with its source-tree "main" (./index.ts) instead of
// its publishConfig "main" (./dist/index.js), and with a "workspace:" dependency that
// package.json "overrides" replaces. This points "main" at the built file.
const fs = require('node:fs');
const path = require('node:path');

const pkgPath = path.join(__dirname, '..', 'node_modules', '@xmcl', 'unzip', 'package.json');
if (fs.existsSync(pkgPath)) {
  const pkg = JSON.parse(fs.readFileSync(pkgPath, 'utf8'));
  const dist = path.join(path.dirname(pkgPath), 'dist', 'index.js');
  if (pkg.main !== './dist/index.js' && fs.existsSync(dist)) {
    pkg.main = './dist/index.js';
    pkg.module = './dist/index.mjs';
    fs.writeFileSync(pkgPath, JSON.stringify(pkg, null, 2));
    console.log('[fix-deps] Patched @xmcl/unzip main -> dist/index.js');
  }
}

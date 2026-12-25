// Entry point. Either runs the one-time Keychain migration helper (see keymigrate.js)
// or starts Apsis Client.
const os = require('node:os');
const path = require('node:path');
const { app, safeStorage } = require('electron');

if (process.argv.includes('--apsis-migrate-keys')) {
  app.setPath('userData', path.join(os.tmpdir(), 'apsis-key-migration'));
  require('./keymigrate').runHelperIfRequested(app, safeStorage);
} else {
  require('./app-main');
}

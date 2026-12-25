// Runs an xmcl install manifest/workflow with a byte-level progress reporter.
const I = require('@xmcl/installer');

async function withRuntime(onProgress, label, fn) {
  const tracker = new I.ProgressTrackerMultiple();
  const runtime = I.createDefaultNodeInstallRuntime({ tracker, maxConcurrency: 16 });
  const tick = () => onProgress?.({ phase: label, downloaded: tracker.progress, total: tracker.total });
  const timer = setInterval(tick, 300);
  try {
    return await fn(runtime);
  } finally {
    clearInterval(timer);
    tick();
  }
}

function runFiles(files, label, onProgress) {
  if (!files.length) return Promise.resolve();
  return withRuntime(onProgress, label, (runtime) =>
    I.executeInstallManifest({ schemaVersion: 1, tasks: [{ id: label, type: 'files', files }] }, runtime, { attempts: 4 }),
  );
}

module.exports = { withRuntime, runFiles };

// BloomCode prelude: loaded with `node -r` before every job.
// 1) Records the exit code in a file, because the host process can end without returning to the IDE.
// 2) Makes os-module calls that Android 11+ may deny non-fatal (npm and many libraries call them at start-up).
'use strict';
const fs = require('fs');
const os = require('os');

const exitFile = process.env.BLOOM_EXIT_FILE;
delete process.env.BLOOM_EXIT_FILE;
if (exitFile) {
  process.on('exit', (code) => {
    try { fs.writeFileSync(exitFile, String(code)); } catch (e) { /* nothing else to do */ }
  });
}

const fallbacks = {
  networkInterfaces: () => ({}),
  cpus: () => [{ model: 'unknown', speed: 0, times: { user: 0, nice: 0, sys: 0, idle: 0, irq: 0 } }],
  userInfo: () => ({ uid: -1, gid: -1, username: 'bloomcode', homedir: os.homedir(), shell: null }),
};
for (const name of Object.keys(fallbacks)) {
  const original = os[name];
  if (typeof original !== 'function') continue;
  os[name] = function () {
    try { return original.apply(this, arguments); } catch (e) { return fallbacks[name](); }
  };
}

'use strict';
const fs = require('fs');
const os = require('os');
const path = require('path');
const { spawnSync } = require('child_process');

const FAKES = path.join(__dirname, 'fakes');
function tmp(files) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'botforge-'));
  for (const [rel, text] of Object.entries(files)) {
    fs.mkdirSync(path.dirname(path.join(dir, rel)), { recursive: true });
    fs.writeFileSync(path.join(dir, rel), text);
  }
  return dir;
}
/** Run a script in its own process against the fake libraries; it prints one JSON line with the result. */
function run(cmd, script, dir) {
  const r = spawnSync(cmd, [script], { cwd: dir, encoding: 'utf8', timeout: 60000, env: { ...process.env, DISCORD_TOKEN: 'fake', PYTHONPATH: path.join(FAKES, 'py'), PYTHONDONTWRITEBYTECODE: '1', PYTHONUTF8: '1' } });
  if (r.status !== 0) throw new Error(r.stderr || r.stdout || String(r.error));
  return JSON.parse(r.stdout.trim().split('\n').pop());
}
function node(files, script) {
  const dir = tmp({ ...files, '_drive.js': script });
  fs.cpSync(path.join(FAKES, 'node'), path.join(dir, 'node_modules'), { recursive: true });
  return run(process.execPath, '_drive.js', dir);
}
const python = (files, script) => run(process.platform === 'win32' ? 'python' : 'python3', '_drive.py', tmp({ ...files, '_drive.py': script }));
module.exports = { node, python };

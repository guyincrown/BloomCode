// Fails the build if any package inside app.asar cannot find one of its dependencies.
const fs = require('fs');
const os = require('os');
const path = require('path');

let root = process.argv[2]; // optional: an already extracted app folder
if (!root) {
  root = fs.mkdtempSync(path.join(os.tmpdir(), 'asar-'));
  require('@electron/asar').extractAll(path.join(__dirname, '..', 'release', 'win-unpacked', 'resources', 'app.asar'), root);
}
root = path.resolve(root);

const found = (from, name) => {
  for (let dir = from; ; dir = path.dirname(dir)) {
    if (fs.existsSync(path.join(dir, 'node_modules', name, 'package.json'))) return true;
    if (dir === root) return false;
  }
};

const missing = [];
const seen = new Set();
const check = (dir) => {
  const file = path.join(dir, 'package.json');
  if (seen.has(dir) || !fs.existsSync(file)) return;
  seen.add(dir);
  const pkg = JSON.parse(fs.readFileSync(file, 'utf8'));
  for (const name of Object.keys(pkg.dependencies || {})) {
    if (name in (pkg.optionalDependencies || {})) continue;
    if (!found(dir, name)) missing.push(`${name} (needed by ${path.relative(root, dir) || 'the app'})`);
  }
  scan(path.join(dir, 'node_modules'));
};
const scan = (modules) => {
  if (!fs.existsSync(modules)) return;
  for (const name of fs.readdirSync(modules)) {
    const full = path.join(modules, name);
    if (name.startsWith('@')) fs.readdirSync(full).forEach((n) => check(path.join(full, n)));
    else check(full);
  }
};

check(root);
if (missing.length) {
  console.error('Missing from the packaged app:\n  ' + missing.join('\n  '));
  process.exit(1);
}
console.log(`OK: ${seen.size} packages checked, nothing missing.`);

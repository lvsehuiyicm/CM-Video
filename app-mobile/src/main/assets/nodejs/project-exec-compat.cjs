'use strict';
// Android shared storage cannot execute files or create npm .bin symlinks.
// Keep project sources and cwd in place; only launchers and executable tools
// are cached in the runtime's private directory.
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const childProcess = require('node:child_process');
const toolCache = process.env.KOREPLAY_TOOL_CACHE;
const binCache = process.env.KOREPLAY_BIN_CACHE;
const project = process.env.KOREPLAY_PROJECT_DIRECTORY;
const external = process.env.KOREPLAY_EXTERNAL_PROJECT === '1';
const quote = value => "'" + String(value).replace(/'/g, "'\\''") + "'";
const hash = value => crypto.createHash('sha256').update(value).digest('hex');

function header(file) {
  const fd = fs.openSync(file, 'r');
  try {
    const buffer = Buffer.alloc(256);
    return buffer.subarray(0, fs.readSync(fd, buffer, 0, buffer.length, 0));
  } finally { fs.closeSync(fd); }
}

function resolveCommand(file, options) {
  if (typeof file !== 'string' || !file) return null;
  const cwd = String(options && options.cwd || process.cwd());
  const candidates = file.includes('/') ? [path.resolve(cwd, file)] :
    String(options && options.env && options.env.PATH || process.env.PATH || '').split(path.delimiter).map(dir => path.resolve(cwd, dir, file));
  return candidates.find(candidate => { try { return fs.statSync(candidate).isFile(); } catch (_) { return false; } });
}

function executable(file, options) {
  if (!external || !toolCache || !project || options && options.shell) return file;
  const resolved = resolveCommand(file, options);
  if (!resolved) return file;
  const canonical = fs.realpathSync(resolved);
  const root = fs.realpathSync(project);
  if (!canonical.startsWith(root + path.sep)) return file;
  const magic = header(canonical);
  if (magic.length < 4 || !magic.subarray(0, 4).equals(Buffer.from([0x7f, 0x45, 0x4c, 0x46]))) return file;
  const bytes = fs.readFileSync(canonical);
  fs.mkdirSync(toolCache, { recursive: true });
  const directory = path.join(toolCache, hash(bytes));
  fs.mkdirSync(directory, { recursive: true });
  const cached = path.join(directory, path.basename(canonical));
  if (!fs.existsSync(cached)) {
    const temporary = cached + '.' + process.pid + '.' + crypto.randomBytes(6).toString('hex');
    try {
      fs.writeFileSync(temporary, bytes, { mode: 0o700, flag: 'wx' });
      fs.renameSync(temporary, cached);
      console.error('[Android runtime] 已缓存共享存储中的可执行工具：' + canonical);
    } finally { try { fs.unlinkSync(temporary); } catch (_) {} }
  }
  fs.chmodSync(cached, 0o700);
  return cached;
}

function launcherFor(target) {
  const firstLine = header(target).toString('utf8').split(/\r?\n/, 1)[0];
  const cached = executable(target);
  if (cached !== target) return 'exec ' + quote(cached) + ' "$@"\n';
  if (/^#!\s*(?:\/usr\/bin\/env\s+node|\/(?:usr\/)?bin\/node)\s*$/.test(firstLine) || /\.[cm]?js$/.test(target)) {
    return 'exec "$KOREPLAY_NODE_RUNNER" ' + quote(target) + ' "$@"\n';
  }
  if (/^#!\s*\/(?:system\/|usr\/)?bin\/sh\s*$/.test(firstLine)) {
    return 'exec /system/bin/sh ' + quote(target) + ' "$@"\n';
  }
  return null;
}

function packageBins(moduleDirectory) {
  const commands = new Map();
  let packages;
  try { packages = fs.readdirSync(moduleDirectory, { withFileTypes: true }); } catch (_) { return commands; }
  const add = directory => {
    try {
      const manifest = JSON.parse(fs.readFileSync(path.join(directory, 'package.json'), 'utf8'));
      const bins = typeof manifest.bin === 'string' ? { [String(manifest.name || path.basename(directory)).split('/').pop()]: manifest.bin } : manifest.bin;
      if (!bins || typeof bins !== 'object') return;
      for (const [name, relative] of Object.entries(bins)) {
        if (typeof relative === 'string' && name && !/[\/\\]/.test(name) && name !== '.' && name !== '..' && !commands.has(name)) {
          commands.set(name, path.resolve(directory, relative));
        }
      }
    } catch (_) { /* npm can still be extracting this package. */ }
  };
  for (const entry of packages) {
    if (entry.name.startsWith('.')) continue;
    const directory = path.join(moduleDirectory, entry.name);
    if (entry.name.startsWith('@')) {
      try { for (const child of fs.readdirSync(directory)) add(path.join(directory, child)); } catch (_) {}
    } else add(directory);
  }
  return commands;
}

function prepareBins(input) {
  if (!binCache) return input;
  const output = [];
  for (const directory of String(input || '').split(path.delimiter)) {
    if (directory.endsWith('/node_modules/.bin')) {
      const absolute = path.resolve(directory);
      const generated = path.join(binCache, hash(absolute));
      fs.mkdirSync(generated, { recursive: true });
      const commands = packageBins(path.dirname(absolute));
      // Existing npm links determine command precedence when supported.
      try {
        for (const name of fs.readdirSync(absolute)) {
          try { commands.set(name, fs.realpathSync(path.join(absolute, name))); } catch (_) {}
        }
      } catch (_) {}
      const written = new Set();
      for (const [name, target] of commands) {
        try {
          const body = launcherFor(target);
          if (!body) continue;
          const destination = path.join(generated, name);
          const content = '#!/system/bin/sh\n' + body;
          if (!fs.existsSync(destination) || fs.readFileSync(destination, 'utf8') !== content) {
            const temporary = destination + '.' + process.pid + '.' + crypto.randomBytes(6).toString('hex');
            try {
              fs.writeFileSync(temporary, content, { mode: 0o700, flag: 'wx' });
              fs.renameSync(temporary, destination);
            } finally { try { fs.unlinkSync(temporary); } catch (_) {} }
          }
          written.add(name);
        } catch (error) { console.error('[Android npm] 无法准备命令 ' + name + ': ' + error.message); }
      }
      for (const stale of fs.readdirSync(generated)) {
        if (!written.has(stale) && !/\.\d+\.[0-9a-f]{12}$/.test(stale)) {
          try { fs.unlinkSync(path.join(generated, stale)); } catch (_) {}
        }
      }
      output.push(generated);
    }
    output.push(directory);
  }
  return [...new Set(output)].join(path.delimiter);
}

for (const name of ['spawn', 'spawnSync', 'execFile', 'execFileSync']) {
  const original = childProcess[name];
  childProcess[name] = function (...args) {
    const options = Array.isArray(args[1]) ? args[2] : args[1];
    args[0] = executable(args[0], options && typeof options === 'object' ? options : undefined);
    return Reflect.apply(original, this, args);
  };
}
require('node:module').syncBuiltinESMExports();
module.exports = { prepareBins, executable };

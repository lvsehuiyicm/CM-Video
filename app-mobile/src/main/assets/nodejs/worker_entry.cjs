// Worker entry for one spider package. Runs inside worker_threads, reports the
// engine port to the service manager as soon as the server listens.
const { parentPort, workerData } = require('worker_threads');
const path = require('path');
const fs = require('fs');
const net = require('net');
const http = require('http');
const https = require('https');
const { pathToFileURL } = require('url');

const { id, scriptPath, workingDir, env } = workerData;

const portFilePath = path.join(workingDir, 'server_port.txt');
const portsFilePath = path.join(workingDir, 'server_ports.json');
const messageQueuePath = path.join(workingDir, 'message_queue.jsonl');
const startupErrorPath = path.join(workingDir, 'startup_error.log');
const serviceLogPath = path.join(workingDir, 'service.log');

function sendToParent(message) {
  try {
    parentPort.postMessage(message);
  } catch (_) {}
}

function log(message) {
  console.log(`[Worker:${id}] ${message}`);
  sendToParent({ type: 'log', message });
}

if (env && typeof env === 'object') {
  Object.keys(env).forEach((key) => {
    process.env[key] = env[key];
  });
}

// The engine stores its profile under NODE_PATH (or cwd); pin it explicitly so
// a stray host value can never send settings to another directory.
process.env.NODE_PATH = workingDir;

try {
  process.chdir(workingDir);
  log(`cwd ${process.cwd()}`);
} catch (error) {
  process.cwd = () => workingDir;
  log(`cwd mapped ${workingDir}`);
}

// V8 compile cache cuts bundle parse time ~25-30% on restarts.
try {
  require('module').enableCompileCache(path.join(workingDir, '.compile_cache'));
} catch (_) {}

const dartMessagePort = Number.parseInt(process.env.T4_DART_MESSAGE_PORT || '0', 10);
if (Number.isInteger(dartMessagePort) && dartMessagePort > 0) {
  const readPort = () => dartMessagePort;
  try {
    Object.defineProperty(globalThis, 'catDartServerPort', {
      configurable: false,
      enumerable: false,
      get() {
        return readPort;
      },
      set() {},
    });
    log(`dart message port ${dartMessagePort}`);
  } catch (_) {
    try {
      globalThis.catDartServerPort = readPort;
    } catch (_) {}
  }
}

try {
  if (fs.existsSync(portFilePath)) fs.unlinkSync(portFilePath);
  if (fs.existsSync(portsFilePath)) fs.unlinkSync(portsFilePath);
  if (fs.existsSync(startupErrorPath)) fs.unlinkSync(startupErrorPath);
  // Replaying last run's messages would reopen stale pages / duplicate toasts.
  if (fs.existsSync(messageQueuePath)) fs.unlinkSync(messageQueuePath);
} catch (_) {}

function writeStartupError(error) {
  try {
    fs.writeFileSync(
      startupErrorPath,
      `${error && error.message ? error.message : String(error)}\n${(error && error.stack) || ''}`,
      'utf8',
    );
  } catch (_) {}
}

// Fallback channel for engines that only print "messageToDart {...}".
function appendQueueLine(line) {
  try {
    fs.appendFileSync(messageQueuePath, `${line}\n`, 'utf8');
  } catch (_) {}
}

// Keep service.log small; the management screen reads the tail.
let logBytes = 0;
try {
  if (fs.existsSync(serviceLogPath)) {
    logBytes = fs.statSync(serviceLogPath).size;
    if (logBytes > 256 * 1024) {
      const tail = fs.readFileSync(serviceLogPath, 'utf8').split('\n').slice(-300).join('\n');
      fs.writeFileSync(serviceLogPath, `${tail}\n`, 'utf8');
      logBytes = fs.statSync(serviceLogPath).size;
    }
  }
} catch (_) {}
function redact(text) {
  return String(text || '')
    .replace(/(["']?(?:cookie|token|password|authorization|refreshtoken|ut)["']?\s*[:=]\s*)["'][^"']*["']/gi, '$1"***"')
    .replace(/(Bearer\s+)[A-Za-z0-9._-]+/gi, '$1***');
}

function appendServiceLog(text) {
  if (logBytes > 256 * 1024) return;
  try {
    const line = `${new Date().toISOString()} ${redact(text)}\n`;
    fs.appendFileSync(serviceLogPath, line, 'utf8');
    logBytes += Buffer.byteLength(line);
  } catch (_) {}
}

(function interceptConsole() {
  ['log', 'warn', 'error'].forEach((level) => {
    const original = console[level];
    console[level] = function patchedConsole(...args) {
      try {
        original.apply(console, args);
      } catch (_) {}
      try {
        const message = args
          .map((value) => {
            if (value == null) return '';
            if (typeof value === 'string') return value;
            if (Buffer.isBuffer(value)) return `[binary ${value.length}]`;
            try {
              return JSON.stringify(value);
            } catch (_) {
              return String(value);
            }
          })
          .join(' ');
        appendServiceLog(message.substring(0, 2000));
        const match = message.match(/messageToDart\s+([\s\S]+)/);
        if (match) appendQueueLine(match[1].trim());
      } catch (_) {}
    };
  });
})();

let portReported = false;
let portFilePollTimer = null;
let fallbackListenTimer = null;
let lastObservedListenPort = 0;
const observedPorts = new Set();
const ignoredPorts = new Set([57575]);

function recordObservedPort(port, source) {
  if (!Number.isInteger(port) || port <= 0) return;
  observedPorts.add(port);
  try {
    fs.writeFileSync(portsFilePath, JSON.stringify({ ports: Array.from(observedPorts).sort((a, b) => a - b) }), 'utf8');
  } catch (_) {}
  appendServiceLog(`observed port ${port} (${source})`);
}

function finalizePort(port, source) {
  if (!port || typeof port !== 'number' || port <= 0 || portReported) return;
  if (ignoredPorts.has(port)) {
    log(`skip auxiliary port ${port} (${source})`);
    return;
  }
  portReported = true;
  if (fallbackListenTimer) {
    clearTimeout(fallbackListenTimer);
    fallbackListenTimer = null;
  }
  if (portFilePollTimer) {
    clearInterval(portFilePollTimer);
    portFilePollTimer = null;
  }
  recordObservedPort(port, source);
  log(`service listening on ${port} (${source})`);
  sendToParent({ type: 'port', port });
  try {
    fs.writeFileSync(portFilePath, String(port), 'utf8');
  } catch (_) {}
}

function tryReportPortFromFile(source) {
  if (portReported) return false;
  try {
    if (!fs.existsSync(portFilePath)) return false;
    const port = Number(fs.readFileSync(portFilePath, 'utf8').trim());
    if (Number.isInteger(port) && port > 0) {
      finalizePort(port, source);
      return true;
    }
  } catch (_) {}
  return false;
}

// net.Server covers http/https/ws. The engine's main server writes
// server_port.txt itself; auxiliary listeners only win if nothing else shows up.
const originalListen = net.Server.prototype.listen;
net.Server.prototype.listen = function patchedListen(...args) {
  const result = originalListen.apply(this, args);
  this.once('error', (error) => {
    if (portReported) return;
    log(`listen failed: ${error && error.message ? error.message : error}`);
    writeStartupError(error);
    sendToParent({ type: 'error', message: error && error.message ? error.message : String(error) });
    process.exit(1);
  });
  this.on('listening', () => {
    if (this.__koreplayAuxiliary) return;
    const address = this.address();
    if (!address || typeof address.port !== 'number') return;
    lastObservedListenPort = address.port;
    recordObservedPort(address.port, 'listen');
    if (ignoredPorts.has(address.port)) {
      log(`skip auxiliary port ${address.port}`);
      return;
    }
    if (tryReportPortFromFile('listen-file')) return;
    if (fallbackListenTimer) clearTimeout(fallbackListenTimer);
    // Give the engine a moment to write the authoritative file; never buffer
    // startup longer than this.
    fallbackListenTimer = setTimeout(() => {
      if (!tryReportPortFromFile('listen-fallback')) {
        finalizePort(lastObservedListenPort, 'listen-fallback');
      }
    }, 1200);
  });
  return result;
};

// 50ms is enough: the file is written synchronously at listening.
portFilePollTimer = setInterval(() => tryReportPortFromFile('port-file'), 50);

parentPort.on('message', (message) => {
  if (message && message.type === 'shutdown') {
    log('shutdown requested');
    if (typeof globalThis.__koreplayShutdown === 'function') {
      globalThis.__koreplayShutdown('manager');
    } else {
      process.exit(0);
    }
  }
});

process.on('uncaughtException', (error) => {
  if (error && error.code === 'ERR_HTTP_HEADERS_SENT') return;
  log(`uncaught exception: ${error && error.message ? error.message : error}`);
  writeStartupError(error);
  sendToParent({ type: 'error', message: error && error.message ? error.message : String(error) });
  if (!portReported) process.exit(1);
});

process.on('unhandledRejection', (reason) => {
  const message = reason instanceof Error ? reason.message : String(reason);
  if (message.includes('WebAssembly')) return;
  log(`unhandled rejection: ${message}`);
  writeStartupError(reason);
  sendToParent({ type: 'error', message });
  if (!portReported) process.exit(1);
});

// Worker threads cannot register signal handlers on Android; shutdown comes
// through the parentPort message instead.
['on', 'once', 'addListener', 'prependListener', 'prependOnceListener'].forEach((methodName) => {
  const original = process[methodName];
  if (typeof original !== 'function') return;
  process[methodName] = function patchedProcessListener(event, ...args) {
    if (event === 'SIGINT' || event === 'SIGTERM') return process;
    return original.call(process, event, ...args);
  };
});

const resolvedScript = path.resolve(workingDir, scriptPath);
log(`loading ${resolvedScript}`);
if (!fs.existsSync(resolvedScript)) {
  const message = `script not found: ${resolvedScript}`;
  log(message);
  writeStartupError(new Error(message));
  sendToParent({ type: 'error', message });
  process.exit(1);
}

function loadScript() {
  const extension = path.extname(resolvedScript).toLowerCase();
  if (extension === '.mjs') {
    return import(pathToFileURL(resolvedScript).href).then(() => log('esm loaded'));
  }
  try {
    require(resolvedScript);
    log('cjs loaded');
    return Promise.resolve();
  } catch (error) {
    if (error.code === 'ERR_REQUIRE_ESM') {
      return import(pathToFileURL(resolvedScript).href).then(() => log('esm loaded'));
    }
    throw error;
  }
}

Promise.resolve().then(loadScript).catch((error) => {
  log(`failed to load script: ${error.message}`);
  writeStartupError(error);
  sendToParent({ type: 'error', message: error.message });
  process.exit(1);
});

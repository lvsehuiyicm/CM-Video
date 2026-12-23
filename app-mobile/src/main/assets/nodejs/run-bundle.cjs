// Spider package bootstrap. Loads index.config.js, exposes catServerFactory /
// catDartServerPort for the engine, then calls index.start(config).
const { createServer } = require('http');
const http = require('http');
const https = require('https');
const path = require('path');
const fs = require('fs');
const url = require('url');
const nativeRequire = module.require.bind(module);
const nodeModule = require('module');
const bootstrapStartedAt = Date.now();

process.env.NODE_TLS_REJECT_UNAUTHORIZED = '0';

// Some spiders call the browser-style crypto.randomBytes; Node only exposes it
// on the crypto module.
try {
  const nodeCrypto = require('crypto');
  if (globalThis.crypto && typeof globalThis.crypto.randomBytes !== 'function') {
    Object.defineProperty(globalThis.crypto, 'randomBytes', {
      configurable: true,
      value(size) {
        const buffer = Buffer.allocUnsafe(Math.max(0, Number(size) || 0));
        nodeCrypto.randomFillSync(buffer);
        return buffer;
      },
    });
  }
} catch (_) {}

const scriptDir = __dirname;
const serverConfigPath = path.join(scriptDir, 'server_config.json');
const startupErrorPath = path.join(scriptDir, 'startup_error.log');
const portFilePath = path.join(scriptDir, 'server_port.txt');
const portsFilePath = path.join(scriptDir, 'server_ports.json');

let config = {};
let indexModule = null;
let isReloading = false;
let currentServer = null;
let currentPort = 0;

function writeStartupError(error) {
  try {
    const message = error && error.message ? error.message : String(error);
    fs.writeFileSync(startupErrorPath, `${message}\n${(error && error.stack) || ''}`, 'utf8');
  } catch (_) {}
}

// Compile cache pays off on every restart; ignore engines without the API.
try {
  const cache = nodeModule.enableCompileCache(path.join(scriptDir, '.compile_cache'));
  console.log('[RunBundle] compile cache', cache.status, cache.message || '');
} catch (_) {}

// ── server_config.json: redirect loopback requests to the package origin ──
let redirectServerBaseUrl = null;
let redirectServerAuth = null;
try {
  if (fs.existsSync(serverConfigPath)) {
    const serverConfig = JSON.parse(fs.readFileSync(serverConfigPath, 'utf8'));
    if (serverConfig.url) {
      redirectServerBaseUrl = serverConfig.url;
      redirectServerAuth = serverConfig.authorization || null;
    }
  }
} catch (_) {}

function isLoopbackHost(host) {
  return !host || host === 'localhost' || host === '127.0.0.1' || host === '0.0.0.0' || host === '::1';
}

function cloneOptions(options) {
  if (!options || typeof options !== 'object') return {};
  if (options instanceof URL) {
    return {
      protocol: options.protocol,
      hostname: options.hostname,
      host: options.host,
      port: options.port,
      path: `${options.pathname || '/'}${options.search || ''}`,
      headers: {},
    };
  }
  return { ...options, headers: options.headers ? { ...options.headers } : {} };
}

function applyServerRedirect(options) {
  if (!redirectServerBaseUrl) return options;
  const host = String(options.hostname || options.host || '').replace(/^\[|\]$/g, '').replace(/:\d+$/, '');
  if (!isLoopbackHost(host)) return options;
  // The host message server lives on loopback too; never redirect it.
  const messagePort = Number.parseInt(process.env.T4_DART_MESSAGE_PORT || '0', 10);
  if (messagePort > 0 && String(options.port || '') === String(messagePort)) return options;
  if (currentPort > 0 && String(options.port || '') === String(currentPort)) return options;
  if (String(options.path || options.pathname || '').startsWith('/msg')) return options;
  try {
    const target = new URL(redirectServerBaseUrl);
    const originalPath = String(options.path || options.pathname || '/');
    const basePath = (target.pathname || '/').replace(/\/$/, '');
    options.protocol = target.protocol;
    options.hostname = target.hostname;
    options.host = target.host;
    options.port = target.port || (target.protocol === 'https:' ? 443 : 80);
    options.path = `${basePath}${originalPath.startsWith('/') ? originalPath : `/${originalPath}`}`;
    options.pathname = options.path;
    options.headers = options.headers || {};
    options.headers.Host = target.host;
    if (redirectServerAuth) options.headers.Authorization = redirectServerAuth;
  } catch (_) {}
  return options;
}

function normalizeRequestArgs(defaultProtocol, args) {
  const list = Array.prototype.slice.call(args);
  const first = list[0];
  if (typeof first === 'string' || first instanceof URL) {
    const target = typeof first === 'string' ? new URL(first, `${defaultProtocol}://localhost`) : first;
    if (isLoopbackHost(target.hostname)) {
      const overrides = list[1] && typeof list[1] === 'object' ? list[1] : {};
      const options = applyServerRedirect({
        protocol: target.protocol,
        hostname: target.hostname,
        host: target.host,
        port: target.port,
        path: `${target.pathname || '/'}${target.search || ''}`,
        ...overrides,
        headers: { ...overrides.headers },
      });
      const callback = list.find((item) => typeof item === 'function');
      return callback ? [options, callback] : [options];
    }
    return list;
  }
  if (first && typeof first === 'object') {
    list[0] = applyServerRedirect(cloneOptions(first));
  }
  return list;
}

function absoluteUrl(defaultProtocol, options) {
  const protocol = String(options.protocol || `${defaultProtocol}:`);
  const host = String(options.host || options.hostname || '');
  const port = options.port && !host.includes(':') ? `:${options.port}` : '';
  let requestPath = String(options.path || options.pathname || '/');
  if (!requestPath.startsWith('/')) requestPath = `/${requestPath}`;
  return `${protocol}//${host}${port}${requestPath}`;
}

// Permanent wrappers apply server_config redirects for the whole process.
const rawHttpRequest = http.request;
const rawHttpGet = http.get;
const rawHttpsRequest = https.request;
const rawHttpsGet = https.get;
const startupCache = require('./startup-http-cache.cjs').create({
  directory: scriptDir,
  ttlMs: Number(process.env.T4_STARTUP_CACHE_TTL_MS || 0),
  fingerprint: (() => { try { return fs.readFileSync(path.join(scriptDir, 'index.js.md5'), 'utf8').trim(); } catch (_) { return ''; } })(),
  requestHttp: rawHttpRequest.bind(http),
  requestHttps: rawHttpsRequest.bind(https),
});

http.request = function patchedRequest(...args) {
  const normalized = normalizeRequestArgs('http', args);
  const options = normalized[0];
  if (options && typeof options === 'object' && String(options.protocol) === 'https:') {
    return startupCache.request('https', normalized, rawHttpsRequest.bind(https));
  }
  return startupCache.request('http', normalized, rawHttpRequest.bind(http));
};
https.request = function patchedRequest(...args) {
  const normalized = normalizeRequestArgs('https', args);
  const options = normalized[0];
  if (options && typeof options === 'object' && String(options.protocol) === 'http:') {
    return startupCache.request('http', normalized, rawHttpRequest.bind(http));
  }
  return startupCache.request('https', normalized, rawHttpsRequest.bind(https));
};
http.get = function patchedGet(...args) {
  const request = http.request(...args);
  request.end();
  return request;
};
https.get = function patchedGet(...args) {
  const request = https.request(...args);
  request.end();
  return request;
};

// ── config ────────────────────────────────────────────────────────────────
function loadCommonJs(filePath) {
  const resolved = path.resolve(scriptDir, filePath);
  if (!fs.existsSync(resolved)) throw new Error(`File not found: ${resolved}`);
  try {
    return nativeRequire(resolved);
  } catch (error) {
    const isEsm = error && (error.code === 'ERR_REQUIRE_ESM' ||
      /Cannot use import statement|Unexpected token 'export'/.test(String(error.message)));
    if (!isEsm) throw error;
    const temp = resolved.replace(/\.js$/, '.cjs');
    fs.copyFileSync(resolved, temp);
    delete require.cache[path.resolve(temp)];
    try {
      return nativeRequire(temp);
    } finally {
      try {
        if (fs.existsSync(temp)) fs.unlinkSync(temp);
      } catch (_) {}
    }
  }
}

try {
  if (fs.existsSync(path.join(scriptDir, 'index.config.js'))) {
    const configModule = loadCommonJs('./index.config.js');
    config = configModule.default || configModule || {};
  }
} catch (error) {
  console.warn('[RunBundle] config load failed:', error.message);
  config = {};
}

if (!config || typeof config !== 'object') config = {};
if (!config.list) config.list = [];
if (redirectServerBaseUrl) config.server = { url: redirectServerBaseUrl, authorization: redirectServerAuth || '' };

const defaultConfig = {
  server: { url: '', authorization: '' },
  sites: { list: [] },
  pans: { list: [] },
  alist: [],
};

Object.keys(defaultConfig).forEach((key) => {
  if (!config[key]) config[key] = defaultConfig[key];
  else if (typeof config[key] === 'object' && typeof defaultConfig[key] === 'object') {
    config[key] = { ...defaultConfig[key], ...config[key] };
  }
});

globalThis.__drpyConfig = config;
global.config = config;
globalThis.config = config;

// Keep index.config.js live for code that re-reads it after a settings save.
try {
  const Module = require('module');
  const originalRequire = Module.prototype.require;
  Module.prototype.require = function patchedRequire(id) {
    if (id === './index.config.js' || id === './index.config' ||
        String(id).endsWith('index.config.js') || String(id).endsWith('index.config')) {
      return { default: config, __esModule: true };
    }
    return originalRequire.apply(this, arguments);
  };
} catch (_) {}

// ── server factory ────────────────────────────────────────────────────────
function writePortFiles(port) {
  currentPort = port;
  try {
    fs.writeFileSync(portFilePath, String(port), 'utf8');
  } catch (_) {}
  try {
    fs.writeFileSync(portsFilePath, JSON.stringify({ ports: [port] }), 'utf8');
  } catch (_) {}
  try {
    const { parentPort } = require('worker_threads');
    if (parentPort) parentPort.postMessage({ type: 'port', port });
  } catch (_) {}
}

function isReloadRoute(method, pathname) {
  if (method === 'POST' && pathname === '/api/reload') return 'post';
  if (method === 'GET' && pathname === '/api/reload/status') return 'status';
  return '';
}

globalThis.catServerFactory = (handle) => {
  const wrappedHandle = (req, res) => {
    const parsed = url.parse(req.url || '/', true);
    const route = isReloadRoute(req.method, parsed.pathname);
    if (route === 'post') return handleReload(req, res);
    if (route === 'status') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      return res.end(JSON.stringify({
        success: true,
        isReloading,
        message: isReloading ? 'Reloading...' : 'Running',
        port: currentPort,
      }));
    }
    return handle(req, res);
  };
  const server = createServer(wrappedHandle);
  server.on('listening', () => {
    const address = server.address();
    const port = address && typeof address.port === 'number' ? address.port : 0;
    if (port > 0) writePortFiles(port);
  });
  server.on('close', () => {
    if (isReloading) return;
    try {
      if (fs.existsSync(portFilePath)) fs.unlinkSync(portFilePath);
    } catch (_) {}
  });
  currentServer = server;
  return server;
};

if (typeof globalThis.catDartServerPort !== 'function') {
  globalThis.catDartServerPort = () => {
    const port = Number.parseInt(process.env.T4_DART_MESSAGE_PORT || '0', 10);
    return Number.isInteger(port) && port > 0 ? port : 0;
  };
}

// ── reload (config center "apply" button / host action) ──────────────────
async function handleReload(req, res) {
  if (isReloading) {
    res.writeHead(409, { 'Content-Type': 'application/json' });
    return res.end(JSON.stringify({ success: false, error: 'Already reloading' }));
  }
  isReloading = true;
  res.writeHead(200, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify({ success: true, message: 'Reload triggered', async: true }));
  setTimeout(async () => {
    try {
      await performReload();
    } catch (error) {
      console.error('[HotReload] reload failed:', error.message);
    } finally {
      isReloading = false;
    }
  }, 50);
}

async function performReload() {
  const configPath = path.resolve(scriptDir, './index.config.js');
  Object.keys(require.cache).forEach((key) => {
    if (key.includes('index.config') || key.includes('index.js')) delete require.cache[key];
  });
  let newConfig = config;
  try {
    if (fs.existsSync(configPath)) {
      const module = loadCommonJs('./index.config.js');
      newConfig = module.default || module || {};
    }
  } catch (error) {
    console.warn('[HotReload] config load failed:', error.message);
  }
  if (redirectServerBaseUrl) newConfig.server = { url: redirectServerBaseUrl, authorization: redirectServerAuth || '' };
  Object.keys(defaultConfig).forEach((key) => {
    if (!newConfig[key]) newConfig[key] = defaultConfig[key];
  });
  config = newConfig;
  globalThis.__drpyConfig = config;
  global.config = config;
  globalThis.config = config;

  if (indexModule && typeof indexModule.stop === 'function') {
    try {
      await indexModule.stop();
    } catch (_) {}
  }
  // Close a leftover server even when the package has no stop() export.
  if (currentServer && currentServer.listening) {
    currentServer.closeAllConnections?.();
    await new Promise((resolve) => currentServer.close(resolve));
  }
  indexModule = loadCommonJs('./index.js');
  if (typeof indexModule.start !== 'function') throw new Error('start function not found in index.js');
  await indexModule.start(config);
  console.log('[HotReload] reload complete, port', currentPort);
}

// ── start ─────────────────────────────────────────────────────────────────
let indexLoaded = false;
let bundleCodeCache;
try {
  const loadStartedAt = Date.now();
  bundleCodeCache = require('./bundle-code-cache.cjs').install(path.join(scriptDir, 'index.js'));
  indexModule = loadCommonJs('./index.js');
  indexLoaded = true;
  console.log('[RunBundle] index load ms', Date.now() - loadStartedAt);
} catch (error) {
  console.error('[RunBundle] Failed to load index.js:', error.message);
  console.error(error.stack);
  writeStartupError(error);
  process.exit(1);
} finally {
  bundleCodeCache?.restore();
}

if (typeof indexModule.start !== 'function') {
  console.error('[RunBundle] Error: start function not found in index.js');
  process.exit(1);
}

function shutdown(signal) {
  if (typeof indexModule.stop === 'function') {
    const timer = setTimeout(() => process.exit(0), 3000);
    Promise.resolve()
      .then(() => indexModule.stop())
      .catch(() => {})
      .finally(() => {
        clearTimeout(timer);
        process.exit(0);
      });
  } else {
    process.exit(0);
  }
}
// Worker shutdown has no OS signals. Let stop() flush the source database
// before the worker exits; the manager owns the bounded termination fallback.
globalThis.__koreplayShutdown = shutdown;
process.on('SIGTERM', () => shutdown('SIGTERM'));
process.on('SIGINT', () => shutdown('SIGINT'));
process.on('uncaughtException', (error) => {
  if (error && error.code === 'ERR_HTTP_HEADERS_SENT') return;
  console.error('[RunBundle] uncaught:', error && error.message ? error.message : error);
  if (!currentPort) writeStartupError(error);
});
process.on('unhandledRejection', (reason) => {
  const message = reason instanceof Error ? reason.message : String(reason);
  if (message.includes('WebAssembly')) return;
  console.error('[RunBundle] unhandled rejection:', message);
});

if (indexLoaded) {
  startupCache.ready.then(() => indexModule.start(config))
    .then(() => {
      startupCache.finish();
      console.log('[RunBundle] start complete ms', Date.now() - bootstrapStartedAt, 'port', currentPort);
      // Let the host read /config before synchronous cache serialization. Still
      // persist during this run so Android force-stop keeps the next boot fast.
      setTimeout(() => {
        const cacheStartedAt = Date.now();
        try { bundleCodeCache?.persist(); } catch (error) {
          console.warn('[BundleCodeCache] save failed:', error.message);
        }
        try { nodeModule.flushCompileCache?.(); } catch (_) {}
        console.log('[RunBundle] compile cache flush ms', Date.now() - cacheStartedAt);
      }, 250).unref();
    })
    .catch((error) => {
      startupCache.finish();
      console.error('[RunBundle] Server failed to start:', error.message);
      console.error(error.stack);
      writeStartupError(error);
      process.exit(1);
    });
}

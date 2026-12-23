// Cache public static configuration GETs made during package initialization.
// The same per-interface TTL as the source cache applies. POSTs, credentials,
// query strings and all requests after startup always reach the real service.
const fs = require('fs');
const path = require('path');
const http = require('http');
const crypto = require('crypto');
const { TextDecoder } = require('util');
const zlib = require('zlib');
const MAX_BODY = 512 * 1024;
const MAX_TOTAL = 2 * 1024 * 1024;

exports.create = function create({ directory, ttlMs, fingerprint, requestHttp, requestHttps }) {
  const entries = new Map();
  const file = path.join(directory, 'startup-http-cache.json');
  let active = ttlMs > 0;
  let hits = 0;
  let dirty = false;
  let port = 0;
  let server;
  if (active) {
    try {
      const saved = JSON.parse(fs.readFileSync(file, 'utf8'));
      if (saved.version === 1 && saved.fingerprint === fingerprint) {
        for (const [key, entry] of Object.entries(saved.entries || {})) {
          if (valid(entry)) entries.set(key, entry);
        }
      }
    } catch (_) {}
  }
  function valid(entry) {
    const age = Date.now() - entry.at;
    return age >= 0 && age < ttlMs && typeof entry.body === 'string' && entry.body.length <= MAX_BODY * 1.4;
  }
  function details(defaultProtocol, args) {
    const first = args[0];
    const fromUrl = typeof first === 'string' || first instanceof URL;
    let options;
    try {
      if (fromUrl) {
        const parsed = new URL(first);
        options = { protocol: parsed.protocol, hostname: parsed.hostname, port: parsed.port,
          path: parsed.pathname + parsed.search, auth: parsed.username || parsed.password,
          ...(args[1] && typeof args[1] === 'object' ? args[1] : {}) };
      } else options = { ...first };
      const protocol = options.protocol || `${defaultProtocol}:`;
      const hostname = options.hostname || options.host;
      const route = options.path || options.pathname || '/';
      const method = String(options.method || 'GET').toUpperCase();
      const headers = options.headers || {};
      if (method !== 'GET' || options.auth || Array.isArray(headers) ||
          !hostname || /[?#]/.test(route) || !/\.(?:txt|json|jpg)$/i.test(route) ||
          /\/(?:login|oauth|credential|account|token|session)(?:[/.]|$)/i.test(route) ||
          Object.keys(headers).some(key => /cookie|authorization|token|secret|api.?key|^range$/i.test(key))) return null;
      const address = `${protocol}//${hostname}${options.port ? ':' + options.port : ''}${route}`;
      const key = crypto.createHash('sha256').update(address).update(JSON.stringify(headers)).digest('hex');
      return { key, callback: args.find(arg => typeof arg === 'function'), options };
    } catch (_) { return null; }
  }
  const ready = active ? new Promise(resolve => {
    server = http.createServer((req, res) => {
      const entry = entries.get(req.url.slice(1));
      if (!entry) { res.writeHead(404); res.end(); return; }
      const headers = { ...entry.headers };
      delete headers['transfer-encoding'];
      delete headers.connection;
      const body = Buffer.from(entry.body, 'base64');
      headers['content-length'] = body.length;
      res.writeHead(200, headers);
      res.end(body);
    });
    // The worker's port detector must not mistake this private cache for the API.
    server.__koreplayAuxiliary = true;
    server.once('error', () => { active = false; resolve(); });
    server.listen(0, '127.0.0.1', () => { port = server.address().port; server.unref(); resolve(); });
  }) : Promise.resolve();

  function request(defaultProtocol, args, realRequest) {
    const info = active ? details(defaultProtocol, args) : null;
    if (info && port > 0) {
      const cached = entries.get(info.key);
      if (cached && valid(cached)) {
        hits++;
        const options = { hostname: '127.0.0.1', port, path: '/' + info.key, method: 'GET', agent: false };
        return info.callback ? requestHttp(options, info.callback) : requestHttp(options);
      }
    }
    const req = realRequest(...args);
    if (info) req.once('response', response => {
      if (response.statusCode !== 200 || response.headers['set-cookie'] ||
          /no-store|private/i.test(response.headers['cache-control'] || '')) return;
      let bytes = 0;
      const chunks = [];
      response.on('data', chunk => {
        bytes += chunk.length;
        if (bytes <= MAX_BODY) chunks.push(Buffer.from(chunk));
        else chunks.length = 0;
      });
      response.once('end', () => {
        if (!response.complete || !bytes || bytes > MAX_BODY) return;
        const body = Buffer.concat(chunks);
        try {
          // A .jpg may contain JSON config. Actual images and binary data are
          // excluded even when a source disguises a configuration file's suffix.
          const encoding = response.headers['content-encoding'];
          const plain = encoding === 'gzip' ? zlib.gunzipSync(body, { maxOutputLength: MAX_BODY }) :
            encoding === 'br' ? zlib.brotliDecompressSync(body, { maxOutputLength: MAX_BODY }) :
            encoding === 'deflate' ? zlib.inflateSync(body, { maxOutputLength: MAX_BODY }) : body;
          new TextDecoder('utf-8', { fatal: true }).decode(plain);
          if (plain.includes(0)) return;
        } catch (_) { return; }
        entries.set(info.key, { at: Date.now(), headers: response.headers, body: body.toString('base64') });
        while (entries.size > 32 || [...entries.values()].reduce((n, entry) => n + entry.body.length, 0) > MAX_TOTAL) {
          entries.delete(entries.keys().next().value);
        }
        dirty = true;
      });
    });
    return req;
  }
  return {
    ready,
    request,
    finish() {
      active = false;
      server?.close();
      if (dirty) {
        try {
          const payload = JSON.stringify({ version: 1, fingerprint, entries: Object.fromEntries(entries) });
          fs.writeFileSync(file + '.tmp', payload);
          fs.renameSync(file + '.tmp', file);
        } catch (_) {}
      }
      console.log('[StartupHttpCache] hits', hits, 'entries', entries.size);
    },
  };
};

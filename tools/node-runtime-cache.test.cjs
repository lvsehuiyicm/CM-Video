const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const http = require('node:http');
const https = require('node:https');
const zlib = require('node:zlib');
const { spawnSync } = require('node:child_process');
const assets = path.resolve(__dirname, '../app-mobile/src/main/assets/nodejs');
const { create } = require(path.join(assets, 'startup-http-cache.cjs'));
const rawHttp = http.request.bind(http);
const rawHttps = https.request.bind(https);
function cache(dir, options = {}) {
  return create({ directory: dir, ttlMs: 60_000, fingerprint: 'bundle-a',
    requestHttp: rawHttp, requestHttps: rawHttps, ...options });
}
function request(instance, url, options = {}) {
  return new Promise((resolve, reject) => {
    const req = instance.request('http', [url, options, response => {
      const chunks = [];
      response.on('data', chunk => chunks.push(chunk));
      response.on('end', () => resolve({ body: Buffer.concat(chunks), headers: response.headers }));
    }], rawHttp);
    req.on('error', reject);
    req.end();
  });
}
async function setup(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'koreplay-cache-test-'));
  let count = 0;
  const server = http.createServer((req, res) => {
    count++;
    const data = JSON.stringify({ marker: 'public-config', count });
    if (req.url.includes('binary')) return res.end(Buffer.from([0xff, 0, 1]));
    if (req.url.includes('private')) res.setHeader('set-cookie', 'session=private');
    if (req.url.includes('gzip')) {
      res.setHeader('content-encoding', 'gzip');
      return res.end(zlib.gzipSync(data));
    }
    res.end(data);
  });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  t.after(() => { server.close(); fs.rmSync(dir, { recursive: true, force: true }); });
  return { dir, server, url: `http://127.0.0.1:${server.address().port}`, count: () => count };
}

test('a new startup reuses public compressed configuration with origin offline', async t => {
  const { dir, server, url, count } = await setup(t);
  const first = cache(dir); await first.ready;
  const original = await request(first, url + '/gzip.json');
  first.finish();
  await new Promise(resolve => server.close(resolve));
  const second = cache(dir); await second.ready;
  try {
    const reused = await request(second, url + '/gzip.json');
    assert.deepEqual(reused.body, original.body);
    assert.equal(reused.headers['content-encoding'], 'gzip');
    assert.equal(count(), 1);
    assert.equal(JSON.parse(zlib.gunzipSync(reused.body)).marker, 'public-config');
  } finally { second.finish(); }
});

test('credentials, queries, mutations, private responses and binaries bypass cache', async t => {
  const { dir, url, count } = await setup(t);
  const instance = cache(dir); await instance.ready;
  try {
    for (const [route, options] of [
      ['/config.json', { headers: { authorization: 'Bearer test' } }],
      ['/config.json', { headers: { Cookie: 'test=value' } }],
      ['/config.json?query=1', {}], ['/config.json', { method: 'POST' }],
      ['/private.json', {}], ['/binary.jpg', {}],
    ]) {
      const before = count();
      await request(instance, url + route, options);
      await request(instance, url + route, options);
      assert.equal(count(), before + 2, route);
    }
  } finally { instance.finish(); }
});

test('TTL, disabled policy, changed bundle and end of startup use live data', async t => {
  const { dir, url, count } = await setup(t);
  const first = cache(dir); await first.ready;
  await request(first, url + '/config.json'); first.finish();
  const saved = fs.readFileSync(path.join(dir, 'startup-http-cache.json'));
  for (const options of [{ ttlMs: 0 }, { fingerprint: 'bundle-b' }, { ttlMs: 1 }]) {
    fs.writeFileSync(path.join(dir, 'startup-http-cache.json'), saved);
    await new Promise(resolve => setTimeout(resolve, 5));
    const next = cache(dir, options); await next.ready;
    const before = count();
    await request(next, url + '/config.json');
    assert.equal(count(), before + 1);
    next.finish();
    await request(next, url + '/config.json');
    assert.equal(count(), before + 2);
  }
});

test('bundle bytecode survives process exit and invalidates when source changes', t => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'koreplay-bytecode-test-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const filename = path.join(dir, 'index.js');
  fs.writeFileSync(path.join(dir, 'dependency.cjs'), 'module.exports=40;');
  const source = "const n=require('./dependency.cjs');exports.start=()=>n+2;exports.dirname=__dirname;";
  fs.writeFileSync(filename, source);
  const code = `const assert=require('assert/strict');const c=require(${JSON.stringify(path.join(assets, 'bundle-code-cache.cjs'))}).install(${JSON.stringify(filename)});const m=require(${JSON.stringify(filename)});assert.equal(m.start(),42);assert.equal(m.dirname,${JSON.stringify(dir)});c.persist();`;
  function run() {
    const result = spawnSync(process.execPath, ['-e', code], { encoding: 'utf8' });
    assert.equal(result.status, 0, result.stderr);
    return result.stdout;
  }
  assert.match(run(), /miss/);
  assert.match(run(), /hit/);
  fs.writeFileSync(filename, source + '\n// source updated');
  assert.match(run(), /miss/);
  const file = fs.readdirSync(path.join(dir, '.compile_cache')).find(name => name.endsWith('.bin'));
  fs.writeFileSync(path.join(dir, '.compile_cache', file), 'corrupt');
  assert.match(run(), /miss/);
});

const http = require('http');
const fs = require('fs');
const path = require('path');
let server;
let config;
let initCount = 0;
let homeCount = 0;
let categoryCount = 0;
const dbFile = path.join(__dirname, 'default.db.json');
const readDb = () => { try { return JSON.parse(fs.readFileSync(dbFile)); } catch (_) { return {}; } };
function message(action, opt) {
  return new Promise((resolve, reject) => {
    const request = http.request({ hostname: '127.0.0.1', port: process.env.T4_DART_MESSAGE_PORT,
      path: '/msg', method: 'POST', headers: { 'Content-Type': 'application/json' } }, response => {
      let body = '';
      response.on('data', chunk => { body += chunk; });
      response.on('end', () => resolve(JSON.parse(body)));
    });
    request.on('error', reject);
    request.end(JSON.stringify({ action, opt }));
  });
}
exports.start = async function start(settings) {
  config = settings;
  if (config.startDelayMs) await new Promise(resolve => setTimeout(resolve, config.startDelayMs));
  if (config.startupConfigUrl) await new Promise((resolve, reject) => {
    http.get(config.startupConfigUrl, response => {
      response.resume(); response.on('end', resolve);
    }).on('error', reject);
  });
  await message('queryProfile');
  server = globalThis.catServerFactory(async (request, response) => {
    const pathname = new URL(request.url, 'http://localhost').pathname;
    const json = value => { response.setHeader('Content-Type', 'application/json'); response.end(JSON.stringify(value)); };
    if (pathname === '/config') return json({ sites: [
      ...(config.threeSites ? [
        { key: 'nodejs_recommend', name: config.label + ' first', type: 3, api: '/spider/recommend/3', searchable: 0, indexs: 1 },
        { key: 'nodejs_baseset', name: '配置中心', type: 3, api: '/spider/baseset/3', searchable: 0 },
      ] : []),
      { key: 'nodejs_fixture', name: config.label, type: 3, api: '/spider/fixture/3', searchable: 1, indexs: 0 },
    ] });
    if (pathname === '/info' || /^\/spider\/[^/]+\/3\/home$/.test(pathname)) {
      if (pathname !== '/info') homeCount++;
      return json({
      class: [{ type_id: 'all', type_name: 'All' }],
      label: config.label, marker: readDb().marker || '', configMarker: config.marker || '', initCount,
      messagePort: Number(process.env.T4_DART_MESSAGE_PORT), root: process.env.NODE_PATH,
      portOverride: process.env.DEV_HTTP_PORT || '', nodeVersion: process.version, homeCount, categoryCount,
      });
    }
    if (/^\/spider\/[^/]+\/3\/init$/.test(pathname)) { initCount++; return json({ success: true }); }
    if (/^\/spider\/[^/]+\/3\/(category|homeVod)$/.test(pathname)) {
      if (pathname.endsWith('/category')) categoryCount++;
      return json({ list: [], page: 1, pagecount: 1 });
    }
    if (pathname === '/save') {
      let body = '';
      for await (const chunk of request) body += chunk;
      const data = JSON.parse(body);
      fs.writeFileSync(dbFile + '.tmp', JSON.stringify(data));
      fs.renameSync(dbFile + '.tmp', dbFile);
      await message('saveProfile', { fixture: data });
      return json({ success: true });
    }
    if (pathname === '/website') {
      response.setHeader('Content-Type', 'text/html; charset=utf-8');
      return response.end(`<!doctype html><html><body><div id="app"></div>
        <script crossorigin src="https://lib.baomitu.com/react/18.2.0/umd/react.production.min.js"></script>
        <script crossorigin src="https://lib.baomitu.com/react-dom/18.2.0/umd/react-dom.production.min.js"></script>
        <script>ReactDOM.createRoot(document.getElementById('app')).render(React.createElement('button', {
          id:'save', onClick:async function(){if(confirm('确认保存测试配置？')){
            await fetch('/save',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({marker:'web-saved'})});
            document.getElementById('result').innerText='saved';}}
        },'fixture editor')); </script><p id="result"></p><input id="import" type="file"></body></html>`);
    }
    response.statusCode = 404;
    json({ error: 'Not found' });
  });
  await new Promise(resolve => server.listen(Number(process.env.DEV_HTTP_PORT || config.port || 0), '127.0.0.1', resolve));
};
exports.stop = async function stop() {
  // Exercise an asynchronous flush that must finish before a worker switch.
  await new Promise(resolve => setTimeout(resolve, 30));
  fs.writeFileSync(path.join(__dirname, 'graceful-stop.json'), JSON.stringify({ label: config.label }));
  server.closeAllConnections?.();
  await new Promise(resolve => server.close(resolve));
};

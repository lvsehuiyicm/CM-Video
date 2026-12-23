// Pinned dependencies used by the source-provided React configuration center.
// Keep upstream license banners and record hashes so updates are reviewable.
import { mkdir, writeFile } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { fileURLToPath } from 'node:url';

const output = new URL('../app-mobile/src/main/assets/nodejs/web-libs/', import.meta.url);
const dependencies = [
  ['react.production.min.js', 'react/18.2.0/umd/react.production.min.js', 'react@18.2.0/umd/react.production.min.js'],
  ['react-dom.production.min.js', 'react-dom/18.2.0/umd/react-dom.production.min.js', 'react-dom@18.2.0/umd/react-dom.production.min.js'],
  ['axios.min.js', 'axios/0.26.0/axios.min.js', 'axios@0.26.0/dist/axios.min.js'],
  ['dayjs.min.js', 'dayjs/1.10.8/dayjs.min.js', 'dayjs@1.10.8/dayjs.min.js'],
  ['antd.min.js', 'antd/5.25.0/antd.min.js', 'antd@5.25.0/dist/antd.min.js'],
  ['reset.min.css', 'antd/5.25.0/reset.min.css', 'antd@5.25.0/dist/reset.css'],
];
await mkdir(output, { recursive: true });
const manifest = await Promise.all(dependencies.map(async ([file, cdnPath, npmPath]) => {
  let lastError;
  for (const source of [`https://lib.baomitu.com/${cdnPath}`, `https://cdn.jsdelivr.net/npm/${npmPath}`, `https://unpkg.com/${npmPath}`]) {
    try {
      const response = await fetch(source, { signal: AbortSignal.timeout(20000) });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      const body = Buffer.from(await response.arrayBuffer());
      if (body.length < 100 || /<!doctype|<html/i.test(body.subarray(0, 100).toString())) throw new Error('Invalid asset');
      await writeFile(new URL(file, output), body);
      console.log(file, body.length);
      return { file, request: `https://lib.baomitu.com/${cdnPath}`, source, bytes: body.length,
        sha256: createHash('sha256').update(body).digest('hex') };
    } catch (error) { lastError = error; }
  }
  throw new Error(`${file}: ${lastError?.message}`);
}));
await writeFile(new URL('manifest.json', output), JSON.stringify(manifest, null, 2) + '\n');
console.log('Saved', fileURLToPath(output));

const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const net = fs.readFileSync(path.join(__dirname, '../core/src/main/assets/js/lib/net.js'), 'utf8');

// Match the native bridge: buffer:1 returns a signed JS array, while text responses stay strings.
function runtime() {
    const ctx = vm.createContext({
        btoa,
        _http(url, options) {
            const body = options.bodyBase64 === undefined ? [0, 128, 255] : Buffer.from(options.bodyBase64, 'base64');
            const content = options.buffer === 1 ? Array.from(Int8Array.from(body)) : 'text';
            const response = {code: 200, content};
            if (options.complete) {
                options.complete(response);
                return null;
            }
            return response;
        }
    });
    vm.runInContext(net, ctx);
    return code => vm.runInContext(code, ctx);
}

function checkBytes(content, expected) {
    assert.ok(Array.isArray(content));
    assert.deepEqual(Array.from(content), Array.from(Int8Array.from(expected)));
    assert.equal(JSON.stringify(content), JSON.stringify(Array.from(content)));
    // Consume the backing buffer directly. Converting content itself would hide a missing buffer.
    assert.ok(content.buffer);
    assert.equal(content.buffer, content.buffer);
    assert.deepEqual([...new Uint8Array(content.buffer)], expected);
}

test('binary POST preserves a sliced view and exposes the response buffer', async () => {
    const run = runtime();
    const res = await run(`http('echo', {method:'post', buffer:1, data:Uint8Array.of(9, 0, 128, 255, 9).subarray(1, 4)})`);
    checkBytes(res.content, [0, 128, 255]);
    checkBytes(run(`req('echo', {method:'post', buffer:1, data:new ArrayBuffer(0)})`).content, []);
});

test('sync and callback requests expose binary responses and preserve text', () => {
    const run = runtime();
    checkBytes(run(`req('file', {buffer:1})`).content, [0, 128, 255]);
    run(`let received; req('file', {buffer:1, complete:res => { received = res.content }})`);
    checkBytes(run('received'), [0, 128, 255]);
    assert.equal(run(`req('file', {}).content`), 'text');
});

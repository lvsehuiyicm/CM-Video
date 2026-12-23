let req = (url, options) => http(url, Object.assign({
    async: false
}, options));

function http(url, options = {}) {
    const body = options?.data ?? options?.body
    if (body instanceof ArrayBuffer || ArrayBuffer.isView(body)) {
        const bytes = body instanceof ArrayBuffer ? new Uint8Array(body)
            : new Uint8Array(body.buffer, body.byteOffset, body.byteLength)
        // Full chunks must be multiples of three so only the last Base64 chunk can have padding.
        const chunks = []
        const chunkSize = 3072
        for (let i = 0; i < bytes.length; i += chunkSize) {
            chunks.push(btoa(String.fromCharCode(...bytes.subarray(i, i + chunkSize))))
        }
        options = Object.assign({}, options, {data: undefined, body: undefined, bodyBase64: chunks.join('')})
    }
    const complete = options?.complete
    if (typeof complete === 'function') {
        options = Object.assign({}, options, {complete: res => complete(withResponseBuffer(res))})
    }
    if (options?.async === false) return withResponseBuffer(_http(url, options))
    return new Promise(resolve => _http(url, Object.assign({
        complete: res => resolve(withResponseBuffer(res))
    }, options))).catch(err => {
        console.error(err.name, err.message, err.stack)
        return {
            ok: false,
            status: 500,
            url
        }
    })
};
function withResponseBuffer(res) {
    const content = res?.content
    if (Array.isArray(content)) {
        // Keep the legacy signed array and its JSON shape. Allocate a byte view only when requested.
        Object.defineProperty(content, 'buffer', {
            configurable: true,
            get() {
                const buffer = new Uint8Array(this).buffer
                Object.defineProperty(this, 'buffer', {value: buffer})
                return buffer
            }
        })
    }
    return res
}

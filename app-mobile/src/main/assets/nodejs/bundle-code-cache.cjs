// Cache the functions compiled while a bundle initializes, as well as its
// top-level code. Node's module cache is captured before those lazy functions
// run, so large bundled dependencies otherwise compile them on every boot.
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const v8 = require('v8');
const crypto = require('crypto');
const Module = require('module');

exports.install = function install(filename) {
  const target = path.resolve(filename);
  const originalCompile = Module.prototype._compile;
  let compiledScript;
  let cacheFile;
  let previousData;
  Module.prototype._compile = function compileBundle(source, compiledFilename) {
    if (path.resolve(compiledFilename) !== target) return originalCompile.apply(this, arguments);
    // Restore immediately: dependencies retain Node's normal module loader.
    Module.prototype._compile = originalCompile;
    const code = Module.wrap(source.replace(/^\uFEFF/, '').replace(/^#![^\r\n]*/, ''));
    const key = crypto.createHash('sha256')
      .update(`1:${process.version}:${v8.cachedDataVersionTag()}:${target}:`)
      .update(code).digest('hex');
    cacheFile = path.join(path.dirname(target), '.compile_cache', `bundle-${key}.bin`);
    try { previousData = fs.readFileSync(cacheFile); } catch (_) {}
    const options = { filename: target, cachedData: previousData };
    if (vm.constants?.USE_MAIN_CONTEXT_DEFAULT_LOADER) {
      options.importModuleDynamically = vm.constants.USE_MAIN_CONTEXT_DEFAULT_LOADER;
    }
    const began = Date.now();
    compiledScript = new vm.Script(code, options);
    const wrapper = compiledScript.runInThisContext();
    const localRequire = Module.createRequire(target);
    const bundleRequire = (id) => this.require(id);
    bundleRequire.resolve = localRequire.resolve;
    bundleRequire.cache = require.cache;
    bundleRequire.extensions = require.extensions;
    bundleRequire.main = require.main;
    console.log('[BundleCodeCache]', previousData && !compiledScript.cachedDataRejected ? 'hit' : 'miss', 'compile ms', Date.now() - began);
    return wrapper.call(this.exports, this.exports, bundleRequire, this, target, path.dirname(target));
  };
  return {
    restore() { Module.prototype._compile = originalCompile; },
    persist() {
      if (!compiledScript || !cacheFile) return;
      const data = compiledScript.createCachedData();
      if (previousData?.equals(data)) return;
      fs.mkdirSync(path.dirname(cacheFile), { recursive: true });
      const temporary = `${cacheFile}.tmp`;
      fs.writeFileSync(temporary, data);
      fs.renameSync(temporary, cacheFile);
      // Source/engine changes invalidate the key; retain only this generation.
      for (const name of fs.readdirSync(path.dirname(cacheFile))) {
        if (/^bundle-[a-f0-9]+\.bin$/.test(name) && name !== path.basename(cacheFile)) {
          try { fs.unlinkSync(path.join(path.dirname(cacheFile), name)); } catch (_) {}
        }
      }
    },
  };
};

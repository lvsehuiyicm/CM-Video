'use strict';
// Preloaded in each project Node process, including npm lifecycle children.
// A listening event is attributable to this task; probing an arbitrary open
// localhost port alone must never mark another process as successfully started.
const fs = require('node:fs');
const net = require('node:net');
process.env.PATH = require('./project-exec-compat.cjs').prepareBins(process.env.PATH);
const file = process.env.KOREPLAY_TASK_CONTROL;
function event(value) {
  if (!file) return;
  try { fs.appendFileSync(file, JSON.stringify({ ...value, pid: process.pid }) + '\n'); }
  catch (_) { /* The application's log consumer may have stopped. */ }
}
event({ kind: 'node', version: process.version });
const originalEmit = net.Server.prototype.emit;
net.Server.prototype.emit = function (name, ...args) {
  if (name === 'listening') {
    const address = this.address();
    if (address && typeof address === 'object') event({ kind: 'port', port: address.port, address: address.address });
  }
  return Reflect.apply(originalEmit, this, [name, ...args]);
};
process.on('uncaughtExceptionMonitor', (error, origin) => {
  event({ kind: 'error', message: String(error && error.stack || error), origin });
});

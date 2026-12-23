'use strict';
// npm calls this adapter for lifecycle / run-script commands. Launchers live
// in private runtime storage, while all original project files stay in place.
const childProcess = require('node:child_process');
process.env.PATH = require('./project-exec-compat.cjs').prepareBins(process.env.PATH);
const result = childProcess.spawnSync('/system/bin/sh', process.argv.slice(2), { stdio: 'inherit', env: process.env });
if (result.error) { console.error(result.error.stack || result.error.message); process.exitCode = 126; }
else if (result.signal) { console.error('[Android shell] terminated by ' + result.signal); process.exitCode = 128 + (require('node:os').constants.signals[result.signal] || 1); }
else process.exitCode = result.status === null ? 1 : result.status;

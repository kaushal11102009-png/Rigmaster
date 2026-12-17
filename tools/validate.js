// Checks the exported files with the official Khronos glTF validator.
const fs = require('fs');
const validator = require(process.cwd() + '/node_modules/gltf-validator');
validator.validateBytes(new Uint8Array(fs.readFileSync(process.argv[2]))).then(r => {
  console.log('VALIDATOR errors=' + r.issues.numErrors + ' warnings=' + r.issues.numWarnings);
  r.issues.messages.filter(m => m.severity === 0).slice(0, 15).forEach(m => console.log('VALIDATOR ' + m.code + ' ' + m.pointer + ' ' + m.message));
  process.exit(r.issues.numErrors ? 1 : 0);
});

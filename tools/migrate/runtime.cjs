// Production settings are transferred over SSH, outside the image and web root.
const fs = require('node:fs');
Object.assign(process.env, JSON.parse(fs.readFileSync('/run/club/runtime.json')));
process.env.PORT = '5010';
process.env.BIND_ADDRESS = '0.0.0.0';
process.env.MONGODB_URI = fs.readFileSync('/run/club/mongo-uri', 'utf8').trim();

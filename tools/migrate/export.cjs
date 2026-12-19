// Run using the live application's Node binary and working directory.
const fs = require('node:fs');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const modules = require('node:module').createRequire(path.join(process.cwd(), 'package.json'));
const { MongoClient } = modules('mongoose').mongo;
const [pid, out, action] = process.argv.slice(2);
async function main() {
  const env = fs.existsSync('.env') ? modules('dotenv').parse(fs.readFileSync('.env')) : {};
  for (const entry of fs.readFileSync('/proc/'+pid+'/environ','utf8').split('\0')) {
    const i=entry.indexOf('=');
    if (i>0) env[entry.slice(0,i)]=entry.slice(i+1);
  }
  const uri=env.MONGODB_URI || 'mongodb://127.0.0.1:27017/sega_multi';
  const client=new MongoClient(uri);
  await client.connect();
  try {
    const db=client.db();
    const dbName=db.databaseName;
    if (!/^[\w-]+$/.test(dbName) || ['config','admin','local'].includes(dbName)) throw Error('Unexpected game database name.');
    const fingerprint=async()=> {
      const result=await db.command({dbHash:1});
      if (!/^[a-f0-9]{32}$/i.test(result.md5)) throw Error('Could not verify source snapshot.');
      return result.md5;
    };
    const sourceHash=await fingerprint();
    if (action==='fingerprint') {
      process.stdout.write(sourceHash+'\n');
      return;
    }
    const settings=Object.fromEntries(Object.entries(env).filter(([k])=>/^(JWT_|MAIL_|GOOGLE_|FIREBASE_|API_BASE_URL$|BASE_URL$)/.test(k)));
    if (!settings.JWT_SECRET) throw Error('Missing production JWT_SECRET; check the current service configuration.');
    for (const key of ['GOOGLE_APPLICATION_CREDENTIALS','FIREBASE_CONFIG']) {
      if (!settings[key] || settings[key].trim().startsWith('{')) continue;
      const filename=key+'.json';
      fs.copyFileSync(settings[key],path.join(out,filename));
      settings[key]='/run/club/'+filename;
    }
    fs.writeFileSync(path.join(out,'runtime.json'), JSON.stringify(settings));
    const version=(await db.admin().command({buildInfo:1})).version.match(/^\d+\.\d+/)[0];
    const collections=(await db.listCollections({type:'collection'}).toArray()).map(x=>x.name);
    const counts={};
    for (const col of collections) counts[col]=await db.collection(col).countDocuments({});
    const config=path.join(out,'dump-config');
    fs.writeFileSync(config,'uri: '+JSON.stringify(uri)+'\n',{mode:0o600});
    try {
      const res=spawnSync('mongodump',['--config='+config,'--db='+dbName,'--gzip','--archive='+path.join(out,'database.gz')],{stdio:['ignore','ignore','pipe']});
      if (res.status!==0) throw Error('mongodump failed; check the Database Tools installation and source read permissions.');
    } finally { fs.unlinkSync(config); }
    if (await fingerprint()!==sourceHash) throw Error('Source changed during backup. Retry during maintenance.');
    fs.writeFileSync(path.join(out,'source.json'),JSON.stringify({dbName,version,counts,sourceHash}));
  } finally { await client.close(); }
}
main().catch(e=>{console.error(e.message.replace(/mongodb(?:\+srv)?:\/\/\S+/g,'[database]'));process.exitCode=1;});

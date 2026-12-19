#!/usr/bin/env bash
# Run in the project's private staging directory on a new Debian/Ubuntu VPS.
set -euo pipefail
umask 077
cd /opt/shahsara-club
die() { echo "$*" >&2; exit 1; }
[[ -r backup/source.json && -s backup/database.gz ]] || die 'Missing source database backup.'
[[ -r /etc/debian_version ]] || die 'This installer supports Debian and Ubuntu.'
if ! command -v docker >/dev/null || ! docker compose version >/dev/null 2>&1; then
  . /etc/os-release
  [[ $ID == ubuntu || $ID == debian ]] || die 'Unsupported Linux distribution.'
  apt-get update
  DEBIAN_FRONTEND=noninteractive apt-get install -y ca-certificates curl python3
  install -d -m 0755 /etc/apt/keyrings
  curl -fsSL "https://download.docker.com/linux/$ID/gpg" -o /etc/apt/keyrings/docker.asc
  chmod 0644 /etc/apt/keyrings/docker.asc
  cat > /etc/apt/sources.list.d/shahsara-docker.sources <<REPO
Types: deb
URIs: https://download.docker.com/linux/$ID
Suites: ${UBUNTU_CODENAME:-$VERSION_CODENAME}
Components: stable
Architectures: $(dpkg --print-architecture)
Signed-By: /etc/apt/keyrings/docker.asc
REPO
  chmod 0644 /etc/apt/sources.list.d/shahsara-docker.sources
  apt-get update
  DEBIAN_FRONTEND=noninteractive apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
fi
systemctl enable --now docker
# Keep public files separate from the backup, code and credentials.
mkdir -p private/runtime site public roms
if [[ -d backup/public ]]; then cp -R backup/public/. public/; fi
if [[ -d backup/roms ]]; then cp -R backup/roms/. roms/; fi
cp cartridges/* roms/
cp emulator/* public/
cp apk site/sega-club.apk
cp apk public/sega-club.apk
cp apk public/sega-club-release.apk
[[ -e site/index.html ]] || cp site.html site/index.html
chmod -R a+rX site public roms
python3 - <<'PY'
from pathlib import Path
import json,re,secrets
b=Path('backup'); p=Path('private'); r=p/'runtime'
s=json.loads((b/'source.json').read_text())
assert re.fullmatch(r'\d+\.\d+',s['version']) and re.fullmatch(r'[\w-]+',s['dbName'])
assert s['dbName'] not in {'admin','local','config'}
def secret(f):
    if not f.exists(): f.write_text(secrets.token_hex(32))
    return f.read_text().strip()
admin=secret(p/'root-password')
app=secret(p/'app-password')
db=s['dbName']
(p/'restore.yml').write_text('uri: '+json.dumps('mongodb://restore:'+admin+'@localhost:27017/?authSource=admin')+'\n')
(p/'init.js').write_text('db.getSiblingDB('+json.dumps(db)+').createUser({user:"club",pwd:'+json.dumps(app)+',roles:[{role:"readWrite",db:'+json.dumps(db)+'}]});\n')
(r/'mongo-uri').write_text('mongodb://club:'+app+'@mongo:27017/'+db+'?authSource='+db)
for f in ['runtime.json','FIREBASE_CONFIG.json','GOOGLE_APPLICATION_CREDENTIALS.json','source.json']:
    if (b/f).exists(): (r/f).write_bytes((b/f).read_bytes())
# Host project directory is root-only. Containers receive only their own bind mounts.
for f in [p/'init.js',p/'root-password',*(x for x in r.iterdir() if x.is_file())]: f.chmod(0o444)
r.chmod(0o755)
Path('.env').write_text('MONGO_VERSION='+s['version']+'\nCLUB_ORIGIN_ID='+secret(p/'origin-id')+'\n')
PY
dc=(docker compose -p shahsara_club)
"${dc[@]}" config -q
"${dc[@]}" pull mongo edge
"${dc[@]}" build app
"${dc[@]}" up -d mongo
mongo_ready=false
for ((i=0;i<60;i++)); do
  if "${dc[@]}" exec -T mongo mongorestore --config=/run/restore.yml --gzip --archive --dryRun < backup/database.gz >/dev/null 2>&1; then mongo_ready=true; break; fi
  sleep 2
done
[[ $mongo_ready == true ]] || die 'MongoDB authentication or archive validation failed.'
digest=$(sha256sum backup/database.gz | cut -d' ' -f1)
if [[ -e private/restored ]]; then
  [[ $(cat private/restored) == "$digest" ]] || die 'The target contains a different migration. Its database was preserved.'
else
  restore_flags=()
  if [[ ! -e private/restore-started ]]; then
  # This is a new installation. A pre-existing game collection must never be merged or dropped.
  "${dc[@]}" run --rm --no-deps -T app node -e '
    require("/app/runtime.cjs"); const {MongoClient}=require("mongoose").mongo;
    (async()=>{const c=await MongoClient.connect(process.env.MONGODB_URI);try{const cols=await c.db().listCollections().toArray();if(cols.length)throw Error("Destination database is not empty");}finally{await c.close()}})().catch(()=>process.exitCode=1)'
    echo "$digest" > private/restore-started
  else
    [[ $(cat private/restore-started) == "$digest" && -z $("${dc[@]}" ps -q app) ]] ||
      die 'The interrupted restore does not match this unpublished staging database.'
    restore_flags=(--drop)
  fi
  "${dc[@]}" exec -T mongo mongorestore --config=/run/restore.yml --gzip --archive --stopOnError "${restore_flags[@]}" < backup/database.gz
  "${dc[@]}" run --rm --no-deps -T app node -e '
    require("/app/runtime.cjs");const s=require("/run/club/source.json");const {MongoClient}=require("mongoose").mongo;
    (async()=>{const c=await MongoClient.connect(process.env.MONGODB_URI);try{for(const [col,n] of Object.entries(s.counts)){if(await c.db().collection(col).countDocuments()!==n)throw Error("Count mismatch: "+col)}}finally{await c.close()}})().catch(e=>{console.error(e.message);process.exitCode=1})'
  echo "$digest" > private/restored
fi
"${dc[@]}" up -d app
ready=false
for ((i=0;i<30;i++)); do
  if "${dc[@]}" exec -T app node -e 'fetch("http://127.0.0.1:5010/sega-api/health").then(async r=>{if((await r.json()).service!=="sega-multi-server")process.exitCode=1}).catch(()=>process.exitCode=1)' ; then ready=true; break; fi
  sleep 2
done
[[ $ready == true ]] || die 'Backend health check failed.'
"${dc[@]}" run --rm --no-deps -T edge caddy validate --config /etc/caddy/Caddyfile
"${dc[@]}" up -d edge

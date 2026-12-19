#!/usr/bin/env bash
# The payload contains the release APK, the importer and the three backend changes.
set -euo pipefail
stage=$1
die() { echo "$*" >&2; exit 1; }
romzip=
pics=
for dir in /home/shahsara.com /home/shahsara.com/public_html /opt/shahsara-club/site; do
  for name in sega-game.zip sega-games.zip; do
    if [[ -z $romzip && -s $dir/$name ]]; then romzip=$dir/$name; fi
  done
  if [[ -z $pics && -s $dir/sega-pictures.zip ]]; then pics=$dir/sega-pictures.zip; fi
done
python=$(command -v python3)
command -v git >/dev/null || { apt-get update && apt-get install -y git; }
paths=(src/config/gamesCatalog.js src/index.js src/socket/wsHub.js)
cd "$stage"
club=/opt/shahsara-club
if [[ -f $club/compose.yaml && -d $club/app/src && -d $club/roms ]]; then
  backend=$club/app
  roms=$club/roms
  public=$club/public
  site=$club/site
  restart() { (cd "$club" && docker compose -p shahsara_club up -d --build --no-deps app); }
  check_js() { (cd "$club" && docker compose -p shahsara_club exec -T app node --check -) < "$1"; }
else
  candidates=()
  for proc in /proc/[0-9]*; do
    dir=$(readlink "$proc/cwd" || :)
    exe=$(readlink "$proc/exe" || :)
    [[ ${exe##*/} == node && -f $dir/src/socket/wsHub.js && -f $dir/package.json ]] || continue
    grep -Eq '"name"[[:space:]]*:[[:space:]]*"sega-multi-server"' "$dir/package.json" || continue
    listeners=$(ss -Hltnp)
    [[ $listeners == *"pid=${proc##*/},"* ]] || continue
    candidates+=("$proc")
  done
  [[ ${#candidates[@]} == 1 ]] || die 'Unable to identify a unique running club backend.'
  proc=${candidates[0]}
  backend=$(readlink "$proc/cwd")
  node=$(readlink "$proc/exe")
  local_api=
  for port in $(ss -Hltnp | awk -v owner="pid=${proc##*/}," 'index($0,owner){n=split($4,a,":"); print a[n]}'); do
    if curl -fsS --max-time 3 "http://127.0.0.1:$port/sega-api/health" | grep -q 'sega-multi-server'; then
      local_api="http://127.0.0.1:$port/sega-api"; break
    fi
  done
  [[ -n $local_api ]] || die 'Cannot reach the club API on the listening process.'
  check_js() { "$node" --check "$1"; }
  roms=$backend/roms
  public=$backend/public
  site=
  for dir in /home/shahsara.com/public_html /home/shahsara.com /var/www/shahsara.com /var/www/html "$public"; do
    if [[ -f $dir/sega-club.apk ]]; then site=$dir; break; fi
  done
  [[ -n $site ]] || die 'Cannot locate the published APK.'
  id=$(tr '\0' '\n' < "$proc/environ" | sed -n 's/^pm_id=//p')
  if [[ $id =~ ^[0-9]+$ ]]; then
    pmhome=$(tr '\0' '\n' < "$proc/environ" | sed -n 's/^PM2_HOME=//p')
    if [[ -z $pmhome ]]; then
      userhome=$(tr '\0' '\n' < "$proc/environ" | sed -n 's/^HOME=//p')
      pmhome=$userhome/.pm2
    fi
    [[ $pmhome == /* && -S $pmhome/rpc.sock ]] || die 'Cannot locate the active PM2 socket for the game service.'
    owner=$(stat -c %U "$pmhome/rpc.sock")
    pm=$(PATH="$(dirname "$node"):$PATH" command -v pm2) || die 'Cannot locate the PM2 executable.'
    manager=(env "PM2_HOME=$pmhome" "PATH=$(dirname "$node"):$PATH" "$pm")
    if [[ $(id -un) != "$owner" ]]; then manager=(runuser -u "$owner" -- "${manager[@]}"); fi
    # npm and shell wrappers can be the managed PID while a child owns the HTTP port.
    pm2_target() {
      (cd / && "${manager[@]}" jlist) | "$python" "$stage/pm2_service.py" "${proc##*/}"
    }
    id=$(pm2_target)
    restart() { (cd / && "${manager[@]}" restart "$id"); }
  else
    unit=$(sed -nE 's#^.*/([^/]+\.service)$#\1#p' "$proc/cgroup" | head -1)
    [[ -n $unit && $(systemctl show -p MainPID --value "$unit") == "${proc##*/}" ]] || die 'Cannot identify the backend service manager.'
    restart() { systemctl restart "$unit"; }
  fi
fi
index=$roms/library/catalog.json
catalog_count() {
  "$python" -c 'import json,sys; items=json.load(open(sys.argv[1])); assert isinstance(items,list) and items and all(g.get("id") and g.get("sha256") for g in items); print(len(items))' "$index"
}
if ! count=$(catalog_count 2>/dev/null) ||
   [[ -n $romzip && $romzip -nt $index ]] || [[ -n $pics && $pics -nt $index ]]; then
  [[ -n $romzip && -n $pics ]] || die 'Missing sega-game.zip or sega-pictures.zip under /home/shahsara.com.'
  if ! python3 -c 'from PIL import Image' 2>/dev/null; then
    apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y python3-pil
  fi
  python=/usr/bin/python3
  if ! "$python" -c 'from PIL import Image'; then python=$(command -v python3); fi
  echo 'در حال آماده‌سازی کارتریج‌ها و تصاویر روی سرور…'
  "$python" import.py "$romzip" "$pics" "$roms"
  count=$(catalog_count)
fi
echo "کارتریج‌های واردشده روی سرور: $count"
# Version 1.0.31 can read this static index even before the service restart.
if [[ -n ${local_api:-} ]]; then
  if curl -fsS --max-time 10 "$local_api/roms/library/catalog.json" |
     "$python" -c 'import json,sys; items=json.load(sys.stdin); sys.exit(not isinstance(items, list) or len(items)!=int(sys.argv[1]))' "$count"; then
    echo 'فهرست جایگزین از سرویس بازی دریافت و تأیید شد.'
  else
    echo 'مسیر جایگزین هنوز در سرویس فعلی در دسترس نیست. بررسی مسیر اصلی پس از راه‌اندازی ادامه دارد.'
  fi
fi
for path in "${paths[@]}"; do
  mkdir -p "merged/$(dirname "$path")" "before/$(dirname "$path")"
  cp -p "$backend/$path" "before/$path"
  # These released files are already incorporated into the new sources.
  live_hash=$(sha256sum "$backend/$path" | cut -d' ' -f1)
  if [[ $path == src/socket/wsHub.js && ( $live_hash == 036c76472f56a7c1f1a937e90f35ffcdef1d7eeb619aa3bbdfb267571f486934 || $live_hash == 3d5a5a07b3d2f0750c4916a70c7c8a4ab654fff0ad8edd2911c437d8078ee85c || $live_hash == a4e877750fa74d08059f0fc53a7e32a0c47f46f415d97f1421fa77bbe861b545 ) ]] ||
     grep -Fqx "$live_hash" "base/$path.hashes" ||
     [[ $path == src/config/gamesCatalog.js && $live_hash == cdbff61f2b6ebce0b89dd63709fe6fb5d9f72a5dee43d24ef3f4a684bd0ed6dc ]] ||
     [[ $path == src/socket/wsHub.js && $live_hash == ecb3da6a4d2874e45fbf7be26f63b477f5817a97b9116734782c0b86008145e3 ]]; then
    cp "new/$path" "merged/$path"
  elif [[ $path == src/index.js ]]; then
    "$python" install_routes.py "before/$path" "new/$path" "merged/$path"
    echo 'مسیرهای کتابخانه به تنظیمات فعلی سرور متصل شدند.'
  else
    git merge-file -p "$backend/$path" "base/$path" "new/$path" > "merged/$path" ||
      die "Cannot apply library changes cleanly to $path"
  fi
  check_js "merged/$path"
done
for path in "${paths[@]}"; do
  cmp -s "before/$path" "$backend/$path" || die "Service code changed during installation: $path"
done
if declare -F pm2_target >/dev/null; then
  # Importing the ZIPs takes time. Recheck before touching the running service.
  current_id=$(pm2_target)
  [[ $current_id == "$id" ]] || die 'PM2 changed during import. Run the installer again.'
fi
# Install source atomically per file; restore the previous backend on failed startup or catalog verification.
put() { install -m 0644 "$1" "$2.library-tmp" && mv -fT "$2.library-tmp" "$2"; }
restore() {
  trap - ERR
  for path in "${paths[@]}"; do put "before/$path" "$backend/$path"; done
  restart
  exit 1
}
trap restore ERR
for path in "${paths[@]}"; do put "merged/$path" "$backend/$path"; done
restart
# Roll back if the new process itself fails to boot. A stale public proxy must
# not silently replace a healthy local backend with the old release.
local_ok=false
for ((i=0;i<30;i++)); do
  if [[ $backend == "$club/app" ]]; then
    if (cd "$club" && docker compose -p shahsara_club exec -T app node -e '
      fetch("http://127.0.0.1:5010/sega-api/library").then(r=>r.json()).then(p=>{if(p.importedCount!==Number(process.argv[1]))process.exitCode=1}).catch(()=>process.exitCode=1)' "$count"); then local_ok=true; break; fi
  else
    if curl -fsS --max-time 4 "$local_api/library" | "$python" -c 'import json,sys;sys.exit(json.load(sys.stdin).get("importedCount")!=int(sys.argv[1]))' "$count"; then local_ok=true; break; fi
  fi
  sleep 2
done
[[ $local_ok == true ]] || restore
trap - ERR
"$python" verify.py "$count"
put release.apk "$public/sega-club.apk"
put release.apk "$public/sega-club-release.apk"
if [[ $site != "$public" ]]; then put release.apk "$site/sega-club.apk"; fi
echo 'کتابخانهٔ بازی‌ها فعال شد.'

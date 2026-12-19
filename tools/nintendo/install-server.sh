#!/usr/bin/env bash
# Called over SSH with the release zip on standard input.
set -euo pipefail
umask 077
stage=$(mktemp -d)
trap 'rm -rf -- "$stage"' EXIT
die() { echo "$*" >&2; exit 1; }
cat > "$stage/release.zip"
cd "$stage"
expected=$1
[[ $(sha256sum release.zip | cut -d' ' -f1) == "$expected" ]] || die 'Upload checksum mismatch.'
files=(roms/nes_battletoads_dd.nes roms/snes_bomberman.sfc src/config/gamesCatalog.js src/socket/wsHub.js src/index.js)
unzip -oq release.zip "${files[@]}"
for f in "${files[@]}"; do [[ -s $f ]] || die "Missing $f"; done

# Match the running backend by its own package and its listening TCP socket.
matches=()
for proc in /proc/[0-9]*; do
  exe=$(readlink "$proc/exe" || true)
  [[ ${exe##*/} == node || ${exe##*/} == nodejs ]] || continue
  cwd=$(readlink -f "$proc/cwd" || true)
  while [[ -n $cwd && $cwd != / ]]; do
    if [[ -f $cwd/src/index.js && -r $cwd/package.json ]] &&
       grep -Eq '"name"[[:space:]]*:[[:space:]]*"sega-multi-server"' "$cwd/package.json"; then
      pid=${proc##*/}
      address=$(ss -H -ltnp | awk -v key="pid=$pid," 'index($0,key) {print $4}')
      for socket in $address; do
        port=${socket##*:}
        api="http://127.0.0.1:$port/sega-api"
        if curl -fsS --max-time 3 "$api/health" 2>/dev/null | grep -q 'sega-multi-server'; then
          matches+=("$pid"); root=$cwd; node=$exe; local_api=$api
        fi
      done
      break
    fi
    cwd=${cwd%/*}
  done
done
[[ ${#matches[@]} == 1 ]] || die "Expected one running Sega service; found ${#matches[@]}. Check the SSH host and service account."
pid=${matches[0]}
env_value() { tr '\0' '\n' < "/proc/$pid/environ" | sed -n "s/^$1=//p" | head -1; }
verify_games() {
  local url=$1
  curl -fsS --max-time 8 "$url/games?nintendo=1" |
    "$node" -e 'let s="";process.stdin.on("data",x=>s+=x).on("end",()=>{const g=JSON.parse(s).games;process.exit([["nes_battletoads_dd","nintendo_nes"],["snes_bomberman","super_nintendo"]].every(([id,c])=>g.some(x=>x.id===id&&x.consoleType===c))?0:1)})' &&
  for f in "${files[@]:0:2}"; do
    curl -fsS --max-time 12 "$url/$f" -o "$stage/probe" && cmp -s "$stage/$f" "$stage/probe" || return 1
  done
}
if verify_games "$local_api" >/dev/null 2>&1; then
  echo 'The running backend already serves both Nintendo games and ROMs.'
  exit 0
fi
# Restart only the process manager entry that owns the matching listener.
pm_id=$(env_value pm_id)
if [[ $pm_id =~ ^[0-9]+$ ]]; then
  owner=$(stat -c %U "/proc/$pid")
  pm_home=$(env_value PM2_HOME)
  node_bin=$(dirname "$node")
  pm=$(PATH="$node_bin:$PATH" command -v pm2) || die 'Cannot locate pm2 for the running service.'
  [[ -n $pm_home ]] || die 'Cannot identify the active PM2 home.'
  manager=(env "PATH=$node_bin:$PATH" "PM2_HOME=$pm_home" "$pm")
  if [[ $(id -un) != "$owner" ]]; then manager=(runuser -u "$owner" -- "${manager[@]}"); fi
  [[ $("${manager[@]}" pid "$pm_id") == "$pid" ]] || die 'PM2 process identity mismatch.'
  restart=("${manager[@]}" restart "$pm_id")
else
  unit=$(sed -nE 's#^.*/([^/]+\.service)(/.*)?$#\1#p' "/proc/$pid/cgroup" | head -1)
  [[ -n $unit ]] || die 'Cannot identify a systemd or PM2 service to restart.'
  main_pid=$(systemctl show -p MainPID --value "$unit")
  ancestor=$pid
  while [[ $ancestor != "$main_pid" && $ancestor -gt 1 ]]; do
    ancestor=$(awk '/^PPid:/{print $2}' "/proc/$ancestor/status")
  done
  [[ $ancestor == "$main_pid" && $ancestor -gt 1 && $unit != pm2-* ]] || die 'Unexpected supervisor; stopped before installing.'
  restart=(systemctl restart "$unit")
fi

for f in "${files[@]:2}"; do "$node" --check "$stage/$f"; done
backup=$(mktemp -d "$root/.nintendo-backup.XXXXXXXX")
echo "Service directory: $root"
echo "Backup: $backup"
for f in "${files[@]}"; do
  if [[ -f $root/$f ]]; then mkdir -p "$backup/$(dirname "$f")"; cp -p "$root/$f" "$backup/$f"; fi
done
install_one() {
  local src=$1 dest=$2 tmp
  mkdir -p "$(dirname "$dest")"
  tmp=$(mktemp "$(dirname "$dest")/.nintendo.XXXXXXXX")
  install -m 0644 "$src" "$tmp" && mv -fT "$tmp" "$dest"
}
rollback() {
  trap - ERR HUP INT TERM
  set +e
  echo "Restoring from $backup" >&2
  for f in "${files[@]}"; do
    if [[ -f $backup/$f ]]; then install_one "$backup/$f" "$root/$f"; else rm -f -- "$root/$f"; fi
  done
  "${restart[@]}"
  exit 1
}
trap rollback ERR HUP INT TERM
for f in "${files[@]}"; do install_one "$stage/$f" "$root/$f"; done
"${restart[@]}"
for ((i=0; i<20; i++)); do
  if verify_games "$local_api" >/dev/null 2>&1; then
    trap - ERR HUP INT TERM
    echo 'Verified both Nintendo games and their ROMs on the running backend.'
    exit 0
  fi
  sleep 1
done
rollback

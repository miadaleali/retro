#!/usr/bin/env bash
# stdout is the private backup archive.
set -euo pipefail
umask 077
stage=$(mktemp -d)
trap 'rm -rf -- "$stage"' EXIT
cat > "$stage/export.cjs"
matches=()
for proc in /proc/[0-9]*; do
  node=$(readlink "$proc/exe" || :)
  [[ ${node##*/} == node || ${node##*/} == nodejs ]] || continue
  cwd=$(readlink "$proc/cwd" || :)
  [[ -f $cwd/package.json && -f $cwd/src/index.js ]] || continue
  grep -Eq '"name"[[:space:]]*:[[:space:]]*"sega-multi-server"' "$cwd/package.json" || continue
  pid=${proc##*/}
  sockets=$(ss -Hltnp)
  [[ $sockets == *"pid=$pid,"* ]] || continue
  matches+=("$proc")
done
[[ ${#matches[@]} == 1 ]] || { echo 'Cannot uniquely identify the running game backend.' >&2; exit 1; }
proc=${matches[0]}
cd "$proc/cwd"
if [[ ${1:-export} == fingerprint ]]; then
  exec_node="$proc/exe"
  "$exec_node" "$stage/export.cjs" "${proc##*/}" "$stage" fingerprint
  exit
fi
if ! command -v mongodump >/dev/null && command -v apt-get >/dev/null; then
  (cd "$stage" && apt-get download mongodb-database-tools >&2 && dpkg-deb -x ./*.deb tools)
  export PATH="$stage/tools/usr/bin:$PATH"
fi
command -v mongodump >/dev/null || { echo 'MongoDB Database Tools (mongodump) are required on the source.' >&2; exit 1; }
mkdir "$stage/backup"
"$proc/exe" "$stage/export.cjs" "${proc##*/}" "$stage/backup"
# Preserve extra cartridges and previously published emulator files. New APKs are supplied separately.
for assets in roms public; do
  if [[ -d $assets ]]; then cp -RL "$assets" "$stage/backup/$assets"; fi
done
tar -C "$stage/backup" -czf - .

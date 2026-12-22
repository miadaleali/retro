#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"
latest -f status=success
mkdir -p releases
size=$(gh api "repos/$repo/actions/runs/$run/artifacts?per_page=100" --jq '[.artifacts[] | select(.expired == false and (.name | startswith("retro-debug-"))) | .size_in_bytes] | add // 0')
[[ "$size" =~ ^[1-9][0-9]*$ ]] || { echo 'آرتیفکت معتبر پیدا نشد.' >&2; exit 1; }
available=$(df -B1 --output=avail releases | tail -1)
(( available > 3 * size + 536870912 )) || { echo 'فضای آزاد کافی نیست.' >&2; exit 1; }
dest=$(mktemp -d "releases/$run.XXXXXX")
gh run download "$run" -R "$repo" -p 'retro-debug-*' -D "$dest"
[[ -n $(find "$dest" -name '*.apk' -type f -print -quit) ]] || { echo 'APK پیدا نشد.' >&2; exit 1; }
find "$dest" -name '*.apk' -type f

#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"
variant=${2:-debug}
case "$variant" in
  debug) ;;
  release) workflow=android-release.yml ;;
  *) echo "Usage: $0 [branch] [debug|release]" >&2; exit 2 ;;
esac
latest -f status=success
mkdir -p releases
size=$(gh api "repos/$repo/actions/runs/$run/artifacts?per_page=100" --jq '[.artifacts[] | select(.expired == false and (.name | startswith("retro-'"$variant"'-"))) | .size_in_bytes] | add // 0')
[[ "$size" =~ ^[1-9][0-9]*$ ]] || { echo 'آرتیفکت معتبر پیدا نشد.' >&2; exit 1; }
available=$(df -B1 --output=avail releases | tail -1)
(( available > 3 * size + 536870912 )) || { echo 'فضای آزاد کافی نیست.' >&2; exit 1; }
dest=$(mktemp -d "releases/$run.XXXXXX")
gh run download "$run" -R "$repo" -p 'retro-'"$variant"'-*' -D "$dest"
[[ -n $(find "$dest" -name '*.apk' -type f -print -quit) ]] || { echo 'APK پیدا نشد.' >&2; exit 1; }
find "$dest" -name '*.apk' -type f

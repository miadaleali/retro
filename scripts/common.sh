set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
repo=miadaleali/retro
workflow=android-build.yml
branch=${1:-$(git branch --show-current)}
[[ -n "$branch" ]] || { echo 'نام شاخه را وارد کنید.' >&2; exit 1; }
latest() {
  run=$(gh api --method GET "repos/$repo/actions/runs" -f branch="$branch" -F per_page=100 "$@" --jq '[.workflow_runs[] | select(.path == ".github/workflows/android-build.yml")][0].id // empty')
  [[ "$run" =~ ^[0-9]+$ ]] || { echo 'اجرای مطابق پیدا نشد.' >&2; exit 1; }
}

#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"
latest
gh run view "$run" -R "$repo"
if [[ $(gh run view "$run" -R "$repo" --json conclusion -q .conclusion) == failure ]]; then
  gh run view "$run" -R "$repo" --log-failed | tail -n 100
  exit 1
fi
echo 'وضعیت آخرین تست مستقل رابط کاربری'
gh api --method GET "repos/$repo/actions/runs" -f branch="$branch" -F per_page=100 \
  --jq '[.workflow_runs[] | select(.path == ".github/workflows/android-ui.yml")][0] | if . then [.head_sha,.status,.conclusion,.html_url] | @tsv else "اجرا یافت نشد" end'

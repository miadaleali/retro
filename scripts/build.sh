#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"
gh workflow run "$workflow" -R "$repo" --ref "$branch"

#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"
gh workflow run android-release.yml -R "$repo" --ref "$branch" "${@:2}"

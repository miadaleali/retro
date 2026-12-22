#!/usr/bin/env bash
# فقط یک بار، پس از بررسی کلیدهای قبلی، خارج از گردش کار اجرا شود.
set -euo pipefail
umask 077
repo=miadaleali/retro
names=$(gh api --paginate "repos/$repo/actions/secrets" --jq '.secrets[].name')
if grep -Eiq 'keystore|signing|debug.*(key|pass)' <<< "$names"; then
  echo 'ابتدا اطلاعات امضای قبلی را بررسی کنید. تغییری انجام نشد.' >&2
  exit 1
fi
[[ ! -e "$HOME/.android/debug.keystore" && ! -e signing.properties ]] || exit 1
tmp=$(mktemp -d /dev/shm/retro.XXXXXXXX)
trap 'rm -rf "$tmp"' EXIT
openssl rand -hex 32 > "$tmp/password"
openssl req -new -x509 -newkey rsa:3072 -nodes -days 10000 -sha256 \
  -subj '/CN=Retro Debug' -keyout "$tmp/key" -out "$tmp/cert" 2>/dev/null
openssl pkcs12 -export -name retrodebug -inkey "$tmp/key" -in "$tmp/cert" \
  -passout "file:$tmp/password" -out "$tmp/retro.p12"
bundle=$(base64 -w0 "$tmp/retro.p12")
printf '%s:%s' "$(cat "$tmp/password")" "$bundle" | gh secret set RETRO_DEBUG_SIGNING -R "$repo"
openssl x509 -in "$tmp/cert" -noout -fingerprint -sha256

#!/usr/bin/env bash
set -euo pipefail
OUT="${1:-./sayer-store-local-root-ca.crt}"
mkdir -p "$(dirname "$OUT")"
docker compose cp caddy:/data/caddy/pki/authorities/local/root.crt "$OUT"
chmod 644 "$OUT"
echo "Caddy local CA exported to: $OUT"
echo "Install this CA certificate on each approved Android device, then connect to https://sayer-store.lan:8443"

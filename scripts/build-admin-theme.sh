#!/usr/bin/env bash
# Build ldap-resilient-admin theme JAR (no Keycloak server image rebuild).
#
# Prerequisites:
#   - Docker
#   - Keycloak 26.3.x source checkout (same minor as your server)
#
#   export KEYCLOAK_UPSTREAM=/path/to/keycloak
#   ./scripts/build-admin-theme.sh
#
# Output: admin-theme/target/keycloak-ldap-resilient-admin-theme-1.0.0.jar
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UPSTREAM="${KEYCLOAK_UPSTREAM:?Set KEYCLOAK_UPSTREAM to Keycloak source checkout (26.3.x)}"
OUT_DIR="${ROOT}/admin-theme/target"
IMAGE="${IMAGE:-keycloak-ldap-resilient-admin-theme-build}"
CID="${CID:-keycloak-ldap-resilient-admin-theme-out}"
STAGING="${ROOT}/.build/keycloak-js"

"${ROOT}/scripts/apply-admin-ui-patches.sh"

rm -rf "$STAGING"
mkdir -p "${ROOT}/.build"
cp -a "${UPSTREAM}/js/." "$STAGING"

mkdir -p "$OUT_DIR"
rm -f "${OUT_DIR}/keycloak-ldap-resilient-admin-theme-1.0.0.jar"

docker build -f "${ROOT}/admin-theme/Dockerfile" -t "$IMAGE" "$ROOT"
docker rm -f "$CID" >/dev/null 2>&1 || true
docker create --name "$CID" "$IMAGE" >/dev/null
docker cp "${CID}:/out/." "${OUT_DIR}/"
docker rm -f "$CID" >/dev/null

ls -la "${OUT_DIR}/keycloak-ldap-resilient-admin-theme-1.0.0.jar"
echo "Deploy to Keycloak providers/ and set Admin console theme = ldap-resilient-admin"

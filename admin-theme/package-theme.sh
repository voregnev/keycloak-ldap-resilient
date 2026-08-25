#!/usr/bin/env bash
# Assemble ldap-resilient-admin theme JAR from a built keycloak.v2 admin tree.
set -euo pipefail

BUILT_ADMIN="${1:?built admin dir (…/theme/keycloak.v2/admin)}"
MESSAGES_DIR="${2:?messages dir with messages_en.properties}"
OUT_DIR="${3:?output directory}"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STAGE="$(mktemp -d)"
THEME_ADMIN="${STAGE}/theme/ldap-resilient-admin/admin"
JAR_NAME="keycloak-ldap-resilient-admin-theme-1.0.0.jar"
THEME_ID="ldap-resilient-admin"

cleanup() { rm -rf "$STAGE"; }
trap cleanup EXIT

mkdir -p "${THEME_ADMIN}/resources" "${THEME_ADMIN}/messages" "${STAGE}/META-INF" "${OUT_DIR}"

cp -a "${ROOT}/maven-resources/META-INF/." "${STAGE}/META-INF/"
cp -a "${ROOT}/maven-resources/theme/${THEME_ID}/admin/index.ftl" "${THEME_ADMIN}/"
cp -a "${ROOT}/maven-resources/theme/${THEME_ID}/admin/theme.properties" "${THEME_ADMIN}/"
cp -a "${MESSAGES_DIR}/." "${THEME_ADMIN}/messages/"

if [[ ! -d "${BUILT_ADMIN}/resources" ]]; then
  echo "ERROR: missing ${BUILT_ADMIN}/resources" >&2
  exit 1
fi
cp -a "${BUILT_ADMIN}/resources/." "${THEME_ADMIN}/resources/"

(
  cd "$STAGE"
  if command -v jar >/dev/null 2>&1; then
    jar cf "${OUT_DIR}/${JAR_NAME}" META-INF theme
  else
    zip -qr "${OUT_DIR}/${JAR_NAME}" META-INF theme
  fi
)

echo "Wrote ${OUT_DIR}/${JAR_NAME} ($(wc -c <"${OUT_DIR}/${JAR_NAME}" | tr -d ' ') bytes)"

#!/usr/bin/env bash
# Apply Admin UI patches to a Keycloak source checkout (tag 26.3.3).
#
#   KEYCLOAK_UPSTREAM=/path/to/keycloak ./scripts/apply-admin-ui-patches.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UPSTREAM="${KEYCLOAK_UPSTREAM:?Set KEYCLOAK_UPSTREAM to Keycloak source checkout (26.3.x)}"
PATCHES="${ROOT}/patches/admin-ui"

if [[ ! -d "$UPSTREAM/js/apps/admin-ui" ]]; then
  echo "ERROR: admin-ui not found: $UPSTREAM/js/apps/admin-ui" >&2
  exit 1
fi

echo "Applying patches → $UPSTREAM"

cp "${PATCHES}/LdapSettingsAdvanced.tsx" \
  "${UPSTREAM}/js/apps/admin-ui/src/user-federation/ldap/LdapSettingsAdvanced.tsx"

MSG="${UPSTREAM}/js/apps/admin-ui/maven-resources/theme/keycloak.v2/admin/messages/messages_en.properties"
if ! grep -q '^loginDomains=' "$MSG"; then
  cat "${PATCHES}/messages_en.loginDomains.properties" >>"$MSG"
  echo "Appended loginDomains i18n keys"
else
  echo "loginDomains keys already present — skipped"
fi

echo "Done."

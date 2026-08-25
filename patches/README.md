# Admin UI patches

Adds **Login domains** to LDAP User Federation → **Advanced settings**.

## Files

| File | Target in Keycloak source |
|------|---------------------------|
| `admin-ui/LdapSettingsAdvanced.tsx` | `js/apps/admin-ui/src/user-federation/ldap/LdapSettingsAdvanced.tsx` |
| `admin-ui/messages_en.loginDomains.properties` | append to `js/apps/admin-ui/maven-resources/theme/keycloak.v2/admin/messages/messages_en.properties` |

Apply:

```bash
export KEYCLOAK_UPSTREAM=/path/to/keycloak   # checkout at tag 26.3.3
./scripts/apply-admin-ui-patches.sh
```

Then build the admin theme JAR (see root README).

## Admin theme

Patches are baked into theme **`ldap-resilient-admin`**. Deploy the theme JAR to `providers/` and select it under **Realm settings → Themes → Admin console theme**.

No Keycloak server image rebuild is required.

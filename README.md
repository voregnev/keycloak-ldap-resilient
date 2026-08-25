# Keycloak LDAP Resilient

Keycloak **26.3.x** extension for multi–LDAP-federation setups:

- **Domain routing** — config `loginDomains` per User Federation; login `user@domain` hits only matching LDAP
- **Soft-fail** — LDAP connectivity errors are treated as “user not found” so login can continue to the next federation
- **Stock Admin UI** — overrides factory id `ldap` (not a separate provider id), so mappers, Kerberos, and Test connection keep working

Tested against Keycloak **26.3.3**.

## Problem

With several LDAP User Federation providers in one realm, Keycloak walks federations in order. If one federation throws a connectivity error (unknown host, timeout, …), login **stops** — it does not try the next provider.

This extension:

1. Skips federations when the login domain does not match `loginDomains`
2. Converts connectivity failures into `null` / empty results so the chain continues

Keycloak’s contract stays the same: `null` → next provider; an uncaught exception fails the whole login. The SPI keeps returning `null` on soft-fail and avoids throwing on connectivity errors.

## Architecture

```mermaid
flowchart TD
  login["Login string"]
  local["Local user DB"]
  loop["Enabled UserLookupProviders by priority"]
  check{"loginDomains set?"}
  bare{"has @ ?"}
  domain{"domain in loginDomains?"}
  ldap["LDAP bind/search"]
  soft{"CommunicationException?"}
  hit["UserModel"]
  miss["null - next provider"]

  login --> local --> loop --> check
  check -->|empty| ldap
  check -->|set| bare
  bare -->|no at| miss
  bare -->|yes| domain
  domain -->|no| miss
  domain -->|yes| ldap
  ldap --> soft
  soft -->|yes| miss
  soft -->|no hit| hit
  soft -->|no miss| miss
```

## Behaviour

| Login input | `loginDomains` empty | `loginDomains` set |
|-------------|----------------------|--------------------|
| `user@domain` | query LDAP | query only if `domain` is listed |
| `user` (no `@`) | query LDAP | **skip** federation |

Empty `loginDomains` = “common” federation (legacy behaviour).

## Project layout

```
├── src/                          SPI (Java)
├── patches/admin-ui/             Admin Console patch (loginDomains field)
├── admin-theme/                  Packages patched admin UI as theme JAR
├── scripts/
│   ├── build-spi.sh
│   ├── build-admin-theme.sh
│   ├── apply-admin-ui-patches.sh
│   └── set_login_domains.py      Bulk-set loginDomains via Admin API
└── examples/
    ├── domains.example.json
    └── kubernetes/install-jar-to-pvc.sh
```

## Build SPI

Docker (no local JDK):

```bash
./scripts/build-spi.sh
# → target/keycloak-ldap-resilient-1.0.0.jar
```

Or Maven:

```bash
mvn -DskipTests package
```

Deploy: copy JAR to Keycloak `providers/` and restart.

## Admin UI: `loginDomains` field

The stock Admin Console does not expose `loginDomains`. This project ships:

1. **Patches** under `patches/admin-ui/` (applied to Keycloak source)
2. **Theme JAR** `ldap-resilient-admin` — no Keycloak **server image** rebuild

### Build admin theme

Requires a [Keycloak source checkout](https://github.com/keycloak/keycloak) at the **same minor version** as your server (e.g. tag `26.3.3`):

```bash
git clone --depth 1 --branch 26.3.3 https://github.com/keycloak/keycloak.git
export KEYCLOAK_UPSTREAM=$PWD/keycloak

./scripts/build-admin-theme.sh
# → admin-theme/target/keycloak-ldap-resilient-admin-theme-1.0.0.jar
```

Deploy theme JAR to `providers/` and restart.

Enable: **Realm settings → Themes → Admin console theme → `ldap-resilient-admin`**

## Bulk configuration

```bash
export KEYCLOAK_URL=https://keycloak.example.com
export KEYCLOAK_ADMIN_PASSWORD=...

uv run --with requests python3 scripts/set_login_domains.py myrealm \
  --domains-json examples/domains.example.json

uv run --with requests python3 scripts/set_login_domains.py myrealm --yes \
  --domains-json examples/domains.example.json
```

JSON keys are **User Federation component names** (as shown in Admin Console).

## Kubernetes example

```bash
JAR_PATH=./target/keycloak-ldap-resilient-1.0.0.jar \
NS=keycloak STATEFULSET=keycloak PROVIDERS_PVC=keycloak-providers-pvc \
./examples/kubernetes/install-jar-to-pvc.sh
```

Repeat for the admin theme JAR if used.

## Why `providerId=ldap`?

Keycloak Admin Console only renders the full LDAP UI when `providerId` is `ldap`. A custom id (e.g. `ldap-resilient`) gets a generic form without mappers or Kerberos.

This SPI registers as `ldap` with `order()=100` so it overrides the stock factory at runtime while keeping the same Admin UI routes.

## License

Apache License 2.0 — see [LICENSE](LICENSE).

## Upstream

Based on Keycloak LDAP User Storage. Admin UI patches target `js/apps/admin-ui` from the matching Keycloak release.

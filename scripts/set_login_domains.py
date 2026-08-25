#!/usr/bin/env python3
# /// script
# requires-python = ">=3.11"
# dependencies = [
#   "requests>=2.28",
# ]
# ///
"""
Set `loginDomains` on LDAP User Federation components via Admin REST API.

Also switches legacy providerId `ldap-resilient` → `ldap` (stock Admin UI id).

Dry-run by default. Pass --yes to apply.

Environment:
  KEYCLOAK_URL / TARGET_KEYCLOAK_URL   (default http://localhost:8080)
  KEYCLOAK_ADMIN_USER                  (default admin)
  KEYCLOAK_ADMIN_PASSWORD / KC_PASS
  VERIFY_SSL=1                         verify TLS certificates

Domains JSON (--domains-json, required unless --skip-domains):
  Keys = User Federation **name** (component name).
  Values = comma-separated domains, list of domains, or empty string.

  {
    "ldap-corp-a": "corp-a.example.com,corp-a.local",
    "ldap-corp-b": ["corp-b.example.com"],
    "ldap-common": ""
  }

Examples:
  uv run --with requests python3 scripts/set_login_domains.py myrealm \\
    --domains-json examples/domains.example.json
  uv run --with requests python3 scripts/set_login_domains.py myrealm --yes \\
    --domains-json examples/domains.example.json
"""
from __future__ import annotations

import argparse
import json
import os
import sys
from getpass import getpass
from pathlib import Path
from typing import Any

try:
    import requests
except ImportError:
    print("Install requests: pip install requests", file=sys.stderr)
    sys.exit(2)

try:
    import urllib3

    urllib3.disable_warnings(urllib3.exceptions.InsecureRequestWarning)
except ImportError:
    pass

USER_STORAGE = "org.keycloak.storage.UserStorageProvider"
LEGACY_PROVIDER = "ldap-resilient"
TARGET_PROVIDER = "ldap"
KNOWN_PROVIDERS = (TARGET_PROVIDER, LEGACY_PROVIDER)
LOGIN_DOMAINS_KEY = "loginDomains"


def _env(name: str, *alt: str, default: str | None = None) -> str | None:
    for key in (name, *alt):
        val = os.environ.get(key)
        if val is not None and val != "":
            return val
    return default


def get_token(base_url: str, user: str, password: str, verify: bool) -> str:
    url = f"{base_url.rstrip('/')}/realms/master/protocol/openid-connect/token"
    r = requests.post(
        url,
        data={
            "grant_type": "password",
            "client_id": "admin-cli",
            "username": user,
            "password": password,
        },
        verify=verify,
        timeout=60,
    )
    r.raise_for_status()
    return r.json()["access_token"]


def list_components(base_url: str, realm: str, token: str, verify: bool) -> list[dict[str, Any]]:
    url = f"{base_url.rstrip('/')}/admin/realms/{realm}/components"
    r = requests.get(
        url,
        headers={"Authorization": f"Bearer {token}"},
        params={"type": USER_STORAGE},
        verify=verify,
        timeout=60,
    )
    r.raise_for_status()
    return r.json()


def put_component(
    base_url: str, realm: str, token: str, component: dict[str, Any], verify: bool
) -> None:
    cid = component["id"]
    url = f"{base_url.rstrip('/')}/admin/realms/{realm}/components/{cid}"
    r = requests.put(
        url,
        headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"},
        data=json.dumps(component),
        verify=verify,
        timeout=60,
    )
    if r.status_code >= 400:
        raise RuntimeError(f"PUT {cid} failed: {r.status_code} {r.text[:500]}")


def cfg_get(comp: dict[str, Any], key: str) -> str | None:
    cfg = comp.get("config") or {}
    vals = cfg.get(key)
    if not vals:
        return None
    return vals[0] if isinstance(vals, list) else str(vals)


def cfg_set(comp: dict[str, Any], key: str, value: str) -> None:
    cfg = comp.setdefault("config", {})
    cfg[key] = [value]


def load_domain_map(path: Path) -> dict[str, str]:
    raw = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(raw, dict):
        raise SystemExit(f"--domains-json must be a JSON object, got {type(raw).__name__}")
    out: dict[str, str] = {}
    for key, value in raw.items():
        name = str(key)
        if value is None:
            out[name] = ""
        elif isinstance(value, list):
            out[name] = ",".join(str(v).strip() for v in value if str(v).strip())
        else:
            out[name] = str(value).strip()
    return out


def plan_realm(
    realm: str,
    components: list[dict[str, Any]],
    domain_map: dict[str, str],
    only: set[str] | None,
    skip_domains: bool,
) -> list[dict[str, Any]]:
    planned: list[dict[str, Any]] = []
    for comp in components:
        name = comp.get("name") or ""
        provider_id = comp.get("providerId")
        if only is not None and name not in only:
            continue
        if provider_id not in KNOWN_PROVIDERS:
            continue

        domains = None if skip_domains else domain_map.get(name)
        current_domains = cfg_get(comp, LOGIN_DOMAINS_KEY)
        need_provider = provider_id != TARGET_PROVIDER
        need_domains = (
            not skip_domains
            and domains is not None
            and domains != ""
            and current_domains != domains
        )
        if not need_provider and not need_domains:
            print(f"OK  [{realm}] {name}: already {TARGET_PROVIDER}, loginDomains={current_domains!r}")
            continue

        if not skip_domains and name not in domain_map:
            print(
                f"WARN [{realm}] {name}: not in domains JSON — provider switch only, "
                f"loginDomains unchanged ({current_domains!r})"
            )

        planned.append(
            {
                "realm": realm,
                "id": comp["id"],
                "name": name,
                "from_provider": provider_id,
                "to_provider": TARGET_PROVIDER,
                "loginDomains": domains if need_domains else current_domains,
                "set_domains": need_domains,
                "set_provider": need_provider,
                "component": comp,
            }
        )
    return planned


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "realms",
        nargs="+",
        metavar="REALM",
        help="One or more realm names to update",
    )
    parser.add_argument("--yes", action="store_true", help="Apply changes (default: dry-run)")
    parser.add_argument(
        "--only",
        help="Comma-separated federation names (default: all ldap / ldap-resilient)",
    )
    parser.add_argument(
        "--domains-json",
        type=Path,
        help='JSON map: {"federationName": "dom1,dom2"}',
    )
    parser.add_argument(
        "--skip-domains",
        action="store_true",
        help="Only switch providerId; do not set loginDomains",
    )
    args = parser.parse_args()

    if not args.skip_domains and not args.domains_json:
        parser.error("--domains-json is required (or pass --skip-domains)")

    domain_map: dict[str, str] = {}
    if not args.skip_domains:
        assert args.domains_json is not None
        if not args.domains_json.is_file():
            raise SystemExit(f"domains JSON not found: {args.domains_json}")
        domain_map = load_domain_map(args.domains_json)

    base_url = _env("KEYCLOAK_URL", "TARGET_KEYCLOAK_URL", default="http://localhost:8080")
    assert base_url is not None
    admin_user = _env("KEYCLOAK_ADMIN_USER", default="admin") or "admin"
    password = _env("KEYCLOAK_ADMIN_PASSWORD", "KC_PASS", "KK_PASSWORD")
    if not password:
        password = getpass("Keycloak admin password: ")
    verify = os.environ.get("VERIFY_SSL", "").strip() in ("1", "true", "yes")

    only: set[str] | None = None
    if args.only:
        only = {n.strip() for n in args.only.split(",") if n.strip()}

    token = get_token(base_url, admin_user, password, verify)

    planned: list[dict[str, Any]] = []
    for realm in args.realms:
        components = list_components(base_url, realm, token, verify)
        planned.extend(plan_realm(realm, components, domain_map, only, args.skip_domains))

    if not planned:
        print("Nothing to do.")
        return 0

    print(
        f"Realms={','.join(args.realms)}  mode={'APPLY' if args.yes else 'DRY-RUN'}  "
        f"changes={len(planned)}  domains_json={args.domains_json or '-'}"
    )
    for item in planned:
        print(
            f"  - [{item['realm']}] {item['name']}: provider {item['from_provider']} -> {item['to_provider']}"
            + (f", loginDomains={item['loginDomains']!r}" if item["set_domains"] else "")
        )

    if not args.yes:
        print("Dry-run only. Re-run with --yes to apply.")
        return 0

    for item in planned:
        comp = item["component"]
        if item["set_provider"]:
            comp["providerId"] = TARGET_PROVIDER
        if item["set_domains"] and item["loginDomains"]:
            cfg_set(comp, LOGIN_DOMAINS_KEY, item["loginDomains"])
        payload = {
            "id": comp["id"],
            "name": comp["name"],
            "providerId": comp["providerId"],
            "providerType": comp.get("providerType", USER_STORAGE),
            "parentId": comp.get("parentId"),
            "config": comp.get("config") or {},
        }
        put_component(base_url, item["realm"], token, payload, verify)
        print(f"UPDATED [{item['realm']}] {item['name']} ({item['id']})")

    print("Done.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

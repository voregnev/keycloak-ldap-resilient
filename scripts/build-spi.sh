#!/usr/bin/env bash
# Build SPI JAR (Docker + Maven).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
IMAGE="${IMAGE:-keycloak-ldap-resilient-build}"
CID="${CID:-keycloak-ldap-resilient-out}"

mkdir -p "$ROOT/target"
docker build -f "$ROOT/Dockerfile.build" -t "$IMAGE" "$ROOT"
docker rm -f "$CID" >/dev/null 2>&1 || true
docker create --name "$CID" "$IMAGE" >/dev/null
docker cp "${CID}:/out/." "$ROOT/target/"
docker rm -f "$CID" >/dev/null
ls -la "$ROOT/target/keycloak-ldap-resilient-"*.jar

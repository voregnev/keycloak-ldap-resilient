# Build ldap-resilient-admin theme JAR.
# Build context: this repository root. Requires .build/keycloak-js (prepared by scripts/build-admin-theme.sh).
FROM node:20-bookworm AS build

RUN corepack enable \
 && apt-get update -qq \
 && apt-get install -y -qq zip \
 && rm -rf /var/lib/apt/lists/*

WORKDIR /src/js
COPY .build/keycloak-js/ ./

RUN pnpm install --frozen-lockfile --ignore-scripts \
 && pnpm --filter @keycloak/keycloak-ui-shared build \
 && pnpm --filter @keycloak/keycloak-admin-client build \
 && pnpm --filter @keycloak/keycloak-admin-ui build

WORKDIR /pack
COPY admin-theme/maven-resources ./maven-resources
COPY admin-theme/package-theme.sh ./package-theme.sh
RUN chmod +x package-theme.sh \
 && mkdir -p /out \
 && ./package-theme.sh \
      /src/js/apps/admin-ui/target/classes/theme/keycloak.v2/admin \
      /src/js/apps/admin-ui/maven-resources/theme/keycloak.v2/admin/messages \
      /out

FROM alpine:3.20 AS export
COPY --from=build /out/ /out/
CMD ["true"]

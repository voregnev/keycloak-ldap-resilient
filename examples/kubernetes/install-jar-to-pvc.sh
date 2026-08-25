#!/usr/bin/env bash
# Example: copy provider JAR(s) onto a Kubernetes PVC and restart Keycloak.
#
#   JAR_PATH=./target/keycloak-ldap-resilient-1.0.0.jar \\
#   NS=keycloak STATEFULSET=my-keycloak PROVIDERS_PVC=my-providers-pvc \\
#   ./examples/kubernetes/install-jar-to-pvc.sh
set -euo pipefail

NS="${NS:?namespace}"
STATEFULSET="${STATEFULSET:?statefulset name}"
PVC="${PROVIDERS_PVC:?providers PVC name}"
JAR_SRC="${JAR_PATH:?path to JAR}"
JAR_NAME="$(basename "$JAR_SRC")"
SEED_POD="${SEED_POD:-keycloak-providers-jar-seed}"

if [[ ! -f "$JAR_SRC" ]]; then
  echo "ERROR: JAR not found: $JAR_SRC" >&2
  exit 1
fi

kubectl get pvc "$PVC" -n "$NS" >/dev/null

kubectl delete pod "$SEED_POD" -n "$NS" --ignore-not-found --wait=true 2>/dev/null || true
kubectl run "$SEED_POD" -n "$NS" --restart=Never \
  --image=busybox:1.36 \
  --overrides="$(cat <<EOF
{
  "spec": {
    "containers": [{
      "name": "seed",
      "image": "busybox:1.36",
      "command": ["sleep", "3600"],
      "volumeMounts": [{"name": "providers", "mountPath": "/providers"}]
    }],
    "volumes": [{
      "name": "providers",
      "persistentVolumeClaim": {"claimName": "${PVC}"}
    }]
  }
}
EOF
)"
kubectl wait -n "$NS" --for=condition=Ready "pod/${SEED_POD}" --timeout=120s
kubectl cp "$JAR_SRC" "${NS}/${SEED_POD}:/providers/${JAR_NAME}"
kubectl delete pod "$SEED_POD" -n "$NS" --wait=true

kubectl rollout restart "statefulset/${STATEFULSET}" -n "$NS"
kubectl rollout status "statefulset/${STATEFULSET}" -n "$NS" --timeout=300s
echo "Installed ${JAR_NAME} → ${PVC}, restarted ${STATEFULSET}"

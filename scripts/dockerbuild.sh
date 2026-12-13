#!/usr/bin/env sh
# Build the Android build-environment Docker image.
set -eu

REPO_ROOT=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
IMAGE="openeksin-build:latest"

command -v docker >/dev/null 2>&1 || { echo "docker not found" >&2; exit 1; }

echo "==> Building Docker image: $IMAGE"
docker build -t "$IMAGE" -f "$REPO_ROOT/docker/Dockerfile" "$REPO_ROOT/docker"
echo "==> Done: $IMAGE"

# Drop BuildKit build-cache records not used for 7 days (168h). Layers of
# existing images are kept. Set DOCKER_PRUNE_BUILD_CACHE=0 to skip.
if [ "${DOCKER_PRUNE_BUILD_CACHE:-1}" != 0 ]; then
  docker builder prune -f --filter until=168h >/dev/null || true
fi

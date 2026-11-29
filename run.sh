#!/usr/bin/env bash
# ============================================================
# HolzynActor clone-and-run launcher (macOS / Linux)
# - Uses <repo>/data (local H2 database, auto-created) and <repo>/uploads
# - Requires JDK 21; uses a prebuilt jar from backend/actor-app/target if present
# ============================================================
set -e
ROOT="$(cd "$(dirname "$0")" && pwd)"
export HOLOZYN_ACTOR_DATA_DIR="$ROOT/data"
export HOLOZYN_ACTOR_UPLOAD_DIR="$ROOT/uploads"
# 服务端口（长期固定 18080；已有环境变量则以环境变量为准）
export HOLOZYN_ACTOR_SERVER_PORT="${HOLOZYN_ACTOR_SERVER_PORT:-18080}"
JAR="$ROOT/backend/actor-app/target/holzyn-actor-1.1.4-beta.1.jar"

if [ ! -f "$JAR" ]; then
  echo "[run] jar not found - building first (needs JDK21 + Maven + Node) ..."
  bash "$ROOT/build.sh"
fi

echo "[run] data dir: $HOLOZYN_ACTOR_DATA_DIR"
echo "[run] url     : http://localhost:$HOLOZYN_ACTOR_SERVER_PORT"
exec java -jar "$JAR" "$@"

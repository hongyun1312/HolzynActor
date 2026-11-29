#!/usr/bin/env bash
# ============================================================
# HolzynActor full build (macOS / Linux): frontend -> static -> jar
# Requires: JDK 21 + Maven + Node.js (npm)
# ============================================================
set -e
ROOT="$(cd "$(dirname "$0")" && pwd)"

# frontend build
echo "[build] npm run build ..."
( cd "$ROOT/frontend" && npm run build )

# debug-frontend build (2026-08-20 调试可视化前端)
echo "[build] debug-frontend npm run build ..."
( cd "$ROOT/debug-frontend" && npm run build )

# sync dist -> actor-app static
echo "[build] sync dist -> backend/actor-app/src/main/resources/static ..."
rm -rf "$ROOT/backend/actor-app/src/main/resources/static/assets"
mkdir -p "$ROOT/backend/actor-app/src/main/resources/static"
cp -R "$ROOT/frontend/dist/." "$ROOT/backend/actor-app/src/main/resources/static/"

# sync debug dist -> actor-app static/debug (clear old)
echo "[build] sync debug dist -> backend/actor-app/src/main/resources/static/debug ..."
rm -rf "$ROOT/backend/actor-app/src/main/resources/static/debug"
mkdir -p "$ROOT/backend/actor-app/src/main/resources/static/debug"
cp -R "$ROOT/debug-frontend/dist/." "$ROOT/backend/actor-app/src/main/resources/static/debug/"

# backend package
echo "[build] mvn clean package ..."
( cd "$ROOT/backend" && mvn -q -Dmaven.test.skip=true clean package )

echo "[build] OK: backend/actor-app/target/holzyn-actor-1.1.4-beta.1.jar"

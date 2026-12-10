#!/usr/bin/env bash
set -euo pipefail

echo "Starting Women's SafeRoute infrastructure (PostgreSQL/PostGIS & Redis)..."
docker compose up -d postgres redis

echo "Waiting for services to become healthy..."
docker compose ps

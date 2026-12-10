# Deployment Guide

## Local / Pilot Containerized Deployment

1. Configure `.env` from `.env.example` with strong, non-default database passwords and secrets.
2. Start all services with Docker Compose:
   ```bash
   docker compose up -d --build
   ```
3. Verify health:
   - Backend: `curl http://localhost:8080/api/v1/health`
   - Web: `http://localhost:5173`
4. Stop all services:
   ```bash
   docker compose down
   ```

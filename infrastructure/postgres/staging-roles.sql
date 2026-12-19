-- Least-privilege runtime role setup for staging/production PostgreSQL.
-- Run as DB superuser/owner during staging bootstrap (outside Flyway V1-V5).
-- Replace placeholder passwords via environment/secret injection before execution.

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'saferoute_app') THEN
        CREATE ROLE saferoute_app LOGIN PASSWORD 'CHANGE_ME_AT_DEPLOY_TIME';
    END IF;
END
$$;

GRANT CONNECT ON DATABASE saferoute TO saferoute_app;
GRANT USAGE ON SCHEMA public TO saferoute_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO saferoute_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO saferoute_app;

ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO saferoute_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO saferoute_app;

-- Phase 4B: Local OSM PBF Safety Import Tracking, Canonical Source IDs & Exact Coordinates

ALTER TABLE safety_factor_observations
    ADD COLUMN IF NOT EXISTS source_osm_id VARCHAR(64),
    ADD COLUMN IF NOT EXISTS dataset_name VARCHAR(120),
    ADD COLUMN IF NOT EXISTS latitude DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION;

CREATE UNIQUE INDEX IF NOT EXISTS uq_safety_obs_provenance_source_osm_id
    ON safety_factor_observations (provenance, source_osm_id)
    WHERE source_osm_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS safety_import_runs (
    id UUID PRIMARY KEY,
    initiated_by_user_id UUID NOT NULL,
    dataset_name VARCHAR(120) NOT NULL,
    import_mode VARCHAR(24) NOT NULL,
    bbox_south DOUBLE PRECISION,
    bbox_west DOUBLE PRECISION,
    bbox_north DOUBLE PRECISION,
    bbox_east DOUBLE PRECISION,
    status VARCHAR(24) NOT NULL,
    total_blocks_scanned INTEGER NOT NULL DEFAULT 0,
    last_processed_block INTEGER NOT NULL DEFAULT 0,
    features_extracted INTEGER NOT NULL DEFAULT 0,
    observations_inserted INTEGER NOT NULL DEFAULT 0,
    duplicates_skipped INTEGER NOT NULL DEFAULT 0,
    batches_committed INTEGER NOT NULL DEFAULT 0,
    error_message VARCHAR(500),
    started_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_safety_import_runs_started
    ON safety_import_runs (started_at DESC);

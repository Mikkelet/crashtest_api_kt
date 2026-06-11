CREATE TABLE IF NOT EXISTS projects (
    id          TEXT PRIMARY KEY,
    name        TEXT NOT NULL,
    description TEXT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO projects (id, name, description)
VALUES ('default', 'Default', 'APIs migrated from before projects existed.')
ON CONFLICT (id) DO NOTHING;

ALTER TABLE apis
    ADD COLUMN IF NOT EXISTS project_id TEXT REFERENCES projects(id) ON DELETE RESTRICT;

UPDATE apis SET project_id = 'default' WHERE project_id IS NULL;

ALTER TABLE apis
    ALTER COLUMN project_id SET NOT NULL;

CREATE INDEX IF NOT EXISTS apis_project_id_idx ON apis (project_id);

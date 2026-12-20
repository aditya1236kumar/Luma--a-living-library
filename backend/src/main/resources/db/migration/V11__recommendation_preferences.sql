ALTER TABLE users ADD COLUMN use_reading_history boolean NOT NULL DEFAULT true;

CREATE TABLE recommendation_choices (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    kind varchar(8) NOT NULL CHECK (kind IN ('GENRE','AUTHOR','DISMISS')),
    value varchar(400) NOT NULL CHECK (btrim(value) <> '' AND value !~ '[[:cntrl:]]'),
    CHECK (kind = 'DISMISS' OR length(value) <= 100)
);
CREATE UNIQUE INDEX recommendation_choice_key ON recommendation_choices(user_id, kind, lower(value));
CREATE TRIGGER audit_update BEFORE UPDATE ON recommendation_choices
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();

-- Pre-ingestion metadata has no stored object managed by this pipeline.
ALTER TABLE documents
    DROP CONSTRAINT documents_status_check,
    ADD COLUMN format varchar(3) CHECK (format IN ('PDF','TXT')),
    ADD COLUMN checksum varchar(64) CHECK (checksum ~ '^[0-9a-f]{64}$'),
    ADD COLUMN folder varchar(80) NOT NULL DEFAULT '',
    ADD COLUMN page_count integer CHECK (page_count > 0),
    ADD COLUMN failure_code varchar(32),
    ADD COLUMN attempts integer NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    ADD COLUMN available_at timestamptz NOT NULL DEFAULT now(),
    ADD COLUMN lease uuid,
    ADD CONSTRAINT documents_status_check CHECK
        (status IN ('UPLOADING','PENDING','PROCESSING','READY','FAILED','OCR_REQUIRED')),
    ADD CONSTRAINT documents_managed CHECK ((format IS NULL) = (checksum IS NULL)),
    ADD CONSTRAINT documents_owner_checksum UNIQUE (user_id, checksum);

CREATE INDEX documents_work ON documents (available_at, created_at)
    WHERE format IS NOT NULL AND status IN ('UPLOADING','PENDING','PROCESSING');

-- Independent of the owner and document lifetimes. A rolled-back delete queues nothing.
CREATE TABLE document_file_deletions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    storage_key varchar(512) NOT NULL UNIQUE,
    available_at timestamptz NOT NULL DEFAULT now(),
    attempts integer NOT NULL DEFAULT 0
);
CREATE TRIGGER audit_update BEFORE UPDATE ON document_file_deletions
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX document_deletions_due ON document_file_deletions (available_at);

CREATE FUNCTION queue_document_file() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.format IS NOT NULL THEN
        INSERT INTO document_file_deletions(storage_key) VALUES (OLD.storage_key)
            ON CONFLICT DO NOTHING;
    END IF;
    RETURN OLD;
END;
$$;
CREATE TRIGGER remove_document_file AFTER DELETE ON documents
    FOR EACH ROW EXECUTE FUNCTION queue_document_file();

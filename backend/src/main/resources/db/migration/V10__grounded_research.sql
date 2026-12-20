CREATE TABLE research_jobs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    document_id uuid NOT NULL REFERENCES documents ON DELETE CASCADE,
    model_id uuid NOT NULL REFERENCES embedding_models ON DELETE CASCADE,
    state varchar(16) NOT NULL DEFAULT 'QUEUED' CHECK (state IN ('QUEUED','INDEXING','INDEXED','FAILED','LIMITED')),
    attempts integer NOT NULL DEFAULT 0,
    available_at timestamptz NOT NULL DEFAULT now(),
    lease uuid,
    UNIQUE (document_id, model_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON research_jobs
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX jobs_due ON research_jobs (model_id,available_at) WHERE state IN ('QUEUED','INDEXING','LIMITED');

CREATE TABLE research_usage (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    operation varchar(16) NOT NULL CHECK (operation IN ('INDEX','ASK')),
    model_key text NOT NULL,
    units integer NOT NULL CHECK (units>0),
    elapsed_ms bigint,
    input_tokens integer,
    output_tokens integer,
    outcome varchar(20) NOT NULL DEFAULT 'STARTED'
);
CREATE TRIGGER audit_update BEFORE UPDATE ON research_usage
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX usage_today ON research_usage(user_id,operation,created_at);

ALTER TABLE chat_messages
    ADD COLUMN task varchar(16),
    ADD COLUMN outcome varchar(20),
    ADD COLUMN model_name text,
    ADD COLUMN retrieval_ms bigint,
    ADD COLUMN elapsed_ms bigint,
    ADD COLUMN input_tokens integer,
    ADD COLUMN output_tokens integer;

CREATE TABLE chat_citations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    message_id uuid NOT NULL REFERENCES chat_messages ON DELETE CASCADE,
    chunk_id uuid NOT NULL REFERENCES document_chunks ON DELETE CASCADE,
    reference integer NOT NULL CHECK(reference > 0),
    excerpt_length integer NOT NULL CHECK(excerpt_length > 0),
    similarity double precision NOT NULL,
    UNIQUE (message_id, reference),
    UNIQUE (message_id, chunk_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON chat_citations
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX chat_citation_chunk ON chat_citations(chunk_id);
CREATE INDEX recent_conversations ON chat_conversations(user_id,updated_at DESC,id);

-- Answers can include private text. Do not retain a transcript after any source is removed.
CREATE FUNCTION forget_document_chats() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    DELETE FROM chat_conversations WHERE user_id=OLD.user_id AND id IN
        (SELECT conversation_id FROM conversation_documents WHERE document_id=OLD.id);
    RETURN OLD;
END;
$$;
CREATE TRIGGER forget_chats BEFORE DELETE ON documents
    FOR EACH ROW EXECUTE FUNCTION forget_document_chats();

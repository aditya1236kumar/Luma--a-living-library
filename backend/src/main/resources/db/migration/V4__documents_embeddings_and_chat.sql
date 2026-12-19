CREATE TABLE documents (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    display_name varchar(255) NOT NULL CHECK (btrim(display_name) <> ''),
    storage_key varchar(512) NOT NULL UNIQUE CHECK (btrim(storage_key) <> ''),
    size_bytes bigint NOT NULL CHECK (size_bytes > 0),
    rights_basis varchar(32) NOT NULL CHECK (rights_basis IN ('OWNED', 'LICENSED', 'PUBLIC_DOMAIN')),
    status varchar(20) NOT NULL CHECK (status IN ('PENDING', 'PROCESSING', 'READY', 'FAILED')),
    UNIQUE (id, user_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON documents
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX documents_recent ON documents (user_id, created_at DESC, id);

CREATE TABLE document_chunks (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    document_id uuid NOT NULL REFERENCES documents ON DELETE CASCADE,
    ordinal integer NOT NULL CHECK (ordinal >= 0),
    page_start integer NOT NULL CHECK (page_start > 0),
    page_end integer NOT NULL CHECK (page_end >= page_start),
    content text NOT NULL CHECK (btrim(content) <> '' AND length(content) <= 16000),
    UNIQUE (document_id, ordinal)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON document_chunks
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();

CREATE TABLE embedding_models (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    model_key varchar(200) NOT NULL UNIQUE CHECK (btrim(model_key) <> ''),
    dimensions integer NOT NULL CHECK (dimensions BETWEEN 1 AND 16000),
    UNIQUE (id, dimensions)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON embedding_models
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();

-- The generated dimension cannot be supplied or falsified by a writer.
CREATE TABLE chunk_embeddings (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    chunk_id uuid NOT NULL REFERENCES document_chunks ON DELETE CASCADE,
    model_id uuid NOT NULL,
    embedding vector NOT NULL,
    dimensions integer GENERATED ALWAYS AS (vector_dims(embedding)) STORED NOT NULL,
    CONSTRAINT embedding_model_shape FOREIGN KEY (model_id, dimensions)
        REFERENCES embedding_models (id, dimensions),
    UNIQUE (chunk_id, model_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON chunk_embeddings
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX chunk_embeddings_model ON chunk_embeddings (model_id, dimensions);

CREATE TABLE chat_conversations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    title varchar(200) NOT NULL CHECK (btrim(title) <> ''),
    UNIQUE (id, user_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON chat_conversations
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX conversations_recent ON chat_conversations (user_id, created_at DESC, id);

CREATE TABLE chat_messages (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    conversation_id uuid NOT NULL REFERENCES chat_conversations ON DELETE CASCADE,
    ordinal integer NOT NULL CHECK (ordinal >= 0),
    speaker varchar(20) NOT NULL CHECK (speaker IN ('USER', 'ASSISTANT')),
    content text NOT NULL CHECK (btrim(content) <> '' AND length(content) <= 32000),
    UNIQUE (conversation_id, ordinal)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON chat_messages
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();

-- Both references must resolve to the same owner.
CREATE TABLE conversation_documents (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    conversation_id uuid NOT NULL,
    document_id uuid NOT NULL,
    user_id uuid NOT NULL,
    FOREIGN KEY (conversation_id, user_id) REFERENCES chat_conversations (id, user_id) ON DELETE CASCADE,
    FOREIGN KEY (document_id, user_id) REFERENCES documents (id, user_id) ON DELETE CASCADE,
    UNIQUE (conversation_id, document_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON conversation_documents
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX conversation_documents_document ON conversation_documents (document_id, user_id);

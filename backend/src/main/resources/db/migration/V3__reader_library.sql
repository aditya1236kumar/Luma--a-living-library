-- Custom collections are independent of the reader's unique progress record.
CREATE TABLE bookshelves (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    name varchar(100) NOT NULL CHECK (btrim(name) <> '')
);
CREATE TRIGGER audit_update BEFORE UPDATE ON bookshelves
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE UNIQUE INDEX bookshelves_owner_name ON bookshelves (user_id, lower(btrim(name)));

CREATE TABLE bookshelf_items (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    bookshelf_id uuid NOT NULL REFERENCES bookshelves ON DELETE CASCADE,
    book_id uuid NOT NULL REFERENCES books,
    UNIQUE (bookshelf_id, book_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON bookshelf_items
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX bookshelf_items_recent ON bookshelf_items (bookshelf_id, created_at DESC, id);
CREATE INDEX bookshelf_items_book ON bookshelf_items (book_id);

CREATE TABLE reading_progress (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    book_id uuid NOT NULL REFERENCES books,
    status varchar(20) NOT NULL,
    percent integer NOT NULL,
    UNIQUE (user_id, book_id),
    CONSTRAINT progress_matches_status CHECK (
        (status = 'TO_READ' AND percent = 0) OR
        (status = 'READING' AND percent BETWEEN 0 AND 99) OR
        (status = 'FINISHED' AND percent = 100)
    )
);
CREATE TRIGGER audit_update BEFORE UPDATE ON reading_progress
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX reading_progress_shelf ON reading_progress (user_id, status, updated_at DESC, id);
CREATE INDEX reading_progress_book ON reading_progress (book_id);

CREATE TABLE reading_sessions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    progress_id uuid NOT NULL REFERENCES reading_progress ON DELETE CASCADE,
    started_at timestamptz NOT NULL,
    ended_at timestamptz NOT NULL,
    CHECK (ended_at > started_at),
    UNIQUE (progress_id, started_at)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON reading_sessions
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();

CREATE TABLE reviews (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    book_id uuid NOT NULL REFERENCES books,
    body text NOT NULL CHECK (btrim(body) <> '' AND length(body) <= 10000),
    UNIQUE (user_id, book_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON reviews
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX reviews_recent ON reviews (book_id, created_at DESC, id);

CREATE TABLE ratings (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    book_id uuid NOT NULL REFERENCES books,
    stars integer NOT NULL CHECK (stars BETWEEN 1 AND 5),
    UNIQUE (user_id, book_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON ratings
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX ratings_book ON ratings (book_id);

CREATE TABLE bookmarks (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    edition_id uuid NOT NULL REFERENCES book_editions,
    page_number integer NOT NULL CHECK (page_number > 0),
    UNIQUE (user_id, edition_id, page_number)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON bookmarks
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX bookmarks_edition ON bookmarks (edition_id);

CREATE TABLE notes (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    book_id uuid NOT NULL REFERENCES books,
    body text NOT NULL CHECK (btrim(body) <> '' AND length(body) <= 10000)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON notes
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX notes_recent ON notes (user_id, book_id, updated_at DESC, id);
CREATE INDEX notes_book ON notes (book_id);

CREATE TABLE reading_goals (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    goal_year integer NOT NULL CHECK (goal_year BETWEEN 1 AND 9999),
    target_books integer NOT NULL CHECK (target_books > 0),
    UNIQUE (user_id, goal_year)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON reading_goals
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();

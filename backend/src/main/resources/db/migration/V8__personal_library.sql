ALTER TABLE users ADD COLUMN library_view varchar(4) NOT NULL DEFAULT 'GRID'
    CHECK (library_view IN ('GRID', 'LIST'));

ALTER TABLE reading_progress
    DROP CONSTRAINT progress_matches_status,
    ADD COLUMN favorite boolean NOT NULL DEFAULT false,
    ADD COLUMN started_on date,
    ADD COLUMN completed_on date,
    ADD COLUMN current_page integer,
    ADD COLUMN total_pages integer,
    ADD CONSTRAINT progress_matches_status CHECK (
        (status = 'TO_READ' AND percent = 0) OR
        (status IN ('READING','ON_HOLD','DROPPED') AND percent BETWEEN 0 AND 99) OR
        (status = 'FINISHED' AND percent = 100)
    ),
    ADD CONSTRAINT progress_dates CHECK (
        (started_on IS NULL OR status <> 'TO_READ') AND
        (completed_on IS NULL OR (status = 'FINISHED' AND
            (started_on IS NULL OR completed_on >= started_on)))
    ),
    ADD CONSTRAINT progress_pages CHECK (
        (current_page IS NULL AND total_pages IS NULL) OR
        (current_page IS NOT NULL AND total_pages IS NOT NULL AND total_pages > 0
            AND current_page BETWEEN 0 AND total_pages
            AND (status <> 'TO_READ' OR current_page = 0)
            AND percent = current_page::bigint * 100 / NULLIF(total_pages, 0))
    );

CREATE TABLE reading_tags (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    progress_id uuid NOT NULL REFERENCES reading_progress ON DELETE CASCADE,
    label varchar(40) NOT NULL CHECK (btrim(label) <> '' AND position(',' in label) = 0)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON reading_tags
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE UNIQUE INDEX reading_tag_name ON reading_tags (progress_id, lower(btrim(label)));

-- Preserve existing edition-specific marks. A work may have no known ISBN.
ALTER TABLE bookmarks
    ALTER COLUMN edition_id DROP NOT NULL,
    ADD COLUMN book_id uuid REFERENCES books,
    ADD CONSTRAINT bookmark_target CHECK (num_nonnulls(edition_id, book_id) = 1),
    ADD CONSTRAINT bookmark_work_page UNIQUE (user_id, book_id, page_number);
CREATE INDEX bookmarks_book ON bookmarks (book_id);
CREATE INDEX reading_progress_owner_id ON reading_progress (user_id, id);

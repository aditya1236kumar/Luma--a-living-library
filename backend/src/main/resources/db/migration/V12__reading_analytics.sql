-- A page position is not a count of pages read. Existing sessions remain unknown.
ALTER TABLE reading_sessions ADD COLUMN pages_read integer CHECK (pages_read > 0);
ALTER TABLE users
    ADD COLUMN daily_minutes integer CHECK (daily_minutes BETWEEN 1 AND 1440),
    ADD COLUMN monthly_pages integer CHECK (monthly_pages > 0);

-- Complete the existing V6 collection using the bundled bibliographic metadata.
-- Match an author only through these known editions, never by a global name lookup.
DO $$
DECLARE
    item record;
    work uuid;
    credit uuid;
    known_authors jsonb := '{}'::jsonb;
BEGIN
    FOR item IN SELECT * FROM (VALUES
        ('9780525559474', 'Matt Haig', 'Fantasy'),
        ('9780375704024', 'Haruki Murakami', 'Fiction'),
        ('9781400031702', 'Donna Tartt', 'Fiction'),
        ('9780307278449', 'Toni Morrison', 'Fiction'),
        ('9780441172719', 'Frank Herbert', 'Science fiction'),
        ('9780593652886', 'Rick Rubin', 'Nonfiction'),
        ('9780399590504', 'Tara Westover', 'Memoir'),
        ('9780307744432', 'Erin Morgenstern', 'Fantasy'),
        ('9780142004234', 'John Steinbeck', 'Classics'),
        ('9780593311295', 'Kazuo Ishiguro', 'Science fiction'),
        ('9780812968255', 'Marcus Aurelius', 'Philosophy'),
        ('9780812988406', 'Paul Kalanithi', 'Memoir'),
        ('9780143110439', 'Amor Towles', 'Fiction'),
        ('9780441478125', 'Ursula K. Le Guin', 'Science fiction'),
        ('9780679775430', 'Haruki Murakami', 'Fiction'),
        ('9780141439471', 'Mary Shelley', 'Classics'),
        ('9780525536291', 'Brit Bennett', 'Fiction'),
        ('9780553380163', 'Stephen Hawking', 'Nonfiction'),
        ('9780525555216', 'John Green', 'Nonfiction'),
        ('9780142437186', 'Hermann Hesse', 'Classics')
    ) AS catalog(isbn, author, genre)
    LOOP
        SELECT book_id INTO work FROM book_editions WHERE isbn=item.isbn;
        IF work IS NULL THEN CONTINUE; END IF;
        IF NOT EXISTS (SELECT FROM book_authors WHERE book_id=work) THEN
            credit := (known_authors->>item.author)::uuid;
            IF credit IS NULL THEN
                credit := CASE item.isbn
                    WHEN '9780441172719' THEN '00000000-0000-4000-8000-000000000004'::uuid
                    WHEN '9780441478125' THEN '00000000-0000-4000-8000-000000000005'::uuid
                    ELSE gen_random_uuid() END;
                INSERT INTO authors(id,name) VALUES (credit,item.author) ON CONFLICT (id) DO NOTHING;
                known_authors := known_authors || jsonb_build_object(item.author,credit);
            END IF;
            INSERT INTO book_authors(book_id,author_id,credit_order) VALUES (work,credit,1);
        END IF;
        INSERT INTO categories(name) VALUES (item.genre) ON CONFLICT DO NOTHING;
        INSERT INTO book_categories(book_id,category_id)
        SELECT work,id FROM categories WHERE lower(btrim(name))=lower(item.genre)
        ON CONFLICT DO NOTHING;
    END LOOP;
END $$;

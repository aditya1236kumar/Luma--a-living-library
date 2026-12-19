-- Bibliographic metadata for the bundled collection. Reuse the two original
-- development work IDs so an existing reader's progress stays attached.
WITH catalog (id, isbn, title, publication_year) AS (
    VALUES
        (gen_random_uuid(), '9780525559474', 'The Midnight Library', 2020),
        (gen_random_uuid(), '9780375704024', 'Norwegian Wood', 1987),
        (gen_random_uuid(), '9781400031702', 'The Secret History', 1992),
        (gen_random_uuid(), '9780307278449', 'The Bluest Eye', 1970),
        ('00000000-0000-4000-8000-000000000002'::uuid, '9780441172719', 'Dune', 1965),
        (gen_random_uuid(), '9780593652886', 'The Creative Act', 2023),
        (gen_random_uuid(), '9780399590504', 'Educated', 2018),
        (gen_random_uuid(), '9780307744432', 'The Night Circus', 2011),
        (gen_random_uuid(), '9780142004234', 'East of Eden', 1952),
        (gen_random_uuid(), '9780593311295', 'Klara and the Sun', 2021),
        (gen_random_uuid(), '9780812968255', 'Meditations', NULL),
        (gen_random_uuid(), '9780812988406', 'When Breath Becomes Air', 2016),
        (gen_random_uuid(), '9780143110439', 'A Gentleman in Moscow', 2016),
        ('00000000-0000-4000-8000-000000000003'::uuid, '9780441478125', 'The Left Hand of Darkness', 1969),
        (gen_random_uuid(), '9780679775430', 'The Wind-Up Bird Chronicle', 1994),
        (gen_random_uuid(), '9780141439471', 'Frankenstein', 1818),
        (gen_random_uuid(), '9780525536291', 'The Vanishing Half', 2020),
        (gen_random_uuid(), '9780553380163', 'A Brief History of Time', 1988),
        (gen_random_uuid(), '9780525555216', 'The Anthropocene Reviewed', 2021),
        (gen_random_uuid(), '9780142437186', 'Siddhartha', 1922)
), missing AS (
    SELECT c.* FROM catalog c WHERE NOT EXISTS (SELECT 1 FROM book_editions e WHERE e.isbn = c.isbn)
), added AS (
    INSERT INTO books (id, title, first_published_year)
    SELECT id, title, publication_year FROM missing
    ON CONFLICT (id) DO NOTHING
    RETURNING id
)
INSERT INTO book_editions (book_id, isbn) SELECT id, isbn FROM missing;

-- Hibernate supplies the next version for entity updates. Direct SQL writes must
-- also invalidate stale entities held by another transaction.
CREATE FUNCTION luma_audit_update() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.created_at := OLD.created_at;
    NEW.updated_at := clock_timestamp();
    NEW.version := OLD.version + 1;
    RETURN NEW;
END;
$$;

CREATE TABLE users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    email varchar(320) NOT NULL CHECK (email = btrim(email) AND position('@' in email) > 1),
    display_name varchar(100) NOT NULL CHECK (btrim(display_name) <> ''),
    password_hash varchar(255) CHECK (btrim(password_hash) <> '')
);
CREATE TRIGGER audit_update BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE UNIQUE INDEX users_email_ci ON users (lower(email));

CREATE TABLE roles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    name varchar(40) NOT NULL UNIQUE CHECK (name ~ '^[A-Z][A-Z0-9_]*$')
);
CREATE TRIGGER audit_update BEFORE UPDATE ON roles
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();

INSERT INTO roles (name) VALUES ('READER'), ('ADMIN');

CREATE TABLE user_roles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    role_id uuid NOT NULL REFERENCES roles,
    UNIQUE (user_id, role_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON user_roles
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX user_roles_role ON user_roles (role_id);

-- Books identify works. Only a particular edition can have an ISBN.
CREATE TABLE books (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    title varchar(500) NOT NULL CHECK (btrim(title) <> ''),
    first_published_year integer CHECK (first_published_year BETWEEN -9999 AND 9999 AND first_published_year <> 0),
    provider varchar(64) CHECK (btrim(provider) <> ''),
    external_id varchar(255) CHECK (btrim(external_id) <> ''),
    CHECK ((provider IS NULL) = (external_id IS NULL)),
    UNIQUE (provider, external_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON books
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX books_title ON books (lower(title), id);

CREATE TABLE book_editions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    book_id uuid NOT NULL REFERENCES books ON DELETE CASCADE,
    isbn varchar(13) NOT NULL UNIQUE CHECK (isbn ~ '^97[89][0-9]{10}$')
);
CREATE TRIGGER audit_update BEFORE UPDATE ON book_editions
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX book_editions_book ON book_editions (book_id);

CREATE TABLE authors (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    name varchar(240) NOT NULL CHECK (btrim(name) <> '')
);
CREATE TRIGGER audit_update BEFORE UPDATE ON authors
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX authors_name ON authors (lower(name), id);

CREATE TABLE book_authors (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    book_id uuid NOT NULL REFERENCES books ON DELETE CASCADE,
    author_id uuid NOT NULL REFERENCES authors,
    credit_order integer NOT NULL CHECK (credit_order > 0),
    UNIQUE (book_id, author_id),
    UNIQUE (book_id, credit_order)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON book_authors
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX book_authors_author ON book_authors (author_id, book_id);

CREATE TABLE categories (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    name varchar(100) NOT NULL CHECK (btrim(name) <> '')
);
CREATE TRIGGER audit_update BEFORE UPDATE ON categories
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE UNIQUE INDEX categories_name_ci ON categories (lower(btrim(name)));

CREATE TABLE book_categories (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0,
    book_id uuid NOT NULL REFERENCES books ON DELETE CASCADE,
    category_id uuid NOT NULL REFERENCES categories,
    UNIQUE (book_id, category_id)
);
CREATE TRIGGER audit_update BEFORE UPDATE ON book_categories
    FOR EACH ROW EXECUTE FUNCTION luma_audit_update();
CREATE INDEX book_categories_category ON book_categories (category_id, book_id);

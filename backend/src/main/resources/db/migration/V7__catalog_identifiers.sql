ALTER TABLE books ADD COLUMN cover_id integer CHECK (cover_id > 0);
-- Author names are not unique. Only coalesce identities supplied by the provider.
ALTER TABLE authors ADD COLUMN open_library_id varchar(32) UNIQUE;

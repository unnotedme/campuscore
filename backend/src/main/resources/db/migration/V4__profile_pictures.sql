-- PRF-01..03: a profile picture per account. Kept in its own table so loading a user never loads the image.
-- With campuscore.storage.type = filesystem | s3 the bytes move out and only storage_key stays here.
CREATE TABLE user_avatar (
    user_id      BIGINT       PRIMARY KEY REFERENCES app_user (id) ON DELETE CASCADE,
    content_type VARCHAR(50)  NOT NULL CHECK (content_type IN ('image/png', 'image/jpeg', 'image/webp')),
    size_bytes   INTEGER      NOT NULL CHECK (size_bytes > 0 AND size_bytes <= 2097152),
    data         BYTEA,
    storage_key  VARCHAR(255),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK ((data IS NULL) <> (storage_key IS NULL))
);

-- Initial schema only: repeated startup preserves existing profiles and metadata.
CREATE TABLE IF NOT EXISTS user_profiles (
    id UUID PRIMARY KEY,
    keycloak_subject TEXT NOT NULL,
    username TEXT,
    email TEXT,
    CONSTRAINT uk_user_profiles_keycloak_subject UNIQUE (keycloak_subject)
);

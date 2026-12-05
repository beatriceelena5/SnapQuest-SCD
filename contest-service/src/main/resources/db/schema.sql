-- Initial schema only: repeated startup preserves existing profiles and metadata.
CREATE TABLE IF NOT EXISTS user_profiles (
    id UUID PRIMARY KEY,
    keycloak_subject TEXT NOT NULL,
    username TEXT,
    email TEXT,
    CONSTRAINT uk_user_profiles_keycloak_subject UNIQUE (keycloak_subject)
);

-- Approved contest metadata; no lifecycle, voting or judging execution here.
CREATE TABLE IF NOT EXISTS contests (
    id UUID PRIMARY KEY,
    organizer_id UUID NOT NULL REFERENCES user_profiles(id),
    title VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    registration_starts_at TIMESTAMPTZ NOT NULL,
    registration_ends_at TIMESTAMPTZ NOT NULL,
    judging_starts_at TIMESTAMPTZ NOT NULL,
    judging_ends_at TIMESTAMPTZ NOT NULL,
    public_vote_limit INTEGER NOT NULL,
    allow_participant_voting BOOLEAN NOT NULL,
    CONSTRAINT ck_contests_title CHECK (title ~ '[^[:space:]]'),
    CONSTRAINT ck_contests_description CHECK (char_length(description) <= 5000 AND description ~ '[^[:space:]]'),
    CONSTRAINT ck_contests_registration CHECK (registration_starts_at < registration_ends_at),
    CONSTRAINT ck_contests_judging CHECK (judging_starts_at < judging_ends_at),
    CONSTRAINT ck_contests_vote_limit CHECK (public_vote_limit >= 1)
);

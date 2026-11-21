-- V2: people who sign in. "app_user" because "user" is a reserved word in PostgreSQL.
--
-- Every account belongs to exactly one building. Passwords are stored only as salted hashes.
-- Residents get an account too (role RESIDENT), but nothing creates one yet; that comes with the
-- maintenance-request work, which will also link a resident's account to their registry record.

CREATE TABLE app_user (
    id                  uuid        PRIMARY KEY,
    building_id         uuid        NOT NULL REFERENCES building (id),
    name                text        NOT NULL CHECK (length(btrim(name)) > 0),
    email               text        NOT NULL CHECK (length(btrim(email)) > 0),
    password_hash       text        NOT NULL,
    role                text        NOT NULL CHECK (role IN ('RESIDENT', 'STAFF', 'HANDYMAN', 'MANAGER')),
    active              boolean     NOT NULL DEFAULT true,
    failed_login_count  integer     NOT NULL DEFAULT 0 CHECK (failed_login_count >= 0),
    locked_until        timestamptz,
    last_login_at       timestamptz,
    created_at          timestamptz NOT NULL DEFAULT now()
);

-- One account per email address across the whole system, ignoring upper/lower case. The email is the
-- sign-in name, so the sign-in form does not need to ask which building you are in.
CREATE UNIQUE INDEX app_user_email_unique ON app_user (lower(email));

CREATE INDEX app_user_building_idx ON app_user (building_id);

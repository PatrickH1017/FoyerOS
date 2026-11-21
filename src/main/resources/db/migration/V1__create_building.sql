-- V1: the building. It is the "tenant": every other table will carry a building_id that points here,
-- so one database can hold several properties without mixing their data.
--
-- Flyway runs each V<number>__<name>.sql file once, in order, and records it. Never edit a migration
-- that has already run; add a new V file instead.

CREATE TABLE building (
    id          uuid        PRIMARY KEY,
    name        text        NOT NULL CHECK (length(btrim(name)) > 0),
    time_zone   text        NOT NULL,  -- an IANA name such as America/New_York; checked in Java
    created_at  timestamptz NOT NULL DEFAULT now()
);

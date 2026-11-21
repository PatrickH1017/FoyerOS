-- V3: the registry. Doors (storage areas), units, and the residents who live in them.
--
-- Every row carries building_id. Where one table points at another (a resident at a unit), the link
-- includes building_id too, so the database itself refuses to attach a resident to a unit in a
-- different building, even if the application code ever got that wrong.

-- A door and its storage space ("Front door", "Back door"). Called "area" in the code.
CREATE TABLE area (
    id          uuid        PRIMARY KEY,
    building_id uuid        NOT NULL REFERENCES building (id),
    name        text        NOT NULL CHECK (length(btrim(name)) > 0),
    active      boolean     NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT area_id_building_unique UNIQUE (id, building_id)
);
CREATE UNIQUE INDEX area_name_unique ON area (building_id, lower(name));

CREATE TABLE unit (
    id          uuid        PRIMARY KEY,
    building_id uuid        NOT NULL REFERENCES building (id),
    label       text        NOT NULL CHECK (length(btrim(label)) > 0),
    active      boolean     NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT unit_id_building_unique UNIQUE (id, building_id)
);
CREATE UNIQUE INDEX unit_label_unique ON unit (building_id, lower(label));

CREATE TABLE resident (
    id            uuid        PRIMARY KEY,
    building_id   uuid        NOT NULL,
    unit_id       uuid        NOT NULL,
    full_name     text        NOT NULL CHECK (length(btrim(full_name)) > 0),
    email         text,
    phone         text,
    notice_choice text        NOT NULL DEFAULT 'EMAIL' CHECK (notice_choice IN ('EMAIL', 'NONE')),
    active        boolean     NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now(),
    -- The unit must be in the same building as the resident.
    CONSTRAINT resident_unit_same_building
        FOREIGN KEY (unit_id, building_id) REFERENCES unit (id, building_id),
    -- A resident who wants email notices must have an email address.
    CONSTRAINT resident_email_needed_for_notices
        CHECK (notice_choice = 'NONE' OR email IS NOT NULL)
);
CREATE INDEX resident_unit_idx ON resident (unit_id);
CREATE INDEX resident_building_idx ON resident (building_id);

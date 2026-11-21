-- V6: maintenance requests, and the resident sign-in accounts that file them.
--
-- As before, every link between tables includes building_id, so the database itself refuses to mix buildings.

-- The kinds of problem a building lists ("Plumbing", "Electrical"). The manager can edit them.
CREATE TABLE maintenance_category (
    id          uuid        PRIMARY KEY,
    building_id uuid        NOT NULL REFERENCES building (id),
    name        text        NOT NULL CHECK (length(btrim(name)) > 0),
    active      boolean     NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT maintenance_category_id_building_unique UNIQUE (id, building_id)
);
CREATE UNIQUE INDEX maintenance_category_name_unique ON maintenance_category (building_id, lower(name));

-- Starting list for buildings that already exist. New buildings get the same list from the setup command.
INSERT INTO maintenance_category (id, building_id, name)
SELECT gen_random_uuid(), b.id, c.name
FROM building b CROSS JOIN (VALUES ('Plumbing'), ('Electrical'), ('Heating and cooling'), ('Appliance'),
                                   ('Locks and keys'), ('Pests'), ('Walls, paint and floors'), ('Other')) AS c (name);

-- A resident's sign-in account is tied to their registry record. That link is how the system knows which
-- unit's requests they may see. Every resident account has one, and no other account does.
ALTER TABLE resident ADD CONSTRAINT resident_id_unit_building_unique UNIQUE (id, unit_id, building_id);
ALTER TABLE app_user ADD COLUMN resident_id uuid;
ALTER TABLE app_user ADD CONSTRAINT app_user_resident_same_building
    FOREIGN KEY (resident_id, building_id) REFERENCES resident (id, building_id);
ALTER TABLE app_user ADD CONSTRAINT app_user_resident_role_matches
    CHECK ((role = 'RESIDENT') = (resident_id IS NOT NULL));
-- One account per registry record.
CREATE UNIQUE INDEX app_user_one_account_per_resident ON app_user (resident_id) WHERE resident_id IS NOT NULL;

-- One request to fix something. unit_id is empty for a common-area problem, which names a place instead.
CREATE TABLE maintenance_request (
    id                       uuid        PRIMARY KEY,
    building_id              uuid        NOT NULL REFERENCES building (id),
    unit_id                  uuid,
    place                    text        CHECK (place IS NULL OR length(btrim(place)) > 0),
    category_id              uuid        NOT NULL,
    urgency                  text        NOT NULL CHECK (urgency IN ('LOW', 'NORMAL', 'URGENT', 'EMERGENCY')),
    title                    text        NOT NULL CHECK (length(btrim(title)) > 0),
    description              text,
    ok_to_enter              boolean     NOT NULL DEFAULT false,
    status                   text        NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW', 'IN_PROGRESS', 'DONE', 'CANCELLED')),
    requested_by_resident_id uuid,
    created_by               uuid        NOT NULL,
    assigned_to              uuid,
    created_at               timestamptz NOT NULL DEFAULT now(),
    updated_at               timestamptz NOT NULL DEFAULT now(),
    completed_at             timestamptz,
    CONSTRAINT maintenance_request_id_building_unique UNIQUE (id, building_id),
    CONSTRAINT request_unit_same_building      FOREIGN KEY (unit_id, building_id)      REFERENCES unit (id, building_id),
    CONSTRAINT request_category_same_building  FOREIGN KEY (category_id, building_id)  REFERENCES maintenance_category (id, building_id),
    CONSTRAINT request_creator_same_building   FOREIGN KEY (created_by, building_id)   REFERENCES app_user (id, building_id),
    CONSTRAINT request_assignee_same_building  FOREIGN KEY (assigned_to, building_id)  REFERENCES app_user (id, building_id),
    -- The resident who asked must live in the request's unit (and building).
    CONSTRAINT request_resident_lives_in_unit  FOREIGN KEY (requested_by_resident_id, unit_id, building_id)
        REFERENCES resident (id, unit_id, building_id),
    CONSTRAINT request_has_a_place CHECK (unit_id IS NOT NULL OR place IS NOT NULL),
    CONSTRAINT request_resident_needs_unit CHECK (requested_by_resident_id IS NULL OR unit_id IS NOT NULL),
    -- completed_at is set exactly when the request is done.
    CONSTRAINT request_completed_when_done CHECK ((status = 'DONE') = (completed_at IS NOT NULL))
);
CREATE INDEX maintenance_request_status_idx   ON maintenance_request (building_id, status);
CREATE INDEX maintenance_request_unit_idx     ON maintenance_request (unit_id);
CREATE INDEX maintenance_request_assignee_idx ON maintenance_request (assigned_to);

-- What happened to a request, in order, including comments. Rows are only ever added: the trigger below
-- refuses any change or deletion. resident_visible says whether the resident may see the entry
-- (staff notes and who a request was assigned to are internal).
CREATE TABLE maintenance_event (
    seq              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    building_id      uuid        NOT NULL,
    request_id       uuid        NOT NULL,
    type             text        NOT NULL CHECK (type IN ('CREATED', 'STATUS_CHANGED', 'ASSIGNED', 'COMMENT')),
    at               timestamptz NOT NULL DEFAULT clock_timestamp(),
    user_id          uuid,
    details          text,
    resident_visible boolean     NOT NULL,
    CONSTRAINT maintenance_event_request_same_building FOREIGN KEY (request_id, building_id) REFERENCES maintenance_request (id, building_id),
    CONSTRAINT maintenance_event_user_same_building    FOREIGN KEY (user_id, building_id)    REFERENCES app_user (id, building_id)
);
CREATE INDEX maintenance_event_request_idx ON maintenance_event (request_id);

CREATE FUNCTION maintenance_event_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'maintenance_event rows cannot be changed or deleted';
END;
$$;

CREATE TRIGGER maintenance_event_no_change
    BEFORE UPDATE OR DELETE ON maintenance_event
    FOR EACH ROW EXECUTE FUNCTION maintenance_event_append_only();

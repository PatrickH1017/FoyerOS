-- V4: deliveries. Item types and carriers (lists each building defines), the deliveries themselves,
-- their append-only history, and the notices to residents.
--
-- As in V3, every link between tables includes building_id, so the database itself refuses to mix
-- buildings (for example a delivery in one building pointing at another building's door).

-- What was dropped off ("Package", "Flowers") and who brought it ("UPS", "Amazon").
CREATE TABLE item_type (
    id          uuid        PRIMARY KEY,
    building_id uuid        NOT NULL REFERENCES building (id),
    name        text        NOT NULL CHECK (length(btrim(name)) > 0),
    active      boolean     NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT item_type_id_building_unique UNIQUE (id, building_id)
);
CREATE UNIQUE INDEX item_type_name_unique ON item_type (building_id, lower(name));

CREATE TABLE carrier (
    id          uuid        PRIMARY KEY,
    building_id uuid        NOT NULL REFERENCES building (id),
    name        text        NOT NULL CHECK (length(btrim(name)) > 0),
    active      boolean     NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT carrier_id_building_unique UNIQUE (id, building_id)
);
CREATE UNIQUE INDEX carrier_name_unique ON carrier (building_id, lower(name));

-- Starting lists for buildings that already exist. New buildings get the same lists from the setup
-- command. Managers can change them on the lists pages.
INSERT INTO item_type (id, building_id, name)
SELECT gen_random_uuid(), b.id, t.name
FROM building b CROSS JOIN (VALUES ('Package'), ('Food'), ('Flowers'), ('Envelope'), ('Medication')) AS t (name);

INSERT INTO carrier (id, building_id, name)
SELECT gen_random_uuid(), b.id, c.name
FROM building b CROSS JOIN (VALUES ('UPS'), ('FedEx'), ('USPS'), ('DHL'), ('Amazon'), ('Other')) AS c (name);

-- The composite links below need these two tables to expose (id, building_id) as unique.
ALTER TABLE app_user ADD CONSTRAINT app_user_id_building_unique UNIQUE (id, building_id);
ALTER TABLE resident ADD CONSTRAINT resident_id_building_unique UNIQUE (id, building_id);

-- One thing held at the desk for a unit.
CREATE TABLE delivery (
    id                    uuid        PRIMARY KEY,
    building_id           uuid        NOT NULL REFERENCES building (id),
    unit_id               uuid        NOT NULL,
    area_id               uuid        NOT NULL,
    item_type_id          uuid        NOT NULL,
    carrier_id            uuid,
    tracking_code         text        CHECK (tracking_code IS NULL OR length(btrim(tracking_code)) > 0),
    note                  text,
    status                text        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED', 'VOID')),
    received_at           timestamptz NOT NULL DEFAULT now(),
    received_by           uuid        NOT NULL,
    closed_at             timestamptz,
    closed_by             uuid,
    picked_up_resident_id uuid,
    picked_up_name        text,
    id_checked            boolean,
    CONSTRAINT delivery_id_building_unique UNIQUE (id, building_id),
    CONSTRAINT delivery_unit_same_building      FOREIGN KEY (unit_id, building_id)      REFERENCES unit (id, building_id),
    CONSTRAINT delivery_area_same_building      FOREIGN KEY (area_id, building_id)      REFERENCES area (id, building_id),
    CONSTRAINT delivery_type_same_building      FOREIGN KEY (item_type_id, building_id) REFERENCES item_type (id, building_id),
    CONSTRAINT delivery_carrier_same_building   FOREIGN KEY (carrier_id, building_id)   REFERENCES carrier (id, building_id),
    CONSTRAINT delivery_receiver_same_building  FOREIGN KEY (received_by, building_id)  REFERENCES app_user (id, building_id),
    CONSTRAINT delivery_closer_same_building    FOREIGN KEY (closed_by, building_id)    REFERENCES app_user (id, building_id),
    CONSTRAINT delivery_picker_same_building    FOREIGN KEY (picked_up_resident_id, building_id) REFERENCES resident (id, building_id),
    -- A closed delivery says who closed it, when, and who collected it. Any other delivery has none of that.
    CONSTRAINT delivery_closed_fields_consistent CHECK (
        (status = 'CLOSED' AND closed_at IS NOT NULL AND closed_by IS NOT NULL
            AND (picked_up_resident_id IS NOT NULL OR picked_up_name IS NOT NULL))
        OR
        (status <> 'CLOSED' AND closed_at IS NULL AND closed_by IS NULL
            AND picked_up_resident_id IS NULL AND picked_up_name IS NULL AND id_checked IS NULL))
);

-- The same tracking code cannot be open twice in one building (this stops duplicate entries).
CREATE UNIQUE INDEX delivery_open_tracking_unique
    ON delivery (building_id, lower(tracking_code)) WHERE status = 'OPEN' AND tracking_code IS NOT NULL;
CREATE INDEX delivery_open_idx    ON delivery (building_id, received_at) WHERE status = 'OPEN';
CREATE INDEX delivery_unit_idx    ON delivery (unit_id);
CREATE INDEX delivery_history_idx ON delivery (building_id, received_at DESC);

-- What happened to a delivery, in order. Rows are only ever added: the triggers below refuse any
-- change or deletion, so the history cannot be quietly rewritten.
CREATE TABLE delivery_event (
    seq         bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    building_id uuid        NOT NULL,
    delivery_id uuid        NOT NULL,
    type        text        NOT NULL CHECK (type IN (
                    'RECEIVED', 'UNIT_CHANGED', 'MOVED', 'NOTICE_QUEUED', 'NOTICE_SKIPPED', 'NOTICE_CANCELLED',
                    'NOTICE_SENT', 'NOTICE_FAILED', 'HANDED_OFF', 'REOPENED', 'VOIDED')),
    at          timestamptz NOT NULL DEFAULT clock_timestamp(),
    user_id     uuid,
    details     text,
    CONSTRAINT event_delivery_same_building FOREIGN KEY (delivery_id, building_id) REFERENCES delivery (id, building_id),
    CONSTRAINT event_user_same_building     FOREIGN KEY (user_id, building_id)     REFERENCES app_user (id, building_id)
);
CREATE INDEX delivery_event_delivery_idx ON delivery_event (delivery_id);

CREATE FUNCTION delivery_event_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'delivery_event rows cannot be changed or deleted';
END;
$$;

CREATE TRIGGER delivery_event_no_change
    BEFORE UPDATE OR DELETE ON delivery_event
    FOR EACH ROW EXECUTE FUNCTION delivery_event_append_only();

-- One notice to one resident about one delivery. Nothing sends them yet: they wait as QUEUED.
CREATE TABLE notification (
    id          uuid        PRIMARY KEY,
    building_id uuid        NOT NULL,
    delivery_id uuid        NOT NULL,
    resident_id uuid        NOT NULL,
    channel     text        NOT NULL DEFAULT 'EMAIL' CHECK (channel IN ('EMAIL')),
    status      text        NOT NULL CHECK (status IN ('QUEUED', 'SENT', 'FAILED', 'SKIPPED', 'CANCELLED')),
    attempts    integer     NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    detail      text,
    created_at  timestamptz NOT NULL DEFAULT now(),
    sent_at     timestamptz,
    CONSTRAINT notification_delivery_same_building FOREIGN KEY (delivery_id, building_id) REFERENCES delivery (id, building_id),
    CONSTRAINT notification_resident_same_building FOREIGN KEY (resident_id, building_id) REFERENCES resident (id, building_id)
);
CREATE INDEX notification_status_idx   ON notification (building_id, status);
CREATE INDEX notification_delivery_idx ON notification (delivery_id);

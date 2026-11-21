-- V5: accounts created by a manager. The system generates a temporary password, shown to the manager
-- once. The person must choose their own password at their first sign-in, so from then on only they
-- know it (which is what makes "who closed this delivery?" trustworthy).

ALTER TABLE app_user ADD COLUMN must_change_password boolean     NOT NULL DEFAULT false;
-- When the password last changed. A signed-in session that predates a change is ended, so resetting
-- someone's password also cuts off whoever was using the old one.
ALTER TABLE app_user ADD COLUMN password_changed_at  timestamptz;
-- Who created the account (empty for the first manager, who comes from the setup command).
ALTER TABLE app_user ADD COLUMN created_by           uuid;
ALTER TABLE app_user ADD CONSTRAINT app_user_creator_same_building
    FOREIGN KEY (created_by, building_id) REFERENCES app_user (id, building_id);

-- What happened to accounts, in order. Like a delivery's history, rows are only ever added: the
-- trigger below refuses any change or deletion.
CREATE TABLE account_event (
    seq         bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    building_id uuid        NOT NULL,
    user_id     uuid        NOT NULL,   -- the account the event is about
    type        text        NOT NULL CHECK (type IN ('CREATED', 'PASSWORD_RESET', 'PASSWORD_CHANGED', 'DEACTIVATED', 'REACTIVATED')),
    at          timestamptz NOT NULL DEFAULT clock_timestamp(),
    actor_id    uuid,                    -- who did it
    CONSTRAINT account_event_user_same_building  FOREIGN KEY (user_id, building_id)  REFERENCES app_user (id, building_id),
    CONSTRAINT account_event_actor_same_building FOREIGN KEY (actor_id, building_id) REFERENCES app_user (id, building_id)
);
CREATE INDEX account_event_building_idx ON account_event (building_id, seq DESC);

CREATE FUNCTION account_event_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'account_event rows cannot be changed or deleted';
END;
$$;

CREATE TRIGGER account_event_no_change
    BEFORE UPDATE OR DELETE ON account_event
    FOR EACH ROW EXECUTE FUNCTION account_event_append_only();

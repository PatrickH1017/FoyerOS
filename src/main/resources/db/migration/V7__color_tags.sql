-- V7: colors for doors and item types, so the Desk can show at a glance what each delivery is and where it
-- is. A color is chosen from a fixed palette (the names below), never typed freely, so the page can always
-- draw it. The database refuses any other value, even if the application code ever got that wrong.
--
-- The color is never the only signal: every page also prints the door's or item type's name.

ALTER TABLE area      ADD COLUMN color text NOT NULL DEFAULT 'GRAY';
ALTER TABLE item_type ADD COLUMN color text NOT NULL DEFAULT 'GRAY';

ALTER TABLE area ADD CONSTRAINT area_color_valid
    CHECK (color IN ('BLUE', 'TEAL', 'GREEN', 'GOLD', 'ORANGE', 'PINK', 'PURPLE', 'GRAY'));
ALTER TABLE item_type ADD CONSTRAINT item_type_color_valid
    CHECK (color IN ('BLUE', 'TEAL', 'GREEN', 'GOLD', 'ORANGE', 'PINK', 'PURPLE', 'GRAY'));

-- Doors that already exist: each building's doors get different colors in turn, oldest first.
WITH ranked AS (
    SELECT id, row_number() OVER (PARTITION BY building_id ORDER BY created_at, lower(name)) AS rn
    FROM area
)
UPDATE area a
SET color = (ARRAY['TEAL', 'GOLD', 'GREEN', 'PURPLE', 'BLUE', 'ORANGE', 'PINK', 'GRAY'])[((r.rn - 1) % 8)::int + 1]
FROM ranked r
WHERE r.id = a.id;

-- Item types that already exist: the five starting ones keep the colors new buildings get.
UPDATE item_type
SET color = CASE lower(name)
                WHEN 'package'    THEN 'BLUE'
                WHEN 'food'       THEN 'ORANGE'
                WHEN 'flowers'    THEN 'PINK'
                WHEN 'envelope'   THEN 'GREEN'
                WHEN 'medication' THEN 'PURPLE'
            END
WHERE lower(name) IN ('package', 'food', 'flowers', 'envelope', 'medication');

-- Any other item type a manager added cycles through the three colors the starting ones do not use
-- (teal, gold, gray). With more than three of them some repeat; the manager can change any color.
WITH ranked AS (
    SELECT id, row_number() OVER (PARTITION BY building_id ORDER BY created_at, lower(name)) AS rn
    FROM item_type
    WHERE lower(name) NOT IN ('package', 'food', 'flowers', 'envelope', 'medication')
)
UPDATE item_type t
SET color = (ARRAY['TEAL', 'GOLD', 'GRAY'])[((r.rn - 1) % 3)::int + 1]
FROM ranked r
WHERE r.id = t.id;

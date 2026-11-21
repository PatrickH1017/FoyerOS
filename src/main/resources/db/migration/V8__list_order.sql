-- V8: a position for every entry in the four lists a building defines (doors, item types, carriers and
-- maintenance categories), so a manager can choose the order staff see them in. Until now they were always
-- alphabetical, which put "Package", the most common item type, last of the five starting ones.
--
-- New entries are added at the end. Ties (two entries with the same position) fall back to alphabetical order,
-- so a missing or repeated position can never hide an entry, only leave it in a predictable place.

ALTER TABLE area                 ADD COLUMN position integer NOT NULL DEFAULT 0;
ALTER TABLE item_type            ADD COLUMN position integer NOT NULL DEFAULT 0;
ALTER TABLE carrier              ADD COLUMN position integer NOT NULL DEFAULT 0;
ALTER TABLE maintenance_category ADD COLUMN position integer NOT NULL DEFAULT 0;

-- Doors that already exist keep the order they were created in.
WITH ranked AS (
    SELECT id, row_number() OVER (PARTITION BY building_id ORDER BY created_at, lower(name)) AS rn
    FROM area
)
UPDATE area a SET position = r.rn FROM ranked r WHERE r.id = a.id;

-- Item types: the five starting ones in their usual order (Package first), then any others in creation order.
WITH ranked AS (
    SELECT id, row_number() OVER (
               PARTITION BY building_id
               ORDER BY CASE lower(name) WHEN 'package' THEN 1 WHEN 'food' THEN 2 WHEN 'flowers' THEN 3
                                         WHEN 'envelope' THEN 4 WHEN 'medication' THEN 5 ELSE 6 END,
                        created_at, lower(name)) AS rn
    FROM item_type
)
UPDATE item_type t SET position = r.rn FROM ranked r WHERE r.id = t.id;

-- Carriers: the six starting ones in their usual order, then any others.
WITH ranked AS (
    SELECT id, row_number() OVER (
               PARTITION BY building_id
               ORDER BY CASE lower(name) WHEN 'ups' THEN 1 WHEN 'fedex' THEN 2 WHEN 'usps' THEN 3
                                         WHEN 'dhl' THEN 4 WHEN 'amazon' THEN 5 WHEN 'other' THEN 6 ELSE 7 END,
                        created_at, lower(name)) AS rn
    FROM carrier
)
UPDATE carrier c SET position = r.rn FROM ranked r WHERE r.id = c.id;

-- Maintenance categories: the eight starting ones in their usual order, then any others.
WITH ranked AS (
    SELECT id, row_number() OVER (
               PARTITION BY building_id
               ORDER BY CASE lower(name) WHEN 'plumbing' THEN 1 WHEN 'electrical' THEN 2
                                         WHEN 'heating and cooling' THEN 3 WHEN 'appliance' THEN 4
                                         WHEN 'locks and keys' THEN 5 WHEN 'pests' THEN 6
                                         WHEN 'walls, paint and floors' THEN 7 WHEN 'other' THEN 8 ELSE 9 END,
                        created_at, lower(name)) AS rn
    FROM maintenance_category
)
UPDATE maintenance_category m SET position = r.rn FROM ranked r WHERE r.id = m.id;

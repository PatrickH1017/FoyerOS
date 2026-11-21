-- Local development database setup. Run once, as the postgres superuser, from the project folder:
--
--   & "C:\Program Files\PostgreSQL\19\bin\psql.exe" -U postgres -h localhost -f db\setup-local.sql
--
-- psql asks for the postgres password (the one you chose when installing PostgreSQL).
-- This script sets NO password for the app role. Set it afterwards with:
--
--   & "C:\Program Files\PostgreSQL\19\bin\psql.exe" -U postgres -h localhost -c "\password foyeros_app"
--
-- The app connects as foyeros_app, never as postgres. That role cannot create other roles or
-- databases and is not a superuser, so a bug or leak in the app cannot take over the whole server.
-- (Later, production should also split a "migration" role that changes tables from a "runtime"
-- role that only reads and writes rows. For local development one role is enough.)

CREATE ROLE foyeros_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;

CREATE DATABASE foyeros OWNER foyeros_app;

-- Only the owner (and superusers) may connect to this database.
REVOKE ALL ON DATABASE foyeros FROM PUBLIC;

-- Show the result. The encoding should say UTF8 so resident names with accents are stored correctly.
SELECT datname AS database, pg_catalog.pg_get_userbyid(datdba) AS owner, pg_encoding_to_char(encoding) AS encoding
FROM pg_database
WHERE datname = 'foyeros';

#!/bin/sh
# Creates the role the application connects as, or resets its password. Safe to run again.
# Run it as the database owner. What the role may do is granted by the Flyway migrations.
# docker compose runs this on every "up"; the tests run it when their database is created.
set -eu

: "${APP_DB_PASSWORD:?APP_DB_PASSWORD must be set}"

# The password is read inside psql, so it never appears on a command line
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
\getenv password APP_DB_PASSWORD
SELECT 'CREATE ROLE ewallet_app' WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'ewallet_app') \gexec
ALTER ROLE ewallet_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD :'password';
SQL

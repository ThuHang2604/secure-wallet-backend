-- The application connects as ewallet_app, which owns nothing. It gets only what the code does, so
-- it cannot rewrite history or switch off the append-only triggers. A new table needs its grant here
-- or in a later migration.
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'ewallet_app') THEN
        RAISE EXCEPTION 'Role ewallet_app does not exist. Create it with docker/db/create-app-role.sh (docker compose up -d runs it), then start again';
    END IF;
END
$$;

GRANT USAGE ON SCHEMA public TO ewallet_app;

GRANT SELECT, INSERT ON users, wallets, transactions, ledger_entries, audit_events,
    refresh_token_families, refresh_tokens TO ewallet_app;

-- UPDATE by column. On wallets it also allows SELECT ... FOR UPDATE
GRANT UPDATE (balance, status, version, updated_at) ON wallets TO ewallet_app;
GRANT UPDATE (revoked_at) ON refresh_token_families TO ewallet_app;
GRANT UPDATE (used_at) ON refresh_tokens TO ewallet_app;

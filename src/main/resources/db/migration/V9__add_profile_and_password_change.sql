ALTER TABLE users ADD COLUMN display_name VARCHAR(100);

-- Access tokens name their session by this, not by the row number. Existing rows get their own
ALTER TABLE refresh_token_families ADD COLUMN public_id UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE refresh_token_families ADD CONSTRAINT refresh_token_families_public_id_key UNIQUE (public_id);

ALTER TABLE audit_events DROP CONSTRAINT audit_events_action_check;
ALTER TABLE audit_events ADD CONSTRAINT audit_events_action_check
    CHECK (action IN ('REGISTER', 'LOGIN', 'TOP_UP', 'TRANSFER', 'LOGOUT', 'REFRESH_REUSE', 'PASSWORD_CHANGE'));

-- The only columns of an account the application changes. Not role, email, username or is_active
GRANT UPDATE (display_name, password_hash, updated_at) ON users TO ewallet_app;

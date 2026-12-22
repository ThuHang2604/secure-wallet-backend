-- Admins lock and unlock accounts. Role, email and username stay out of the application's reach
GRANT UPDATE (is_active) ON users TO ewallet_app;

-- Whom an admin acted on, and why, in the admin's own words
ALTER TABLE audit_events ADD COLUMN target_user_id BIGINT;
ALTER TABLE audit_events ADD COLUMN reason VARCHAR(200);
ALTER TABLE audit_events ADD CONSTRAINT audit_events_target_fkey
    FOREIGN KEY (target_user_id) REFERENCES users (id);

ALTER TABLE audit_events DROP CONSTRAINT audit_events_action_check;
ALTER TABLE audit_events ADD CONSTRAINT audit_events_action_check
    CHECK (action IN ('REGISTER', 'LOGIN', 'TOP_UP', 'TRANSFER', 'LOGOUT', 'REFRESH_REUSE', 'PASSWORD_CHANGE',
        'USER_LOCK', 'USER_UNLOCK', 'WALLET_LOCK', 'WALLET_UNLOCK'));

-- Every admin action has a reason, and nothing else does
ALTER TABLE audit_events ADD CONSTRAINT audit_events_reason_check
    CHECK ((reason IS NOT NULL) = (action IN ('USER_LOCK', 'USER_UNLOCK', 'WALLET_LOCK', 'WALLET_UNLOCK')));

-- A successful one names its target. A refused one may not have found any
ALTER TABLE audit_events ADD CONSTRAINT audit_events_target_check
    CHECK (CASE WHEN action IN ('USER_LOCK', 'USER_UNLOCK', 'WALLET_LOCK', 'WALLET_UNLOCK')
        THEN outcome = 'FAILURE' OR target_user_id IS NOT NULL
        ELSE target_user_id IS NULL END);

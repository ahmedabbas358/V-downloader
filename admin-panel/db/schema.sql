-- V-Downloader Pro Admin Control Panel & Entitlement Backend Schema (PostgreSQL / Neon)
-- Executed automatically on first request when DATABASE_URL is configured.

CREATE TABLE IF NOT EXISTS vdl_kv_state (
    state_key TEXT PRIMARY KEY,
    payload_json JSONB NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS vdl_subscriptions (
    id TEXT PRIMARY KEY,
    user_identifier TEXT NOT NULL,
    install_id_hash TEXT NOT NULL DEFAULT '',
    channel TEXT NOT NULL,
    provider TEXT NOT NULL,
    product_id TEXT NOT NULL,
    status TEXT NOT NULL,
    amount_usd_cents INTEGER NOT NULL DEFAULT 0,
    currency TEXT NOT NULL DEFAULT 'USD',
    order_id TEXT NOT NULL DEFAULT '',
    purchase_token_hash TEXT NOT NULL DEFAULT '',
    auto_renew BOOLEAN NOT NULL DEFAULT FALSE,
    started_at BIGINT NOT NULL,
    expires_at BIGINT,
    canceled_at BIGINT,
    cancel_reason TEXT NOT NULL DEFAULT '',
    notes TEXT NOT NULL DEFAULT '',
    updated_at BIGINT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_vdl_subs_install ON vdl_subscriptions (install_id_hash);
CREATE INDEX IF NOT EXISTS idx_vdl_subs_token ON vdl_subscriptions (purchase_token_hash);
CREATE INDEX IF NOT EXISTS idx_vdl_subs_status ON vdl_subscriptions (status);

CREATE TABLE IF NOT EXISTS vdl_comp_grants (
    id TEXT PRIMARY KEY,
    recipient_name TEXT NOT NULL,
    recipient_email TEXT NOT NULL DEFAULT '',
    install_id_hash TEXT NOT NULL DEFAULT '',
    scope TEXT NOT NULL,
    allowed_features JSONB NOT NULL DEFAULT '[]'::jsonb,
    grant_type TEXT NOT NULL,
    expires_at BIGINT,
    signed_license_key TEXT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    revoked_at BIGINT,
    reason TEXT NOT NULL DEFAULT '',
    created_by TEXT NOT NULL,
    created_at BIGINT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_vdl_comps_install ON vdl_comp_grants (install_id_hash);
CREATE INDEX IF NOT EXISTS idx_vdl_comps_active ON vdl_comp_grants (active);

CREATE TABLE IF NOT EXISTS vdl_manual_payments (
    id TEXT PRIMARY KEY,
    payer_name TEXT NOT NULL,
    payer_contact TEXT NOT NULL,
    install_id_hash TEXT NOT NULL DEFAULT '',
    method_label TEXT NOT NULL,
    reference_code TEXT NOT NULL,
    product_id TEXT NOT NULL,
    amount_usd_cents INTEGER NOT NULL,
    currency TEXT NOT NULL DEFAULT 'USD',
    status TEXT NOT NULL,
    notes TEXT NOT NULL DEFAULT '',
    issued_license_key TEXT NOT NULL DEFAULT '',
    reviewed_by TEXT NOT NULL DEFAULT '',
    created_at BIGINT NOT NULL,
    reviewed_at BIGINT
);

CREATE TABLE IF NOT EXISTS vdl_audit_logs (
    id TEXT PRIMARY KEY,
    timestamp_ms BIGINT NOT NULL,
    actor TEXT NOT NULL,
    ip_address TEXT NOT NULL DEFAULT '',
    action TEXT NOT NULL,
    target_type TEXT NOT NULL,
    target_id TEXT NOT NULL DEFAULT '',
    summary TEXT NOT NULL,
    metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb
);

CREATE INDEX IF NOT EXISTS idx_vdl_audit_ts ON vdl_audit_logs (timestamp_ms DESC);

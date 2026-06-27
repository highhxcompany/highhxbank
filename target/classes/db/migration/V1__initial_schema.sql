-- Enterprise Banking Platform - Initial Schema
-- V1__initial_schema.sql

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";
CREATE EXTENSION IF NOT EXISTS "btree_gin";

-- ============================================================
-- USERS
-- ============================================================
CREATE TABLE users (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username                VARCHAR(50)  NOT NULL UNIQUE,
    email                   VARCHAR(255) NOT NULL UNIQUE,
    password_hash           VARCHAR(255) NOT NULL,
    first_name              VARCHAR(100) NOT NULL,
    last_name               VARCHAR(100) NOT NULL,
    phone_number            VARCHAR(20),
    national_id             VARCHAR(50),
    date_of_birth           TIMESTAMPTZ,
    status                  VARCHAR(30)  NOT NULL DEFAULT 'PENDING_VERIFICATION',
    kyc_status              VARCHAR(30)  NOT NULL DEFAULT 'NOT_STARTED',
    mfa_enabled             BOOLEAN      NOT NULL DEFAULT FALSE,
    mfa_secret              VARCHAR(255),
    failed_login_attempts   INTEGER      NOT NULL DEFAULT 0,
    account_locked_until    TIMESTAMPTZ,
    last_login_at           TIMESTAMPTZ,
    last_login_ip           VARCHAR(45),
    password_changed_at     TIMESTAMPTZ,
    risk_score              DOUBLE PRECISION DEFAULT 0.0,
    address_line1           VARCHAR(255),
    address_line2           VARCHAR(255),
    city                    VARCHAR(100),
    state                   VARCHAR(100),
    postal_code             VARCHAR(20),
    country                 VARCHAR(2),
    customer_segment        VARCHAR(50),
    relationship_manager_id UUID,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by              VARCHAR(100),
    updated_by              VARCHAR(100),
    version                 BIGINT       NOT NULL DEFAULT 0,
    is_deleted              BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role    VARCHAR(50) NOT NULL,
    PRIMARY KEY (user_id, role)
);

CREATE INDEX idx_users_email       ON users(email)       WHERE is_deleted = FALSE;
CREATE INDEX idx_users_username    ON users(username)    WHERE is_deleted = FALSE;
CREATE INDEX idx_users_national_id ON users(national_id) WHERE is_deleted = FALSE;
CREATE INDEX idx_users_status      ON users(status);
CREATE INDEX idx_users_kyc_status  ON users(kyc_status);
CREATE INDEX idx_users_risk_score  ON users(risk_score);

-- ============================================================
-- ACCOUNTS
-- ============================================================
CREATE TABLE accounts (
    id                          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    account_number              VARCHAR(20)     NOT NULL UNIQUE,
    iban                        VARCHAR(34)     UNIQUE,
    swift_bic                   VARCHAR(11),
    user_id                     UUID            NOT NULL REFERENCES users(id),
    account_type                VARCHAR(30)     NOT NULL,
    status                      VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    currency                    VARCHAR(3)      NOT NULL,
    balance                     NUMERIC(19,4)  NOT NULL DEFAULT 0,
    available_balance           NUMERIC(19,4)  NOT NULL DEFAULT 0,
    hold_amount                 NUMERIC(19,4)  NOT NULL DEFAULT 0,
    overdraft_limit             NUMERIC(19,4)  NOT NULL DEFAULT 0,
    credit_limit                NUMERIC(19,4)  NOT NULL DEFAULT 0,
    interest_rate               NUMERIC(10,6)  NOT NULL DEFAULT 0,
    minimum_balance             NUMERIC(19,4)  NOT NULL DEFAULT 0,
    daily_transaction_limit     NUMERIC(19,4),
    monthly_transaction_limit   NUMERIC(19,4),
    opened_at                   TIMESTAMPTZ,
    closed_at                   TIMESTAMPTZ,
    last_transaction_at         TIMESTAMPTZ,
    maturity_date               TIMESTAMPTZ,
    branch_code                 VARCHAR(10),
    product_code                VARCHAR(20),
    risk_category               VARCHAR(20),
    joint_account               BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    created_by                  VARCHAR(100),
    updated_by                  VARCHAR(100),
    version                     BIGINT          NOT NULL DEFAULT 0,
    is_deleted                  BOOLEAN         NOT NULL DEFAULT FALSE,
    CONSTRAINT chk_balance_not_negative CHECK (balance >= -overdraft_limit),
    CONSTRAINT chk_hold_not_negative    CHECK (hold_amount >= 0)
);

CREATE INDEX idx_accounts_user_id      ON accounts(user_id)      WHERE is_deleted = FALSE;
CREATE INDEX idx_accounts_status       ON accounts(status)        WHERE is_deleted = FALSE;
CREATE INDEX idx_accounts_type         ON accounts(account_type)  WHERE is_deleted = FALSE;
CREATE INDEX idx_accounts_currency     ON accounts(currency);
CREATE INDEX idx_accounts_last_txn     ON accounts(last_transaction_at);

-- ============================================================
-- TRANSACTIONS
-- ============================================================
CREATE TABLE transactions (
    id                          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reference_number            VARCHAR(36)     NOT NULL UNIQUE,
    external_reference          VARCHAR(100),
    correlation_id              VARCHAR(36)     UNIQUE,
    source_account_id           UUID            REFERENCES accounts(id),
    destination_account_id      UUID            REFERENCES accounts(id),
    source_account_number       VARCHAR(20),
    destination_account_number  VARCHAR(20),
    transaction_type            VARCHAR(30)     NOT NULL,
    status                      VARCHAR(30)     NOT NULL DEFAULT 'PENDING',
    amount                      NUMERIC(19,4)  NOT NULL,
    currency                    VARCHAR(3)      NOT NULL,
    exchange_rate               NUMERIC(15,8),
    base_currency_amount        NUMERIC(19,4),
    fee_amount                  NUMERIC(19,4)  NOT NULL DEFAULT 0,
    tax_amount                  NUMERIC(19,4)  NOT NULL DEFAULT 0,
    description                 VARCHAR(500),
    narration                   VARCHAR(1000),
    value_date                  TIMESTAMPTZ,
    settlement_date             TIMESTAMPTZ,
    processed_at                TIMESTAMPTZ,
    reversed_at                 TIMESTAMPTZ,
    parent_transaction_id       UUID,
    batch_id                    VARCHAR(36),
    channel                     VARCHAR(20),
    ip_address                  VARCHAR(45),
    device_fingerprint          VARCHAR(255),
    geolocation                 VARCHAR(100),
    fraud_score                 DOUBLE PRECISION,
    fraud_flag                  VARCHAR(20)     DEFAULT 'NONE',
    failure_reason              VARCHAR(500),
    ledger_posted               BOOLEAN         NOT NULL DEFAULT FALSE,
    initiator_id                UUID,
    approver_id                 UUID,
    requires_approval           BOOLEAN         NOT NULL DEFAULT FALSE,
    compliance_checked          BOOLEAN         NOT NULL DEFAULT FALSE,
    aml_flagged                 BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    created_by                  VARCHAR(100),
    updated_by                  VARCHAR(100),
    version                     BIGINT          NOT NULL DEFAULT 0,
    is_deleted                  BOOLEAN         NOT NULL DEFAULT FALSE,
    CONSTRAINT chk_amount_positive CHECK (amount > 0)
);

CREATE TABLE transaction_metadata (
    transaction_id UUID        NOT NULL REFERENCES transactions(id) ON DELETE CASCADE,
    meta_key       VARCHAR(100) NOT NULL,
    meta_value     VARCHAR(500),
    PRIMARY KEY (transaction_id, meta_key)
);

CREATE INDEX idx_txn_source_account   ON transactions(source_account_id);
CREATE INDEX idx_txn_dest_account     ON transactions(destination_account_id);
CREATE INDEX idx_txn_status           ON transactions(status);
CREATE INDEX idx_txn_created_at       ON transactions(created_at DESC);
CREATE INDEX idx_txn_type             ON transactions(transaction_type);
CREATE INDEX idx_txn_aml_flagged      ON transactions(aml_flagged) WHERE aml_flagged = TRUE;
CREATE INDEX idx_txn_fraud_score      ON transactions(fraud_score) WHERE fraud_score IS NOT NULL;
CREATE INDEX idx_txn_batch            ON transactions(batch_id)    WHERE batch_id IS NOT NULL;
CREATE INDEX idx_txn_pending_approval ON transactions(status)      WHERE status = 'PENDING_APPROVAL';

-- ============================================================
-- LEDGER ENTRIES
-- ============================================================
CREATE TABLE ledger_entries (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    transaction_id  UUID            NOT NULL,
    account_id      UUID            NOT NULL,
    account_number  VARCHAR(20)     NOT NULL,
    gl_code         VARCHAR(20)     NOT NULL,
    gl_description  VARCHAR(200),
    entry_type      VARCHAR(10)     NOT NULL CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    amount          NUMERIC(19,4)  NOT NULL,
    currency        VARCHAR(3)      NOT NULL,
    running_balance NUMERIC(19,4),
    entry_date      TIMESTAMPTZ     NOT NULL,
    value_date      TIMESTAMPTZ,
    posting_date    TIMESTAMPTZ,
    period          VARCHAR(7)      NOT NULL,
    description     VARCHAR(500),
    reference_number VARCHAR(36),
    branch_code     VARCHAR(10),
    cost_center     VARCHAR(20),
    profit_center   VARCHAR(20),
    is_reversed     BOOLEAN         NOT NULL DEFAULT FALSE,
    reversal_entry_id UUID,
    posted_by       VARCHAR(100),
    batch_id        VARCHAR(36),
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    created_by      VARCHAR(100),
    updated_by      VARCHAR(100),
    version         BIGINT          NOT NULL DEFAULT 0,
    is_deleted      BOOLEAN         NOT NULL DEFAULT FALSE,
    CONSTRAINT chk_ledger_amount_positive CHECK (amount > 0)
);

CREATE INDEX idx_ledger_transaction ON ledger_entries(transaction_id);
CREATE INDEX idx_ledger_account     ON ledger_entries(account_id);
CREATE INDEX idx_ledger_entry_date  ON ledger_entries(entry_date DESC);
CREATE INDEX idx_ledger_gl_code     ON ledger_entries(gl_code);
CREATE INDEX idx_ledger_period      ON ledger_entries(period);

-- ============================================================
-- FRAUD ALERTS
-- ============================================================
CREATE TABLE fraud_alerts (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    transaction_id          UUID,
    account_id              UUID            NOT NULL,
    user_id                 UUID            NOT NULL,
    severity                VARCHAR(20)     NOT NULL,
    status                  VARCHAR(30)     NOT NULL DEFAULT 'OPEN',
    fraud_score             DOUBLE PRECISION NOT NULL,
    rule_triggered          VARCHAR(200),
    description             VARCHAR(1000)   NOT NULL,
    amount                  NUMERIC(19,4),
    currency                VARCHAR(3),
    ip_address              VARCHAR(45),
    geolocation             VARCHAR(100),
    device_fingerprint      VARCHAR(255),
    resolved_by             UUID,
    resolved_at             TIMESTAMPTZ,
    resolution_notes        VARCHAR(1000),
    false_positive          BOOLEAN         NOT NULL DEFAULT FALSE,
    reported_to_authorities BOOLEAN         NOT NULL DEFAULT FALSE,
    case_number             VARCHAR(50),
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    created_by              VARCHAR(100),
    updated_by              VARCHAR(100),
    version                 BIGINT          NOT NULL DEFAULT 0,
    is_deleted              BOOLEAN         NOT NULL DEFAULT FALSE
);

CREATE TABLE fraud_alert_metadata (
    fraud_alert_id UUID        NOT NULL REFERENCES fraud_alerts(id) ON DELETE CASCADE,
    meta_key       VARCHAR(100) NOT NULL,
    meta_value     VARCHAR(500),
    PRIMARY KEY (fraud_alert_id, meta_key)
);

CREATE INDEX idx_fraud_alert_transaction ON fraud_alerts(transaction_id);
CREATE INDEX idx_fraud_alert_account     ON fraud_alerts(account_id);
CREATE INDEX idx_fraud_alert_user        ON fraud_alerts(user_id);
CREATE INDEX idx_fraud_alert_status      ON fraud_alerts(status);
CREATE INDEX idx_fraud_alert_severity    ON fraud_alerts(severity);
CREATE INDEX idx_fraud_alert_open        ON fraud_alerts(status) WHERE status = 'OPEN';

-- ============================================================
-- AUDIT LOGS (immutable)
-- ============================================================
CREATE TABLE audit_logs (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    correlation_id  VARCHAR(36),
    session_id      VARCHAR(36),
    actor_id        UUID,
    actor_username  VARCHAR(100),
    actor_role      VARCHAR(50),
    action          VARCHAR(100)    NOT NULL,
    entity_type     VARCHAR(100)    NOT NULL,
    entity_id       VARCHAR(36),
    old_value       TEXT,
    new_value       TEXT,
    description     VARCHAR(2000),
    ip_address      VARCHAR(45),
    user_agent      VARCHAR(500),
    geolocation     VARCHAR(100),
    severity        VARCHAR(20)     NOT NULL,
    outcome         VARCHAR(20)     NOT NULL,
    failure_reason  VARCHAR(500),
    timestamp       TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    service_name    VARCHAR(100),
    method_name     VARCHAR(200),
    request_id      VARCHAR(36),
    duration_ms     BIGINT,
    checksum        VARCHAR(64)
) PARTITION BY RANGE (timestamp);

CREATE TABLE audit_logs_2024 PARTITION OF audit_logs FOR VALUES FROM ('2024-01-01') TO ('2025-01-01');
CREATE TABLE audit_logs_2025 PARTITION OF audit_logs FOR VALUES FROM ('2025-01-01') TO ('2026-01-01');
CREATE TABLE audit_logs_2026 PARTITION OF audit_logs FOR VALUES FROM ('2026-01-01') TO ('2027-01-01');

CREATE INDEX idx_audit_entity      ON audit_logs(entity_type, entity_id);
CREATE INDEX idx_audit_actor       ON audit_logs(actor_id);
CREATE INDEX idx_audit_action      ON audit_logs(action);
CREATE INDEX idx_audit_timestamp   ON audit_logs(timestamp DESC);
CREATE INDEX idx_audit_correlation ON audit_logs(correlation_id);
CREATE INDEX idx_audit_severity    ON audit_logs(severity) WHERE severity IN ('ERROR', 'CRITICAL');

-- ============================================================
-- SECURITY TOKENS
-- ============================================================
CREATE TABLE security_tokens (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID            NOT NULL REFERENCES users(id),
    token_hash          VARCHAR(128)    NOT NULL UNIQUE,
    token_type          VARCHAR(30)     NOT NULL,
    expires_at          TIMESTAMPTZ     NOT NULL,
    used_at             TIMESTAMPTZ,
    revoked_at          TIMESTAMPTZ,
    revoked_reason      VARCHAR(200),
    ip_address          VARCHAR(45),
    device_fingerprint  VARCHAR(255),
    device_info         VARCHAR(500),
    user_agent          VARCHAR(500),
    session_id          VARCHAR(36),
    family_id           VARCHAR(36),
    rotation_counter    INTEGER         NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    created_by          VARCHAR(100),
    updated_by          VARCHAR(100),
    version             BIGINT          NOT NULL DEFAULT 0,
    is_deleted          BOOLEAN         NOT NULL DEFAULT FALSE
);

CREATE INDEX idx_token_user    ON security_tokens(user_id);
CREATE INDEX idx_token_type    ON security_tokens(token_type);
CREATE INDEX idx_token_expires ON security_tokens(expires_at);
CREATE INDEX idx_token_family  ON security_tokens(family_id) WHERE family_id IS NOT NULL;
CREATE INDEX idx_token_active  ON security_tokens(user_id, token_type) WHERE revoked_at IS NULL;

-- ============================================================
-- INTEREST ACCRUALS
-- ============================================================
CREATE TABLE interest_accruals (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id          UUID            NOT NULL REFERENCES accounts(id),
    accrual_date        DATE            NOT NULL,
    principal_balance   NUMERIC(19,4)  NOT NULL,
    interest_rate       NUMERIC(10,6)  NOT NULL,
    daily_accrual       NUMERIC(19,8)  NOT NULL,
    cumulative_accrual  NUMERIC(19,4)  NOT NULL,
    compounded_amount   NUMERIC(19,4),
    compound_frequency  VARCHAR(20)     NOT NULL,
    status              VARCHAR(20)     NOT NULL DEFAULT 'ACCRUED',
    posted_at           TIMESTAMPTZ,
    period              VARCHAR(7)      NOT NULL,
    currency            VARCHAR(3)      NOT NULL,
    transaction_id      UUID,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    created_by          VARCHAR(100),
    updated_by          VARCHAR(100),
    version             BIGINT          NOT NULL DEFAULT 0,
    is_deleted          BOOLEAN         NOT NULL DEFAULT FALSE,
    UNIQUE (account_id, accrual_date)
);

CREATE INDEX idx_interest_account ON interest_accruals(account_id);
CREATE INDEX idx_interest_period  ON interest_accruals(accrual_date);
CREATE INDEX idx_interest_status  ON interest_accruals(status);

-- ============================================================
-- UTILITY FUNCTIONS
-- ============================================================
CREATE OR REPLACE FUNCTION update_updated_at_column()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_users_updated_at         BEFORE UPDATE ON users           FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();
CREATE TRIGGER trg_accounts_updated_at      BEFORE UPDATE ON accounts        FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();
CREATE TRIGGER trg_transactions_updated_at  BEFORE UPDATE ON transactions     FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();
CREATE TRIGGER trg_fraud_alerts_updated_at  BEFORE UPDATE ON fraud_alerts     FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();
CREATE TRIGGER trg_security_tokens_updated_at BEFORE UPDATE ON security_tokens FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();
CREATE TRIGGER trg_interest_accruals_updated_at BEFORE UPDATE ON interest_accruals FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

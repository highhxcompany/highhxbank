-- V2__seed_data.sql  Enterprise Banking - Seed Data

INSERT INTO users (id, username, email, password_hash, first_name, last_name, status, kyc_status, country, customer_segment)
VALUES
    ('00000000-0000-0000-0000-000000000001', 'system',        'system@banking.internal',  '$2a$12$SYSTEM_PLACEHOLDER',            'System',  'User',    'ACTIVE', 'APPROVED', 'GB', 'INTERNAL'),
    ('00000000-0000-0000-0000-000000000002', 'admin',         'admin@banking.internal',   '$2a$12$ADMIN_PLACEHOLDER',             'Admin',   'User',    'ACTIVE', 'APPROVED', 'GB', 'INTERNAL'),
    ('00000000-0000-0000-0000-000000000003', 'compliance',    'compliance@banking.int',   '$2a$12$COMPLIANCE_PLACEHOLDER',        'Compliance', 'Officer', 'ACTIVE', 'APPROVED', 'GB', 'STAFF'),
    ('00000000-0000-0000-0000-000000000004', 'auditor',       'auditor@banking.internal', '$2a$12$AUDITOR_PLACEHOLDER',           'Audit',   'Officer', 'ACTIVE', 'APPROVED', 'GB', 'STAFF')
ON CONFLICT (username) DO NOTHING;

INSERT INTO user_roles (user_id, role) VALUES
    ('00000000-0000-0000-0000-000000000001', 'ROLE_SYSTEM'),
    ('00000000-0000-0000-0000-000000000002', 'ROLE_ADMIN'),
    ('00000000-0000-0000-0000-000000000003', 'ROLE_COMPLIANCE'),
    ('00000000-0000-0000-0000-000000000004', 'ROLE_AUDITOR')
ON CONFLICT DO NOTHING;

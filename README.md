# Enterprise Banking Platform

A production-grade, enterprise-level banking platform built with **Java 21** and **Spring Boot 3.2**, implementing core banking features with bank-grade security, ACID compliance, and advanced monitoring.

---

## Architecture Overview

```
┌─────────────────────────────────────────────────────────────────┐
│                     API Gateway / Load Balancer                 │
└────────────────────────────┬────────────────────────────────────┘
                             │ HTTPS (TLS 1.3)
┌────────────────────────────▼────────────────────────────────────┐
│                  Banking Platform (Spring Boot 3.2)              │
│                                                                  │
│  ┌──────────────┐  ┌───────────────┐  ┌──────────────────────┐ │
│  │  Controllers │  │   Services    │  │   Domain Models      │ │
│  │  Auth        │  │  Transaction  │  │   Account            │ │
│  │  Account     │  │  Account      │  │   Transaction        │ │
│  │  Transaction │  │  Fraud        │  │   LedgerEntry        │ │
│  │  Fraud       │  │  Ledger       │  │   FraudAlert         │ │
│  │  Compliance  │  │  Interest     │  │   AuditLog           │ │
│  │  Audit       │  │  Security     │  │   InterestAccrual    │ │
│  │  Reports     │  │  Compliance   │  │   SecurityToken      │ │
│  │  Ledger      │  │  Reporting    │  │   User               │ │
│  └──────────────┘  └───────────────┘  └──────────────────────┘ │
│                                                                  │
│  ┌──────────────────────────────────────────────────────────┐   │
│  │              Security Layer                               │   │
│  │  JWT Auth · MFA (TOTP) · Role-Based Access · Rate Limit  │   │
│  └──────────────────────────────────────────────────────────┘   │
└─────────┬─────────────────┬──────────────────┬──────────────────┘
          │                 │                  │
    ┌─────▼──────┐  ┌───────▼────┐  ┌─────────▼──────┐
    │ PostgreSQL │  │   Redis    │  │   Apache Kafka │
    │ (Primary)  │  │  (Cache +  │  │  (Events +     │
    │            │  │  Sessions) │  │   Notifications)│
    └────────────┘  └────────────┘  └────────────────┘
```

---

## Features

### Core Banking
- **Multi-type accounts** — Checking, Savings, Money Market, CD, Credit, Loan, Forex, Escrow, Trust
- **ACID Transactions** — Serializable isolation with pessimistic locking for concurrent safety
- **Idempotency** — Correlation-ID based deduplication prevents double-processing
- **Fund Transfers** — Internal, inter-account, wire (SWIFT), ACH, batch
- **Transaction Reversal** — Full reversal with ledger correction entries
- **Approval Workflows** — High-risk transactions require manager approval
- **Hold Management** — Place/release holds on funds with real-time balance tracking

### Double-Entry Ledger
- Immutable ledger entries for every transaction
- General Ledger (GL) accounts with balance tracking
- Partitioned `audit_logs` table by year for performance
- Trial balance generation per accounting period
- Automated reversal posting

### Fraud Detection
- **10 independent signals**: velocity, amount anomaly, geolocation, time pattern, device fingerprint, high-risk country, round amounts, new beneficiary, account age, fraud history
- Weighted composite fraud score (0.0–1.0)
- Auto-block at ≥ 0.95, review at ≥ 0.75
- Alert lifecycle management (open → investigation → resolved)
- False-positive tracking for model improvement

### AML / Compliance
- Automatic AML flagging for transactions ≥ configured threshold
- Structuring pattern detection (just-below-threshold amounts, high daily volumes)
- KYC workflow with status lifecycle
- User risk scoring
- SAR (Suspicious Activity Report) generation endpoint

### Interest Engine
- Daily accrual for all interest-bearing accounts
- Compound interest: daily, weekly, monthly, quarterly, semi-annual, annual
- Monthly automated posting to account balances
- Effective Annual Rate (EAR) calculation
- Manual trigger endpoints for testing/backfills

### Security
- **JWT** with RS256 signing and configurable expiry
- **Refresh token rotation** with token family tracking (detects reuse attacks)
- **MFA (TOTP)** — RFC 6238 compliant, ±30s window
- **BCrypt** password hashing (cost factor 12)
- **Account lockout** — progressive delay, 30-minute lock after 5 failures
- **IP-based rate limiting** via Redis
- **HSTS**, **CSP**, **X-Frame-Options**, **Referrer-Policy** headers
- Role-based access control (CUSTOMER, TELLER, MANAGER, COMPLIANCE, AUDITOR, ADMIN)

### Audit
- Immutable audit log with SHA-256 checksums per entry
- Actor, action, entity, old/new value, IP, user-agent captured
- Correlation-ID tracing across the entire request chain
- Configurable retention (default 7 years / 2555 days)
- Async write path — never blocks business transactions
- Partitioned by year for query performance

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language | Java 21 (Virtual Threads ready) |
| Framework | Spring Boot 3.2 |
| Security | Spring Security 6, JWT (jjwt 0.12) |
| Persistence | Spring Data JPA, Hibernate 6, PostgreSQL 16 |
| Migrations | Flyway |
| Cache | Caffeine (L1) + Redis (L2/sessions) |
| Messaging | Apache Kafka |
| Resilience | Resilience4j (circuit breaker, retry) |
| Observability | Micrometer, Prometheus, Grafana |
| Tracing | Micrometer Tracing + Brave |
| API Docs | SpringDoc OpenAPI 3 (Swagger UI) |
| Containers | Docker, Docker Compose |
| Testing | JUnit 5, Mockito, AssertJ |

---

## Getting Started

### Prerequisites
- Java 21+
- Docker & Docker Compose
- Maven 3.9+

### Run with Docker Compose

```bash
git clone https://github.com/enterprise/banking-platform.git
cd banking-platform

# Start the full stack (PostgreSQL + Redis + Kafka + App + Prometheus + Grafana)
docker-compose up -d

# Check health
curl -k https://localhost:8443/actuator/health
```

### Run Locally

```bash
# Start dependencies only
docker-compose up -d postgres redis kafka

# Run the application
./mvnw spring-boot:run \
  -Dspring-boot.run.profiles=local \
  -Dspring-boot.run.jvmArguments="-DJWT_SECRET=YourSecretHere"
```

### Run Tests

```bash
# All tests
./mvnw test

# Specific test class
./mvnw test -Dtest=TransactionServiceUnitTest

# Integration tests only
./mvnw test -Dtest=BankingPlatformIntegrationTest
```

---

## API Reference

Base URL: `https://localhost:8443/api/v1`
Swagger UI: `https://localhost:8443/swagger-ui.html`

### Authentication
| Method | Endpoint | Description |
|---|---|---|
| POST | `/auth/register` | Register new user |
| POST | `/auth/login` | Get JWT tokens |
| POST | `/auth/refresh` | Refresh access token |
| POST | `/auth/logout` | Revoke refresh token |
| POST | `/auth/change-password` | Change password |
| POST | `/auth/mfa/setup` | Setup TOTP MFA |
| POST | `/auth/mfa/enable` | Enable MFA |

### Accounts
| Method | Endpoint | Description |
|---|---|---|
| POST | `/accounts` | Create account |
| GET | `/accounts/my` | Get my accounts |
| GET | `/accounts/{accountNumber}` | Get account details |
| PATCH | `/accounts/{id}/freeze` | Freeze account |
| PATCH | `/accounts/{id}/unfreeze` | Unfreeze account |
| PATCH | `/accounts/{id}/close` | Close account |
| PATCH | `/accounts/{id}/limits` | Update limits |

### Transactions
| Method | Endpoint | Description |
|---|---|---|
| POST | `/transactions/transfer` | Fund transfer |
| POST | `/transactions/accounts/{id}/deposit` | Deposit |
| POST | `/transactions/accounts/{id}/withdraw` | Withdrawal |
| POST | `/transactions/{id}/reverse` | Reverse transaction |
| POST | `/transactions/{id}/approve` | Approve pending |
| GET | `/transactions/accounts/{id}` | Transaction history |
| GET | `/transactions/reference/{ref}` | Get by reference |

### Reports
| Method | Endpoint | Description |
|---|---|---|
| GET | `/reports/accounts/{id}/statement` | Account statement |
| GET | `/reports/trial-balance` | Trial balance |
| GET | `/reports/transactions/volume` | Volume summary |
| GET | `/reports/aml` | AML report |

---

## Configuration

Key environment variables:

| Variable | Default | Description |
|---|---|---|
| `DB_USERNAME` | `banking_user` | PostgreSQL username |
| `DB_PASSWORD` | `banking_pass` | PostgreSQL password |
| `REDIS_HOST` | `localhost` | Redis host |
| `REDIS_PASSWORD` | _(empty)_ | Redis password |
| `KAFKA_SERVERS` | `localhost:9092` | Kafka bootstrap servers |
| `JWT_SECRET` | _(required)_ | JWT signing secret (min 256-bit) |
| `SSL_KEYSTORE_PASSWORD` | `changeit` | SSL keystore password |

---

## Monitoring

- **Prometheus**: `http://localhost:9090`
- **Grafana**: `http://localhost:3000` (admin/admin)
- **Kafka UI**: `http://localhost:8090`
- **Health**: `https://localhost:8443/actuator/health`
- **Metrics**: `https://localhost:8443/actuator/prometheus`

### Key Metrics
- `banking.transactions.completed` — Transaction throughput by type
- `banking.transaction.amount` — Transaction amount distribution
- `banking.accounts.created` — Account creation rate
- `banking.fraud.score` — Fraud score distribution
- `banking.fraud.alerts.triggered` — Fraud alert trigger rate
- `banking.auth.success` / `banking.auth.failed` — Auth metrics

---

## License

Proprietary — Enterprise Banking Platform © 2024

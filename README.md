# Banking Transaction Monitoring & Fraud Detection System

A full-stack **Banking Transaction Monitoring & Fraud Detection System** built around a runnable **MySQL 8.0+** core (`bank_fraud_detection.sql`) and a **Spring Boot 3 + Interactive Web SOC Dashboard** (`NexaBank Fraud Monitoring`).

> **Why Banking?** Banking, Financial Services, and Insurance (BFSI) and Healthcare are among Cognizant's largest enterprise verticals. This project brings together database design, triggers, ACID stored procedures, window functions, indexing (`EXPLAIN`), and a live investigator dashboard in one cohesive banking story.

---

## Key Features

### 1. Relational Schema & Constraints (MySQL 8.0+)
- **6 Tables**: `branches`, `customers`, `accounts`, `transactions`, `fraud_alerts`, `balance_audit`.
- **Integrity**: Primary keys, foreign keys, `CHECK` constraints (`balance >= 0`, `amount > 0`), `UNIQUE` constraints (`email`, `phone`, `uq_txn_rule(txn_id, rule_name)`), and `ENUM` validation.
- **Performance Indexing**: Composite index `idx_txn_account_time(account_id, txn_time)` verified via `EXPLAIN`.

### 2. Real-Time Triggers & Audit Trail
- **`trg_high_value_alert`**: Raises a `HIGH` severity alert immediately when any outgoing `WITHDRAWAL` or `TRANSFER_OUT` is `>= ₹2,00,000`.
- **`trg_balance_audit`**: Automatically logs `(account_id, old_balance, new_balance, changed_at)` into `balance_audit` on every balance update.

### 3. Fraud Detection Engine (`sp_run_fraud_rules` + Add-On)
Idempotent (`INSERT IGNORE` + `UNIQUE(txn_id, rule_name)`) rules covering planted & live scenarios:
1. **`HIGH_VALUE_TXN` (`HIGH`)**: Outgoing `WITHDRAWAL` or `TRANSFER_OUT` `>= ₹2,00,000`.
2. **`RAPID_FIRE_TXNS` (`MEDIUM`)**: Velocity anomaly — 4 or more successful transactions on the same account within a 10-minute sliding window.
3. **`IMPOSSIBLE_TRAVEL` (`HIGH`)**: Geo-anomaly — city changes between consecutive successful transactions on the same account within 60 minutes (using `LAG()` window function).
4. **`KYC_PENDING_LARGE_TXN` (`MEDIUM`)**: Compliance rule — transaction `>= ₹1,00,000` on an account whose customer `kyc_status` is not `VERIFIED`.
5. **`MIDNIGHT_WITHDRAWAL` (`HIGH`)**: Custom Rule 5 (`sql/midnight_withdrawal_addon.sql`) — outgoing `WITHDRAWAL` or `TRANSFER_OUT` `>= ₹50,000` between `00:00` and `04:59`.

### 4. ACID Fund Transfer (`sp_transfer_funds`)
- Validates positive amount, distinct sender/receiver accounts, and `ACTIVE` account status.
- Acquires pessimistic row locks (`SELECT ... FOR UPDATE` / `LockModeType.PESSIMISTIC_WRITE`) in deterministic order to prevent race conditions and deadlocks.
- Records `FAILED` transaction attempts on insufficient balance without corrupting balances, and rolls back automatically on SQL errors.

### 5. Views & 10 SQL Analytics Queries (Q1–Q10)
- **`vw_account_risk`**: Aggregates alerts per account (`HIGH = 5 pts`, `MEDIUM = 3 pts`, `LOW = 1 pt`) and classifies accounts into `CRITICAL - freeze & investigate` (`>= 10`), `WATCHLIST` (`>= 5`), or `NORMAL`.
- **`vw_open_alerts`**: Investigator dashboard joining `fraud_alerts`, `transactions`, `accounts`, and `customers`.
- **Q1–Q10**: Branch performance, Top customers (`CTE + DENSE_RANK`), Monthly cash flow, Account ledger running net (`SUM() OVER`), Channel failure rates, Dormant accounts (`> 90` days inactive), Alert summary, Open alerts queue, Risk classification, and Peak hours distribution.

### 6. Spring Boot REST API & Interactive SOC Web UI
- **Investigator Queue**: Filter alerts by status/severity/rule, mark `REVIEWED` or `CLOSED`, or freeze critical accounts.
- **Account Risk & Dormancy**: View risk scores, KYC statuses, freeze/unfreeze accounts, and inspect dormant accounts.
- **Live Operations**: Execute ACID fund transfers (`sp_transfer_funds`) or simulate single transactions (Impossible Travel, Midnight Withdrawal, KYC Pending Large Txn) with one-click presets.
- **SQL Analytics & Audit Tabs**: Live views for Q1–Q10 and the `balance_audit` log.
- **Swagger / OpenAPI**: Interactive API explorer at `/swagger-ui.html`.

---

## Tech Stack

| Layer | Technology |
|---|---|
| Database (Standalone SQL) | MySQL 8.0+ / MariaDB 10.5+ |
| Backend | Java 17, Spring Boot 3.3.5, Spring Data JPA, Bean Validation, Springdoc OpenAPI |
| Embedded / Zero-Setup DB | H2 (`MODE=MySQL`) for instant local run & automated tests |
| Frontend | HTML5, CSS3, Vanilla JavaScript (served from Spring Boot static resources) |
| Container & Cloud Deploy | Docker, Docker Compose, Render (`render.yaml`) |

---

## Project Structure

```text
Fraud-Detection/
├── bank_fraud_detection.sql           # Complete runnable MySQL 8.0+ project (schema, triggers, SPs, views, Q1-Q10)
├── sql/
│   └── midnight_withdrawal_addon.sql  # Optional Rule 5 SQL script (00:00 - 04:59 high-value outflows)
├── src/
│   ├── main/
│   │   ├── java/com/nexabank/fraud/
│   │   │   ├── FraudDetectionApplication.java
│   │   │   ├── config/DataInitializer.java
│   │   │   ├── controller/FraudMonitoringController.java
│   │   │   ├── dto/
│   │   │   ├── exception/GlobalExceptionHandler.java
│   │   │   ├── model/
│   │   │   ├── repository/
│   │   │   └── service/
│   │   └── resources/
│   │       ├── application.properties        # Zero-setup H2 (MySQL compatibility mode)
│   │       ├── application-mysql.properties  # Production MySQL 8.0+ profile
│   │       └── static/                       # Interactive Fraud SOC Dashboard (HTML/CSS/JS)
│   └── test/java/com/nexabank/fraud/
│       └── FraudDetectionIntegrationTest.java
├── Dockerfile
├── docker-compose.yml
├── render.yaml
└── pom.xml
```

---

## How to Run

### Option 1: Standalone MySQL 8.0+ Script
Open MySQL Workbench or MySQL CLI and execute the full script:
```bash
mysql -u root -p < bank_fraud_detection.sql
```
Optional Rule 5 add-on:
```bash
mysql -u root -p < sql/midnight_withdrawal_addon.sql
```

### Option 2: Run the Full-Stack App Locally (Zero Setup with H2)
Requires **Java 17+** and **Maven 3.9+**:
```bash
mvn spring-boot:run
```
Then open:
- **Dashboard UI**: http://localhost:8081
- **Swagger API Docs**: http://localhost:8081/swagger-ui.html
- **Health Check**: http://localhost:8081/actuator/health

### Option 3: Run Spring Boot Connected to MySQL 8.0+
1. Initialize the MySQL database with `bank_fraud_detection.sql`.
2. Run with the `mysql` profile:
```bash
mvn spring-boot:run -Dspring-boot.run.profiles=mysql
```
Override connection settings with environment variables `MYSQL_URL`, `MYSQL_USER`, and `MYSQL_PASSWORD` as needed.

### Option 4: Run with Docker Compose (MySQL 8.0 + Spring Boot)
```bash
docker compose up --build
```

### Option 5: Deploy to Render (Cloud)
`render.yaml` and `Dockerfile` are preconfigured:
1. Push this repository to GitHub.
2. In **Render**, choose **New + -> Blueprint** (or **Web Service**) and connect this GitHub repo.
3. Render builds the Docker image and checks `/actuator/health` on port `8081`.
4. To attach an external managed MySQL instance in production, set `SPRING_PROFILES_ACTIVE=mysql`, `MYSQL_URL`, `MYSQL_USER`, and `MYSQL_PASSWORD` in Render environment variables.

---

## REST API Endpoints

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/dashboard` | KPI summary & alert breakdown |
| `GET` | `/api/alerts` | Investigator alerts queue (`?status=&severity=&rule=`) |
| `PATCH` | `/api/alerts/{alertId}/status` | Update alert status (`OPEN`, `REVIEWED`, `CLOSED`) |
| `POST` | `/api/fraud/run-rules` | Execute all 5 fraud detection rules idempotently |
| `GET` | `/api/accounts` | Account risk classification (`vw_account_risk` / Q9) |
| `PATCH` | `/api/accounts/{accountId}/status` | Freeze, activate, or close an account |
| `GET` | `/api/accounts/{accountId}/ledger` | Account running net ledger (Q4) |
| `POST` | `/api/transfers` | ACID fund transfer with row locking (`sp_transfer_funds`) |
| `POST` | `/api/transactions` | Record a deposit, withdrawal, or transfer |
| `GET` | `/api/branches` | Branch performance (Q1) |
| `GET` | `/api/analytics/top-customers` | Top customers via `DENSE_RANK` (Q2) |
| `GET` | `/api/analytics/monthly-cashflow` | Monthly inflow/outflow/net flow (Q3) |
| `GET` | `/api/analytics/channel-failures` | Failure rate by channel (Q5) |
| `GET` | `/api/analytics/dormant-accounts` | Dormant accounts `> 90` days (Q6) |
| `GET` | `/api/analytics/peak-hours` | Hourly volume & amount stats (Q10) |
| `GET` | `/api/audit` | Balance mutation audit trail |

---

## SQL Interview Prep Notes (Cognizant / BFSI)

- **Why `FOR UPDATE` in `sp_transfer_funds`?** Acquires a pessimistic write lock on the sender's account row inside the transaction so concurrent transfers cannot read a stale balance and double-spend/overdraw.
- **`INNER JOIN` vs `LEFT JOIN`**: `vw_account_risk` uses `LEFT JOIN` from `accounts` to `transactions` and `fraud_alerts` so accounts with zero transactions or zero alerts still appear with `risk_score = 0` instead of being dropped.
- **Window Functions vs `GROUP BY`**: `GROUP BY` collapses rows into one summary row per group; window functions (`LAG(...) OVER (...)`, `SUM(...) OVER (...)`, `DENSE_RANK() OVER (...)`) compute values across related rows while preserving each individual transaction row.
- **How `idx_txn_account_time(account_id, txn_time)` helps**: Lets MySQL seek directly to a single account's time range (`WHERE account_id = 4 AND txn_time >= '2026-11-01'`) instead of scanning the entire `transactions` table (verified with `EXPLAIN`).
- **What ACID means**: **Atomicity** (debit + credit succeed or fail together), **Consistency** (`CHECK (balance >= 0)` and valid states preserved), **Isolation** (`FOR UPDATE` prevents dirty/concurrent double-spends), **Durability** (committed transfers persist even on crash).

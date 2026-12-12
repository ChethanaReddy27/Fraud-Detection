-- =====================================================================
--  BANKING TRANSACTION MONITORING & FRAUD DETECTION SYSTEM
--  Database : MySQL 8.0+  (also runs on MariaDB 10.5+)
--  Concepts : DDL, constraints, FKs, indexes, triggers, stored
--             procedures, transactions (ACID), views, CTEs,
--             window functions, joins, aggregation, EXPLAIN
-- =====================================================================

DROP DATABASE IF EXISTS bank_fraud_db;
CREATE DATABASE bank_fraud_db;
USE bank_fraud_db;

-- =====================================================================
-- 1. SCHEMA
-- =====================================================================

CREATE TABLE branches (
    branch_id    INT PRIMARY KEY AUTO_INCREMENT,
    branch_name  VARCHAR(50) NOT NULL,
    city         VARCHAR(50) NOT NULL
);

CREATE TABLE customers (
    customer_id  INT PRIMARY KEY AUTO_INCREMENT,
    full_name    VARCHAR(100) NOT NULL,
    email        VARCHAR(100) NOT NULL UNIQUE,
    phone        CHAR(10)     NOT NULL UNIQUE,
    city         VARCHAR(50),
    kyc_status   ENUM('VERIFIED','PENDING','REJECTED') NOT NULL DEFAULT 'PENDING',
    joined_date  DATE NOT NULL
);

CREATE TABLE accounts (
    account_id    INT PRIMARY KEY AUTO_INCREMENT,
    customer_id   INT NOT NULL,
    branch_id     INT NOT NULL,
    account_type  ENUM('SAVINGS','CURRENT','SALARY') NOT NULL,
    balance       DECIMAL(15,2) NOT NULL DEFAULT 0 CHECK (balance >= 0),
    status        ENUM('ACTIVE','FROZEN','CLOSED') NOT NULL DEFAULT 'ACTIVE',
    opened_date   DATE NOT NULL,
    FOREIGN KEY (customer_id) REFERENCES customers(customer_id),
    FOREIGN KEY (branch_id)   REFERENCES branches(branch_id)
);

CREATE TABLE transactions (
    txn_id      INT PRIMARY KEY AUTO_INCREMENT,
    account_id  INT NOT NULL,
    txn_type    ENUM('DEPOSIT','WITHDRAWAL','TRANSFER_IN','TRANSFER_OUT') NOT NULL,
    amount      DECIMAL(15,2) NOT NULL CHECK (amount > 0),
    txn_time    DATETIME NOT NULL,
    channel     ENUM('ATM','UPI','NETBANKING','BRANCH','POS') NOT NULL,
    city        VARCHAR(50) NOT NULL,
    status      ENUM('SUCCESS','FAILED') NOT NULL DEFAULT 'SUCCESS',
    FOREIGN KEY (account_id) REFERENCES accounts(account_id),
    INDEX idx_txn_account_time (account_id, txn_time)   -- speeds up per-account time-range queries
);

CREATE TABLE fraud_alerts (
    alert_id       INT PRIMARY KEY AUTO_INCREMENT,
    txn_id         INT NOT NULL,
    rule_name      VARCHAR(50) NOT NULL,
    severity       ENUM('LOW','MEDIUM','HIGH') NOT NULL,   -- ENUM order: LOW < MEDIUM < HIGH
    created_at     DATETIME DEFAULT CURRENT_TIMESTAMP,
    review_status  ENUM('OPEN','REVIEWED','CLOSED') DEFAULT 'OPEN',
    FOREIGN KEY (txn_id) REFERENCES transactions(txn_id),
    UNIQUE KEY uq_txn_rule (txn_id, rule_name)             -- same rule never alerts twice on a txn
);

CREATE TABLE balance_audit (
    audit_id     INT PRIMARY KEY AUTO_INCREMENT,
    account_id   INT NOT NULL,
    old_balance  DECIMAL(15,2),
    new_balance  DECIMAL(15,2),
    changed_at   DATETIME DEFAULT CURRENT_TIMESTAMP
);

-- =====================================================================
-- 2. TRIGGERS
-- =====================================================================
DELIMITER //

-- Rule 1 (real-time): any outgoing transaction >= 2,00,000 raises a HIGH alert
CREATE TRIGGER trg_high_value_alert
AFTER INSERT ON transactions
FOR EACH ROW
BEGIN
    IF NEW.amount >= 200000
       AND NEW.status = 'SUCCESS'
       AND NEW.txn_type IN ('WITHDRAWAL','TRANSFER_OUT') THEN
        INSERT INTO fraud_alerts (txn_id, rule_name, severity)
        VALUES (NEW.txn_id, 'HIGH_VALUE_TXN', 'HIGH');
    END IF;
END //

-- Audit trail: every balance change is logged automatically
CREATE TRIGGER trg_balance_audit
AFTER UPDATE ON accounts
FOR EACH ROW
BEGIN
    IF OLD.balance <> NEW.balance THEN
        INSERT INTO balance_audit (account_id, old_balance, new_balance)
        VALUES (NEW.account_id, OLD.balance, NEW.balance);
    END IF;
END //

DELIMITER ;

-- =====================================================================
-- 3. SAMPLE DATA
-- =====================================================================

INSERT INTO branches (branch_name, city) VALUES
('Hyderabad Main',   'Hyderabad'),
('Banjara Hills',    'Hyderabad'),
('Chennai Central',  'Chennai'),
('Bengaluru MG Road','Bengaluru'),
('Mumbai Fort',      'Mumbai');

INSERT INTO customers (full_name, email, phone, city, kyc_status, joined_date) VALUES
('Ravi Kumar',      'ravi.kumar@mail.com',  '9000000001', 'Hyderabad', 'VERIFIED', '2023-02-14'),
('Anjali Sharma',   'anjali.s@mail.com',    '9000000002', 'Hyderabad', 'VERIFIED', '2023-05-20'),
('Suresh Reddy',    'suresh.r@mail.com',    '9000000003', 'Chennai',   'VERIFIED', '2022-11-03'),
('Priya Nair',      'priya.n@mail.com',     '9000000004', 'Bengaluru', 'VERIFIED', '2024-01-09'),
('Mohammed Irfan',  'irfan.m@mail.com',     '9000000005', 'Mumbai',    'PENDING',  '2025-06-30'),
('Kavya Iyer',      'kavya.i@mail.com',     '9000000006', 'Chennai',   'VERIFIED', '2024-08-18'),
('Vikram Singh',    'vikram.s@mail.com',    '9000000007', 'Mumbai',    'PENDING',  '2025-03-12'),
('Deepa Menon',     'deepa.m@mail.com',     '9000000008', 'Bengaluru', 'VERIFIED', '2023-09-25');

INSERT INTO accounts (customer_id, branch_id, account_type, balance, status, opened_date) VALUES
(1, 1, 'SAVINGS', 150000, 'ACTIVE', '2023-02-14'),   -- account 1
(1, 2, 'CURRENT', 480000, 'ACTIVE', '2023-03-01'),   -- account 2
(2, 2, 'SALARY',   62000, 'ACTIVE', '2023-05-20'),   -- account 3
(3, 3, 'SAVINGS', 920000, 'ACTIVE', '2022-11-03'),   -- account 4
(4, 4, 'SAVINGS',  75000, 'ACTIVE', '2024-01-09'),   -- account 5
(5, 5, 'CURRENT', 310000, 'ACTIVE', '2025-06-30'),   -- account 6 (KYC pending)
(6, 3, 'SALARY',   45000, 'ACTIVE', '2024-08-18'),   -- account 7
(7, 5, 'SAVINGS',   8000, 'ACTIVE', '2025-03-12'),   -- account 8 (dormant)
(8, 4, 'SAVINGS', 210000, 'ACTIVE', '2023-09-25'),   -- account 9
(2, 1, 'SAVINGS',  30000, 'ACTIVE', '2024-02-02');   -- account 10 (dormant)

INSERT INTO transactions (account_id, txn_type, amount, txn_time, channel, city, status) VALUES
-- Dormant accounts (last activity in August)
(10,'DEPOSIT',      30000,'2026-08-10 10:00:00','BRANCH',    'Hyderabad','SUCCESS'),
(8, 'DEPOSIT',       8000,'2026-08-20 11:00:00','BRANCH',    'Mumbai',   'SUCCESS'),
-- October: normal activity
(1, 'DEPOSIT',      85000,'2026-10-01 10:00:00','NETBANKING','Hyderabad','SUCCESS'),
(3, 'DEPOSIT',      62000,'2026-10-01 09:00:00','NETBANKING','Hyderabad','SUCCESS'),
(5, 'DEPOSIT',      50000,'2026-10-01 10:30:00','NETBANKING','Bengaluru','SUCCESS'),
(7, 'DEPOSIT',      45000,'2026-10-01 09:30:00','NETBANKING','Chennai',  'SUCCESS'),
(2, 'DEPOSIT',     200000,'2026-10-02 10:15:00','NETBANKING','Hyderabad','SUCCESS'),
(4, 'DEPOSIT',     300000,'2026-10-02 11:00:00','BRANCH',    'Chennai',  'SUCCESS'),
(9, 'DEPOSIT',     100000,'2026-10-03 11:15:00','BRANCH',    'Bengaluru','SUCCESS'),
(1, 'WITHDRAWAL',    5000,'2026-10-03 18:20:00','ATM',       'Hyderabad','SUCCESS'),
(3, 'WITHDRAWAL',   10000,'2026-10-04 12:30:00','ATM',       'Hyderabad','SUCCESS'),
(1, 'TRANSFER_OUT', 12000,'2026-10-05 20:10:00','UPI',       'Hyderabad','SUCCESS'),
(4, 'WITHDRAWAL',   25000,'2026-10-08 15:00:00','ATM',       'Chennai',  'SUCCESS'),
(3, 'TRANSFER_OUT',  3500,'2026-10-10 19:45:00','UPI',       'Hyderabad','SUCCESS'),
(5, 'WITHDRAWAL',    8000,'2026-10-12 17:00:00','ATM',       'Bengaluru','SUCCESS'),
(7, 'TRANSFER_OUT',  2000,'2026-10-15 21:00:00','UPI',       'Chennai',  'SUCCESS'),
(9, 'WITHDRAWAL',   15000,'2026-10-18 13:00:00','ATM',       'Bengaluru','SUCCESS'),
(6, 'DEPOSIT',     500000,'2026-10-20 12:00:00','BRANCH',    'Mumbai',   'SUCCESS'),
-- November: normal activity + a few failed transactions
(1, 'DEPOSIT',      85000,'2026-11-01 10:05:00','NETBANKING','Hyderabad','SUCCESS'),
(3, 'DEPOSIT',      62000,'2026-11-01 09:10:00','NETBANKING','Hyderabad','SUCCESS'),
(5, 'DEPOSIT',      50000,'2026-11-01 10:40:00','NETBANKING','Bengaluru','SUCCESS'),
(7, 'DEPOSIT',      45000,'2026-11-01 09:35:00','NETBANKING','Chennai',  'SUCCESS'),
(1, 'WITHDRAWAL',    7000,'2026-11-04 18:00:00','ATM',       'Hyderabad','SUCCESS'),
(2, 'WITHDRAWAL',   20000,'2026-11-05 12:00:00','ATM',       'Hyderabad','SUCCESS'),
(4, 'WITHDRAWAL',   40000,'2026-11-06 14:00:00','ATM',       'Chennai',  'SUCCESS'),
(9, 'WITHDRAWAL',   20000,'2026-11-10 12:00:00','ATM',       'Bengaluru','SUCCESS'),
(9, 'TRANSFER_OUT', 50000,'2026-11-12 19:30:00','UPI',       'Bengaluru','FAILED'),
(5, 'WITHDRAWAL',   90000,'2026-11-15 11:00:00','ATM',       'Bengaluru','FAILED'),
(3, 'TRANSFER_OUT',  4000,'2026-11-18 20:00:00','UPI',       'Hyderabad','FAILED'),
-- SCENARIO A: high-value outflows (trigger fires on insert)
(4, 'TRANSFER_OUT',450000,'2026-11-20 02:15:00','NETBANKING','Chennai',  'SUCCESS'),
(6, 'WITHDRAWAL',  250000,'2026-11-21 23:50:00','BRANCH',    'Mumbai',   'SUCCESS'),
-- SCENARIO B: rapid-fire UPI transfers just under 10,000 (account 2)
(2, 'TRANSFER_OUT',  9900,'2026-11-22 14:00:10','UPI',       'Hyderabad','SUCCESS'),
(2, 'TRANSFER_OUT',  9900,'2026-11-22 14:02:30','UPI',       'Hyderabad','SUCCESS'),
(2, 'TRANSFER_OUT',  9900,'2026-11-22 14:04:45','UPI',       'Hyderabad','SUCCESS'),
(2, 'TRANSFER_OUT',  9900,'2026-11-22 14:06:20','UPI',       'Hyderabad','SUCCESS'),
(2, 'TRANSFER_OUT',  9900,'2026-11-22 14:08:00','UPI',       'Hyderabad','SUCCESS'),
-- SCENARIO C: impossible travel (Bengaluru -> Mumbai in 40 minutes, account 9)
(9, 'WITHDRAWAL',   10000,'2026-11-25 10:00:00','ATM',       'Bengaluru','SUCCESS'),
(9, 'WITHDRAWAL',   10000,'2026-11-25 10:40:00','ATM',       'Mumbai',   'SUCCESS');

-- =====================================================================
-- 4. FRAUD DETECTION ENGINE (batch rules)
--    INSERT IGNORE + UNIQUE(txn_id, rule_name) makes it safe to re-run.
-- =====================================================================
DELIMITER //

CREATE PROCEDURE sp_run_fraud_rules()
BEGIN
    -- Rule 2: VELOCITY - 4 or more successful txns within a 10-minute window
    --         (alert fires on the 4th and later transactions, like a real-time system)
    INSERT IGNORE INTO fraud_alerts (txn_id, rule_name, severity)
    SELECT t1.txn_id, 'RAPID_FIRE_TXNS', 'MEDIUM'
    FROM transactions t1
    JOIN transactions t2
      ON  t2.account_id = t1.account_id
      AND t2.txn_time BETWEEN t1.txn_time - INTERVAL 10 MINUTE AND t1.txn_time
      AND t2.status = 'SUCCESS'
    WHERE t1.status = 'SUCCESS'
    GROUP BY t1.txn_id
    HAVING COUNT(*) >= 4;

    -- Rule 3: IMPOSSIBLE TRAVEL - city changed within 60 minutes (uses LAG window function)
    INSERT IGNORE INTO fraud_alerts (txn_id, rule_name, severity)
    SELECT x.txn_id, 'IMPOSSIBLE_TRAVEL', 'HIGH'
    FROM (
        SELECT txn_id, city, txn_time,
               LAG(city)     OVER w AS prev_city,
               LAG(txn_time) OVER w AS prev_time
        FROM transactions
        WHERE status = 'SUCCESS'
        WINDOW w AS (PARTITION BY account_id ORDER BY txn_time, txn_id)
    ) x
    WHERE x.prev_city IS NOT NULL
      AND x.city <> x.prev_city
      AND TIMESTAMPDIFF(MINUTE, x.prev_time, x.txn_time) <= 60;

    -- Rule 4: COMPLIANCE - large transaction (>= 1,00,000) on an account whose KYC is not verified
    INSERT IGNORE INTO fraud_alerts (txn_id, rule_name, severity)
    SELECT t.txn_id, 'KYC_PENDING_LARGE_TXN', 'MEDIUM'
    FROM transactions t
    JOIN accounts  a ON a.account_id  = t.account_id
    JOIN customers c ON c.customer_id = a.customer_id
    WHERE c.kyc_status <> 'VERIFIED'
      AND t.amount >= 100000
      AND t.status = 'SUCCESS';
END //

-- =====================================================================
-- 5. FUND TRANSFER PROCEDURE (ACID transaction with validation)
-- =====================================================================
CREATE PROCEDURE sp_transfer_funds(
    IN p_from    INT,
    IN p_to      INT,
    IN p_amount  DECIMAL(15,2),
    IN p_channel VARCHAR(20),
    IN p_city    VARCHAR(50)
)
BEGIN
    DECLARE v_balance    DECIMAL(15,2);
    DECLARE v_from_state VARCHAR(10);
    DECLARE v_to_state   VARCHAR(10);

    -- Any error -> undo everything and pass the error to the caller
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    IF p_amount <= 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Amount must be greater than zero';
    END IF;
    IF p_from = p_to THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Cannot transfer to the same account';
    END IF;

    START TRANSACTION;

    -- Lock the sender row so two parallel transfers cannot overdraw the account
    SELECT balance, status INTO v_balance, v_from_state
    FROM accounts WHERE account_id = p_from FOR UPDATE;

    SELECT status INTO v_to_state
    FROM accounts WHERE account_id = p_to;

    IF v_from_state IS NULL OR v_from_state <> 'ACTIVE' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Sender account not found or not active';
    END IF;
    IF v_to_state IS NULL OR v_to_state <> 'ACTIVE' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Receiver account not found or not active';
    END IF;

    IF v_balance < p_amount THEN
        -- Record the failed attempt (useful for analytics), then stop
        INSERT INTO transactions (account_id, txn_type, amount, txn_time, channel, city, status)
        VALUES (p_from, 'TRANSFER_OUT', p_amount, NOW(), p_channel, p_city, 'FAILED');
        COMMIT;
        SELECT 'FAILED: insufficient balance' AS result;
    ELSE
        UPDATE accounts SET balance = balance - p_amount WHERE account_id = p_from;
        UPDATE accounts SET balance = balance + p_amount WHERE account_id = p_to;

        INSERT INTO transactions (account_id, txn_type, amount, txn_time, channel, city, status)
        VALUES (p_from, 'TRANSFER_OUT', p_amount, NOW(), p_channel, p_city, 'SUCCESS'),
               (p_to,   'TRANSFER_IN',  p_amount, NOW(), p_channel, p_city, 'SUCCESS');
        COMMIT;
        SELECT 'SUCCESS' AS result;
    END IF;
END //

DELIMITER ;

-- Run the batch rules on the sample data
CALL sp_run_fraud_rules();

-- =====================================================================
-- 6. VIEWS
-- =====================================================================

-- Risk score per account: HIGH = 5 pts, MEDIUM = 3 pts, LOW = 1 pt
CREATE OR REPLACE VIEW vw_account_risk AS
SELECT a.account_id,
       c.full_name,
       a.account_type,
       a.balance,
       COUNT(f.alert_id) AS total_alerts,
       COALESCE(SUM(CASE WHEN f.alert_id IS NULL    THEN 0
                         WHEN f.severity = 'HIGH'   THEN 5
                         WHEN f.severity = 'MEDIUM' THEN 3
                         ELSE 1 END), 0) AS risk_score
FROM accounts a
JOIN customers c          ON c.customer_id = a.customer_id
LEFT JOIN transactions t  ON t.account_id  = a.account_id
LEFT JOIN fraud_alerts f  ON f.txn_id      = t.txn_id
GROUP BY a.account_id, c.full_name, a.account_type, a.balance;

-- Investigator's dashboard: every open alert with full context
CREATE OR REPLACE VIEW vw_open_alerts AS
SELECT f.alert_id, f.rule_name, f.severity, f.review_status,
       c.full_name, a.account_id, t.txn_type, t.amount, t.channel, t.city, t.txn_time
FROM fraud_alerts f
JOIN transactions t ON t.txn_id      = f.txn_id
JOIN accounts a     ON a.account_id  = t.account_id
JOIN customers c    ON c.customer_id = a.customer_id
WHERE f.review_status = 'OPEN';

-- =====================================================================
-- 7. ANALYTICS QUERIES
-- =====================================================================

-- Q1. Branch performance: accounts and total deposits per branch
SELECT b.branch_name, b.city,
       COUNT(a.account_id)         AS active_accounts,
       COALESCE(SUM(a.balance), 0) AS total_balance
FROM branches b
LEFT JOIN accounts a ON a.branch_id = b.branch_id AND a.status = 'ACTIVE'
GROUP BY b.branch_id, b.branch_name, b.city
ORDER BY total_balance DESC;

-- Q2. Top 3 customers by total balance (CTE + DENSE_RANK)
WITH customer_wealth AS (
    SELECT c.customer_id, c.full_name, SUM(a.balance) AS total_balance,
           DENSE_RANK() OVER (ORDER BY SUM(a.balance) DESC) AS rnk
    FROM customers c
    JOIN accounts a ON a.customer_id = c.customer_id
    GROUP BY c.customer_id, c.full_name
)
SELECT rnk, full_name, total_balance
FROM customer_wealth
WHERE rnk <= 3
ORDER BY rnk;

-- Q3. Monthly cash flow (inflow vs outflow vs net)
SELECT DATE_FORMAT(txn_time, '%Y-%m') AS month,
       COUNT(*) AS txn_count,
       SUM(CASE WHEN txn_type IN ('DEPOSIT','TRANSFER_IN')      THEN amount ELSE 0 END) AS inflow,
       SUM(CASE WHEN txn_type IN ('WITHDRAWAL','TRANSFER_OUT')  THEN amount ELSE 0 END) AS outflow,
       SUM(CASE WHEN txn_type IN ('DEPOSIT','TRANSFER_IN')      THEN amount ELSE -amount END) AS net_flow
FROM transactions
WHERE status = 'SUCCESS'
GROUP BY DATE_FORMAT(txn_time, '%Y-%m')
ORDER BY month;

-- Q4. Account ledger with running net movement (window function), account 1
SELECT txn_id, txn_time, txn_type, amount,
       SUM(CASE WHEN txn_type IN ('DEPOSIT','TRANSFER_IN') THEN amount ELSE -amount END)
           OVER (ORDER BY txn_time, txn_id) AS running_net
FROM transactions
WHERE account_id = 1 AND status = 'SUCCESS'
ORDER BY txn_time, txn_id;

-- Q5. Failure rate by channel (which channel has reliability problems?)
SELECT channel,
       COUNT(*)                                        AS total_txns,
       SUM(status = 'FAILED')                          AS failed_txns,
       ROUND(100 * SUM(status = 'FAILED') / COUNT(*), 2) AS failure_pct
FROM transactions
GROUP BY channel
ORDER BY failure_pct DESC;

-- Q6. Dormant accounts: no transaction in the 90 days before the latest data point
SELECT a.account_id, c.full_name, a.balance,
       MAX(t.txn_time) AS last_txn,
       DATEDIFF((SELECT MAX(txn_time) FROM transactions), MAX(t.txn_time)) AS days_inactive
FROM accounts a
JOIN customers c         ON c.customer_id = a.customer_id
LEFT JOIN transactions t ON t.account_id  = a.account_id
GROUP BY a.account_id, c.full_name, a.balance
HAVING days_inactive > 90
ORDER BY days_inactive DESC;

-- Q7. Fraud alerts summary by rule and severity
SELECT rule_name, severity, COUNT(*) AS alerts
FROM fraud_alerts
GROUP BY rule_name, severity
ORDER BY severity DESC, alerts DESC;

-- Q8. Investigator dashboard: open alerts, highest severity first
SELECT * FROM vw_open_alerts
ORDER BY severity DESC, txn_time DESC;

-- Q9. Account risk classification
SELECT account_id, full_name, total_alerts, risk_score,
       CASE WHEN risk_score >= 10 THEN 'CRITICAL - freeze & investigate'
            WHEN risk_score >= 5  THEN 'WATCHLIST'
            ELSE 'NORMAL' END AS risk_level
FROM vw_account_risk
ORDER BY risk_score DESC;

-- Q10. Peak hours: when do most transactions happen? (spot unusual night activity)
SELECT HOUR(txn_time) AS hour_of_day,
       COUNT(*)       AS txn_count,
       SUM(amount)    AS total_amount
FROM transactions
WHERE status = 'SUCCESS'
GROUP BY HOUR(txn_time)
ORDER BY hour_of_day;

-- =====================================================================
-- 8. PERFORMANCE: prove the index helps
-- =====================================================================
-- Look at the "key" column: it should show idx_txn_account_time
EXPLAIN SELECT * FROM transactions
WHERE account_id = 4 AND txn_time >= '2026-11-01';

-- =====================================================================
-- 9. LIVE DEMO of the transfer procedure (run last: it uses NOW())
-- =====================================================================
CALL sp_transfer_funds(1, 3, 20000, 'UPI', 'Hyderabad');     -- succeeds
CALL sp_transfer_funds(8, 1, 999999, 'UPI', 'Mumbai');       -- fails: insufficient balance
-- CALL sp_transfer_funds(1, 1, 500, 'UPI', 'Hyderabad');    -- raises an error: same account

-- The audit trigger recorded both balance changes from the successful transfer
SELECT * FROM balance_audit;

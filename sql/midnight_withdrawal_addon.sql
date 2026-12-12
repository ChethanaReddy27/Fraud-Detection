-- Optional Rule 5 add-on for MySQL 8.0+:
-- Flags outgoing withdrawals or transfers >= 50,000 occurring between 00:00 and 04:59.
USE bank_fraud_db;

INSERT IGNORE INTO fraud_alerts (txn_id, rule_name, severity)
SELECT txn_id, 'MIDNIGHT_WITHDRAWAL', 'HIGH'
FROM transactions
WHERE status = 'SUCCESS'
  AND txn_type IN ('WITHDRAWAL', 'TRANSFER_OUT')
  AND amount >= 50000
  AND HOUR(txn_time) BETWEEN 0 AND 4;

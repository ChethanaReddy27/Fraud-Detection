package com.nexabank.fraud.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nexabank.fraud.dto.AnalyticsDtos.FraudEngineRunResult;
import com.nexabank.fraud.model.AlertSeverity;
import com.nexabank.fraud.model.BankTransaction;
import com.nexabank.fraud.model.FraudAlert;
import com.nexabank.fraud.model.KycStatus;
import com.nexabank.fraud.model.TransactionStatus;
import com.nexabank.fraud.model.TransactionType;
import com.nexabank.fraud.repository.BankTransactionRepository;
import com.nexabank.fraud.repository.FraudAlertRepository;

@Service
public class FraudRuleService {

    public static final String RULE_HIGH_VALUE = "HIGH_VALUE_TXN";
    public static final String RULE_RAPID_FIRE = "RAPID_FIRE_TXNS";
    public static final String RULE_IMPOSSIBLE_TRAVEL = "IMPOSSIBLE_TRAVEL";
    public static final String RULE_KYC_PENDING_LARGE = "KYC_PENDING_LARGE_TXN";
    public static final String RULE_MIDNIGHT_WITHDRAWAL = "MIDNIGHT_WITHDRAWAL";

    private static final BigDecimal HIGH_VALUE_THRESHOLD = new BigDecimal("200000.00");
    private static final BigDecimal KYC_LARGE_THRESHOLD = new BigDecimal("100000.00");
    private static final BigDecimal MIDNIGHT_THRESHOLD = new BigDecimal("50000.00");

    private final BankTransactionRepository transactionRepository;
    private final FraudAlertRepository fraudAlertRepository;

    public FraudRuleService(BankTransactionRepository transactionRepository,
                            FraudAlertRepository fraudAlertRepository) {
        this.transactionRepository = transactionRepository;
        this.fraudAlertRepository = fraudAlertRepository;
    }

    /**
     * Runs all fraud detection rules (Rules 1-5) idempotently across successful transactions.
     * Safe to invoke repeatedly thanks to the unique (txn_id, rule_name) constraint.
     */
    @Transactional
    public FraudEngineRunResult runAllRules() {
        List<BankTransaction> orderedSuccessTxns = transactionRepository.findAllOrderedWithAccountAndCustomer()
                .stream()
                .filter(t -> t.getStatus() == TransactionStatus.SUCCESS)
                .toList();

        Set<String> existingKeys = fraudAlertRepository.findAll().stream()
                .map(a -> key(a.getTransaction().getTxnId(), a.getRuleName()))
                .collect(Collectors.toCollection(HashSet::new));

        List<FraudAlert> toCreate = new ArrayList<>();

        Integer currentAccountId = null;
        Deque<BankTransaction> tenMinuteWindow = new ArrayDeque<>();
        BankTransaction previousTxn = null;

        for (BankTransaction txn : orderedSuccessTxns) {
            Integer accountId = txn.getAccount().getAccountId();
            if (!accountId.equals(currentAccountId)) {
                currentAccountId = accountId;
                tenMinuteWindow.clear();
                previousTxn = null;
            }

            // Rule 1: High-value outgoing transaction (>= 2,00,000)
            if (isOutgoing(txn.getTxnType()) && txn.getAmount().compareTo(HIGH_VALUE_THRESHOLD) >= 0) {
                queueAlert(txn, RULE_HIGH_VALUE, AlertSeverity.HIGH, existingKeys, toCreate);
            }

            // Rule 2: Velocity - 4 or more successful txns within a 10-minute sliding window
            LocalDateTime windowStart = txn.getTxnTime().minusMinutes(10);
            while (!tenMinuteWindow.isEmpty() && tenMinuteWindow.peekFirst().getTxnTime().isBefore(windowStart)) {
                tenMinuteWindow.pollFirst();
            }
            tenMinuteWindow.addLast(txn);
            if (tenMinuteWindow.size() >= 4) {
                queueAlert(txn, RULE_RAPID_FIRE, AlertSeverity.MEDIUM, existingKeys, toCreate);
            }

            // Rule 3: Impossible travel - city change within 60 minutes (LAG equivalent)
            if (previousTxn != null
                    && !previousTxn.getCity().equalsIgnoreCase(txn.getCity())
                    && Duration.between(previousTxn.getTxnTime(), txn.getTxnTime()).toMinutes() <= 60) {
                queueAlert(txn, RULE_IMPOSSIBLE_TRAVEL, AlertSeverity.HIGH, existingKeys, toCreate);
            }

            // Rule 4: Compliance - large transaction (>= 1,00,000) on unverified KYC customer
            if (txn.getAccount().getCustomer().getKycStatus() != KycStatus.VERIFIED
                    && txn.getAmount().compareTo(KYC_LARGE_THRESHOLD) >= 0) {
                queueAlert(txn, RULE_KYC_PENDING_LARGE, AlertSeverity.MEDIUM, existingKeys, toCreate);
            }

            // Rule 5: Midnight withdrawal / transfer_out (>= 50,000 between 00:00 and 04:59)
            int hour = txn.getTxnTime().getHour();
            if (isOutgoing(txn.getTxnType())
                    && txn.getAmount().compareTo(MIDNIGHT_THRESHOLD) >= 0
                    && hour >= 0 && hour <= 4) {
                queueAlert(txn, RULE_MIDNIGHT_WITHDRAWAL, AlertSeverity.HIGH, existingKeys, toCreate);
            }

            previousTxn = txn;
        }

        if (!toCreate.isEmpty()) {
            fraudAlertRepository.saveAll(toCreate);
        }

        List<FraudAlert> allAlerts = fraudAlertRepository.findAll();
        Map<String, Long> byRule = allAlerts.stream()
                .collect(Collectors.groupingBy(
                        FraudAlert::getRuleName,
                        LinkedHashMap::new,
                        Collectors.counting()));

        return new FraudEngineRunResult(allAlerts.size(), toCreate.size(), byRule);
    }

    private void queueAlert(BankTransaction txn, String ruleName, AlertSeverity severity,
                            Set<String> existingKeys, List<FraudAlert> toCreate) {
        String k = key(txn.getTxnId(), ruleName);
        if (existingKeys.add(k)) {
            toCreate.add(new FraudAlert(txn, ruleName, severity));
        }
    }

    private boolean isOutgoing(TransactionType type) {
        return type == TransactionType.WITHDRAWAL || type == TransactionType.TRANSFER_OUT;
    }

    private String key(Integer txnId, String ruleName) {
        return txnId + ":" + ruleName;
    }
}

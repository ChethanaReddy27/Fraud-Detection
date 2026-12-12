package com.nexabank.fraud.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.nexabank.fraud.model.AlertSeverity;
import com.nexabank.fraud.model.Channel;
import com.nexabank.fraud.model.ReviewStatus;
import com.nexabank.fraud.model.TransactionType;

public record AlertView(
        Integer alertId,
        String ruleName,
        AlertSeverity severity,
        ReviewStatus reviewStatus,
        String fullName,
        Integer accountId,
        Integer txnId,
        TransactionType txnType,
        BigDecimal amount,
        Channel channel,
        String city,
        LocalDateTime txnTime) {
}

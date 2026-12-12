package com.nexabank.fraud.dto;

import java.math.BigDecimal;

import com.nexabank.fraud.model.AccountStatus;
import com.nexabank.fraud.model.AccountType;
import com.nexabank.fraud.model.KycStatus;

public record AccountRiskView(
        Integer accountId,
        String fullName,
        String branchName,
        AccountType accountType,
        AccountStatus status,
        KycStatus kycStatus,
        BigDecimal balance,
        long totalAlerts,
        long riskScore,
        String riskLevel) {
}

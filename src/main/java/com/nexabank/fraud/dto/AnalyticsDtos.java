package com.nexabank.fraud.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import com.nexabank.fraud.model.AlertSeverity;
import com.nexabank.fraud.model.Channel;
import com.nexabank.fraud.model.KycStatus;
import com.nexabank.fraud.model.TransactionStatus;
import com.nexabank.fraud.model.TransactionType;

public final class AnalyticsDtos {

    private AnalyticsDtos() { }

    public record DashboardSummary(
            BigDecimal totalBalance,
            long activeAccounts,
            long frozenAccounts,
            long totalTransactions,
            long failedTransactions,
            double failureRatePct,
            long openAlerts,
            long highSeverityOpenAlerts,
            long criticalAccounts,
            List<RuleAlertSummary> alertsByRule) {
    }

    public record RuleAlertSummary(
            String ruleName,
            AlertSeverity severity,
            long count) {
    }

    public record FraudEngineRunResult(
            int totalAlertsNow,
            int newAlertsCreated,
            Map<String, Long> alertsByRule) {
    }

    public record BranchPerformance(
            Integer branchId,
            String branchName,
            String city,
            long activeAccounts,
            BigDecimal totalBalance) {
    }

    public record TopCustomerWealth(
            int rank,
            Integer customerId,
            String fullName,
            String city,
            KycStatus kycStatus,
            BigDecimal totalBalance) {
    }

    public record MonthlyCashFlow(
            String month,
            long txnCount,
            BigDecimal inflow,
            BigDecimal outflow,
            BigDecimal netFlow) {
    }

    public record AccountLedgerRow(
            Integer txnId,
            LocalDateTime txnTime,
            TransactionType txnType,
            BigDecimal amount,
            Channel channel,
            String city,
            BigDecimal runningNet) {
    }

    public record ChannelFailureRate(
            Channel channel,
            long totalTxns,
            long failedTxns,
            double failurePct) {
    }

    public record DormantAccount(
            Integer accountId,
            String fullName,
            BigDecimal balance,
            LocalDateTime lastTxn,
            long daysInactive) {
    }

    public record PeakHourStat(
            int hourOfDay,
            long txnCount,
            BigDecimal totalAmount) {
    }

    public record TransactionView(
            Integer txnId,
            Integer accountId,
            String fullName,
            TransactionType txnType,
            BigDecimal amount,
            LocalDateTime txnTime,
            Channel channel,
            String city,
            TransactionStatus status) {
    }

    public record CustomerSummary(
            Integer customerId,
            String fullName,
            String email,
            String phone,
            String city,
            KycStatus kycStatus,
            LocalDate joinedDate) {
    }

    public record TransactionResultResponse(
            String result,
            Integer txnId,
            Integer accountId,
            TransactionType txnType,
            BigDecimal amount,
            BigDecimal balanceAfter,
            int alertsTriggered,
            LocalDateTime timestamp) {
    }
}

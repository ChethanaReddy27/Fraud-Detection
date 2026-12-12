package com.nexabank.fraud.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.nexabank.fraud.dto.AccountRiskView;
import com.nexabank.fraud.dto.AlertView;
import com.nexabank.fraud.dto.AnalyticsDtos.AccountLedgerRow;
import com.nexabank.fraud.dto.AnalyticsDtos.BranchPerformance;
import com.nexabank.fraud.dto.AnalyticsDtos.ChannelFailureRate;
import com.nexabank.fraud.dto.AnalyticsDtos.CustomerSummary;
import com.nexabank.fraud.dto.AnalyticsDtos.DashboardSummary;
import com.nexabank.fraud.dto.AnalyticsDtos.DormantAccount;
import com.nexabank.fraud.dto.AnalyticsDtos.FraudEngineRunResult;
import com.nexabank.fraud.dto.AnalyticsDtos.MonthlyCashFlow;
import com.nexabank.fraud.dto.AnalyticsDtos.PeakHourStat;
import com.nexabank.fraud.dto.AnalyticsDtos.RuleAlertSummary;
import com.nexabank.fraud.dto.AnalyticsDtos.TopCustomerWealth;
import com.nexabank.fraud.dto.AnalyticsDtos.TransactionResultResponse;
import com.nexabank.fraud.dto.AnalyticsDtos.TransactionView;
import com.nexabank.fraud.dto.RecordTransactionRequest;
import com.nexabank.fraud.dto.TransferRequest;
import com.nexabank.fraud.dto.TransferResultResponse;
import com.nexabank.fraud.model.AccountStatus;
import com.nexabank.fraud.model.AlertSeverity;
import com.nexabank.fraud.model.BalanceAudit;
import com.nexabank.fraud.model.KycStatus;
import com.nexabank.fraud.model.ReviewStatus;
import com.nexabank.fraud.service.AnalyticsService;
import com.nexabank.fraud.service.BankingService;
import com.nexabank.fraud.service.FraudRuleService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@RestController
@RequestMapping("/api")
@Tag(name = "Banking Fraud Monitoring", description = "Real-time fraud detection, ACID transfers, and SQL analytics")
public class FraudMonitoringController {

    private final AnalyticsService analyticsService;
    private final BankingService bankingService;
    private final FraudRuleService fraudRuleService;

    public FraudMonitoringController(AnalyticsService analyticsService,
                                     BankingService bankingService,
                                     FraudRuleService fraudRuleService) {
        this.analyticsService = analyticsService;
        this.bankingService = bankingService;
        this.fraudRuleService = fraudRuleService;
    }

    public record UpdateAccountStatusRequest(@NotNull AccountStatus status) { }
    public record UpdateKycStatusRequest(@NotNull KycStatus kycStatus) { }
    public record UpdateAlertStatusRequest(@NotNull ReviewStatus reviewStatus) { }

    @GetMapping("/dashboard")
    @Operation(summary = "KPI dashboard summary and alerts breakdown")
    public DashboardSummary getDashboard() {
        return analyticsService.getDashboardSummary();
    }

    @GetMapping("/alerts")
    @Operation(summary = "Investigator alerts queue (vw_open_alerts / Q8)")
    public List<AlertView> getAlerts(
            @RequestParam(required = false) ReviewStatus status,
            @RequestParam(required = false) AlertSeverity severity,
            @RequestParam(required = false) String rule) {
        return analyticsService.getAlerts(status, severity, rule);
    }

    @PatchMapping("/alerts/{alertId}/status")
    @Operation(summary = "Update alert review status (OPEN / REVIEWED / CLOSED)")
    public Map<String, Object> updateAlertStatus(
            @PathVariable Integer alertId,
            @Valid @RequestBody UpdateAlertStatusRequest request) {
        bankingService.updateAlertReviewStatus(alertId, request.reviewStatus());
        return Map.of("alertId", alertId, "reviewStatus", request.reviewStatus());
    }

    @PostMapping("/fraud/run-rules")
    @Operation(summary = "Run batch fraud detection engine (sp_run_fraud_rules + Midnight Withdrawal rule)")
    public FraudEngineRunResult runFraudRules() {
        return fraudRuleService.runAllRules();
    }

    @GetMapping("/accounts")
    @Operation(summary = "Account risk classification (vw_account_risk / Q9)")
    public List<AccountRiskView> getAccounts() {
        return analyticsService.getAccountRiskViews();
    }

    @PatchMapping("/accounts/{accountId}/status")
    @Operation(summary = "Freeze, activate, or close an account")
    public Map<String, Object> updateAccountStatus(
            @PathVariable Integer accountId,
            @Valid @RequestBody UpdateAccountStatusRequest request) {
        bankingService.updateAccountStatus(accountId, request.status());
        return Map.of("accountId", accountId, "status", request.status());
    }

    @GetMapping("/accounts/{accountId}/ledger")
    @Operation(summary = "Account running net ledger (Q4 window function)")
    public List<AccountLedgerRow> getAccountLedger(@PathVariable Integer accountId) {
        return analyticsService.getAccountLedger(accountId);
    }

    @GetMapping("/customers")
    @Operation(summary = "List all customers and KYC statuses")
    public List<CustomerSummary> getCustomers() {
        return analyticsService.getCustomers();
    }

    @PatchMapping("/customers/{customerId}/kyc")
    @Operation(summary = "Update customer KYC status")
    public Map<String, Object> updateKyc(
            @PathVariable Integer customerId,
            @Valid @RequestBody UpdateKycStatusRequest request) {
        bankingService.updateCustomerKyc(customerId, request.kycStatus());
        return Map.of("customerId", customerId, "kycStatus", request.kycStatus());
    }

    @GetMapping("/branches")
    @Operation(summary = "Branch performance summary (Q1)")
    public List<BranchPerformance> getBranches() {
        return analyticsService.getBranchPerformance();
    }

    @GetMapping("/transactions")
    @Operation(summary = "List transactions, optionally filtered by accountId")
    public List<TransactionView> getTransactions(@RequestParam(required = false) Integer accountId) {
        return analyticsService.getTransactions(accountId);
    }

    @PostMapping("/transactions")
    @Operation(summary = "Record a deposit, withdrawal, or transfer and evaluate fraud rules")
    public TransactionResultResponse recordTransaction(@Valid @RequestBody RecordTransactionRequest request) {
        return bankingService.recordTransaction(request);
    }

    @PostMapping("/transfers")
    @Operation(summary = "Execute an ACID fund transfer with row locking (sp_transfer_funds)")
    public TransferResultResponse transferFunds(@Valid @RequestBody TransferRequest request) {
        return bankingService.transferFunds(request);
    }

    @GetMapping("/analytics/top-customers")
    @Operation(summary = "Top customers by total balance using DENSE_RANK (Q2)")
    public List<TopCustomerWealth> getTopCustomers(@RequestParam(defaultValue = "3") int limit) {
        return analyticsService.getTopCustomers(limit);
    }

    @GetMapping("/analytics/monthly-cashflow")
    @Operation(summary = "Monthly inflow, outflow, and net cash flow (Q3)")
    public List<MonthlyCashFlow> getMonthlyCashFlow() {
        return analyticsService.getMonthlyCashFlow();
    }

    @GetMapping("/analytics/channel-failures")
    @Operation(summary = "Failure rate by transaction channel (Q5)")
    public List<ChannelFailureRate> getChannelFailures() {
        return analyticsService.getChannelFailureRates();
    }

    @GetMapping("/analytics/dormant-accounts")
    @Operation(summary = "Dormant accounts inactive beyond threshold days (Q6)")
    public List<DormantAccount> getDormantAccounts(@RequestParam(defaultValue = "90") int days) {
        return analyticsService.getDormantAccounts(days);
    }

    @GetMapping("/analytics/alert-summary")
    @Operation(summary = "Fraud alerts summary by rule and severity (Q7)")
    public List<RuleAlertSummary> getAlertSummary() {
        return analyticsService.getAlertSummaryByRule();
    }

    @GetMapping("/analytics/peak-hours")
    @Operation(summary = "Hourly transaction volume and amount distribution (Q10)")
    public List<PeakHourStat> getPeakHours() {
        return analyticsService.getPeakHours();
    }

    @GetMapping("/audit")
    @Operation(summary = "Balance audit trail (trg_balance_audit)")
    public List<BalanceAudit> getAuditTrail() {
        return analyticsService.getAuditTrail();
    }
}

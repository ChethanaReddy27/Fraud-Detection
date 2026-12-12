package com.nexabank.fraud.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nexabank.fraud.dto.AccountRiskView;
import com.nexabank.fraud.dto.AlertView;
import com.nexabank.fraud.dto.AnalyticsDtos.AccountLedgerRow;
import com.nexabank.fraud.dto.AnalyticsDtos.BranchPerformance;
import com.nexabank.fraud.dto.AnalyticsDtos.ChannelFailureRate;
import com.nexabank.fraud.dto.AnalyticsDtos.CustomerSummary;
import com.nexabank.fraud.dto.AnalyticsDtos.DashboardSummary;
import com.nexabank.fraud.dto.AnalyticsDtos.DormantAccount;
import com.nexabank.fraud.dto.AnalyticsDtos.MonthlyCashFlow;
import com.nexabank.fraud.dto.AnalyticsDtos.PeakHourStat;
import com.nexabank.fraud.dto.AnalyticsDtos.RuleAlertSummary;
import com.nexabank.fraud.dto.AnalyticsDtos.TopCustomerWealth;
import com.nexabank.fraud.dto.AnalyticsDtos.TransactionView;
import com.nexabank.fraud.model.Account;
import com.nexabank.fraud.model.AccountStatus;
import com.nexabank.fraud.model.AlertSeverity;
import com.nexabank.fraud.model.BalanceAudit;
import com.nexabank.fraud.model.BankTransaction;
import com.nexabank.fraud.model.Branch;
import com.nexabank.fraud.model.Channel;
import com.nexabank.fraud.model.Customer;
import com.nexabank.fraud.model.FraudAlert;
import com.nexabank.fraud.model.ReviewStatus;
import com.nexabank.fraud.model.TransactionStatus;
import com.nexabank.fraud.model.TransactionType;
import com.nexabank.fraud.repository.AccountRepository;
import com.nexabank.fraud.repository.BalanceAuditRepository;
import com.nexabank.fraud.repository.BankTransactionRepository;
import com.nexabank.fraud.repository.BranchRepository;
import com.nexabank.fraud.repository.CustomerRepository;
import com.nexabank.fraud.repository.FraudAlertRepository;

@Service
@Transactional(readOnly = true)
public class AnalyticsService {

    private static final DateTimeFormatter MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM");

    private final BranchRepository branchRepository;
    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final BankTransactionRepository transactionRepository;
    private final FraudAlertRepository fraudAlertRepository;
    private final BalanceAuditRepository balanceAuditRepository;

    public AnalyticsService(BranchRepository branchRepository,
                            CustomerRepository customerRepository,
                            AccountRepository accountRepository,
                            BankTransactionRepository transactionRepository,
                            FraudAlertRepository fraudAlertRepository,
                            BalanceAuditRepository balanceAuditRepository) {
        this.branchRepository = branchRepository;
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.fraudAlertRepository = fraudAlertRepository;
        this.balanceAuditRepository = balanceAuditRepository;
    }

    public DashboardSummary getDashboardSummary() {
        List<Account> accounts = accountRepository.findAllWithDetails();
        List<BankTransaction> txns = transactionRepository.findAll();
        List<FraudAlert> alerts = fraudAlertRepository.findAllWithDetails();
        List<AccountRiskView> risks = computeAccountRiskViews(accounts, alerts);

        BigDecimal totalBalance = accounts.stream()
                .map(Account::getBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        long activeAccounts = accounts.stream().filter(a -> a.getStatus() == AccountStatus.ACTIVE).count();
        long frozenAccounts = accounts.stream().filter(a -> a.getStatus() == AccountStatus.FROZEN).count();

        long totalTxns = txns.size();
        long failedTxns = txns.stream().filter(t -> t.getStatus() == TransactionStatus.FAILED).count();
        double failurePct = totalTxns == 0 ? 0.0 : round2(100.0 * failedTxns / totalTxns);

        long openAlerts = alerts.stream().filter(a -> a.getReviewStatus() == ReviewStatus.OPEN).count();
        long highOpenAlerts = alerts.stream()
                .filter(a -> a.getReviewStatus() == ReviewStatus.OPEN && a.getSeverity() == AlertSeverity.HIGH)
                .count();
        long criticalAccounts = risks.stream().filter(r -> r.riskScore() >= 10).count();

        return new DashboardSummary(
                totalBalance,
                activeAccounts,
                frozenAccounts,
                totalTxns,
                failedTxns,
                failurePct,
                openAlerts,
                highOpenAlerts,
                criticalAccounts,
                summarizeAlertsByRule(alerts));
    }

    /**
     * Implements vw_account_risk + Q9 risk classification.
     */
    public List<AccountRiskView> getAccountRiskViews() {
        List<Account> accounts = accountRepository.findAllWithDetails();
        List<FraudAlert> alerts = fraudAlertRepository.findAllWithDetails();
        return computeAccountRiskViews(accounts, alerts);
    }

    private List<AccountRiskView> computeAccountRiskViews(List<Account> accounts, List<FraudAlert> alerts) {
        Map<Integer, List<FraudAlert>> alertsByAccount = alerts.stream()
                .collect(Collectors.groupingBy(a -> a.getTransaction().getAccount().getAccountId()));

        return accounts.stream()
                .map(account -> {
                    List<FraudAlert> acctAlerts = alertsByAccount.getOrDefault(account.getAccountId(), List.of());
                    long totalAlerts = acctAlerts.size();
                    long riskScore = acctAlerts.stream()
                            .mapToLong(a -> a.getSeverity().getPoints())
                            .sum();
                    String riskLevel;
                    if (riskScore >= 10) {
                        riskLevel = "CRITICAL - freeze & investigate";
                    } else if (riskScore >= 5) {
                        riskLevel = "WATCHLIST";
                    } else {
                        riskLevel = "NORMAL";
                    }
                    return new AccountRiskView(
                            account.getAccountId(),
                            account.getCustomer().getFullName(),
                            account.getBranch().getBranchName(),
                            account.getAccountType(),
                            account.getStatus(),
                            account.getCustomer().getKycStatus(),
                            account.getBalance(),
                            totalAlerts,
                            riskScore,
                            riskLevel);
                })
                .sorted(Comparator.comparingLong(AccountRiskView::riskScore).reversed()
                        .thenComparing(AccountRiskView::accountId))
                .toList();
    }

    /**
     * Implements vw_open_alerts / Q8 with optional filters.
     */
    public List<AlertView> getAlerts(ReviewStatus status, AlertSeverity severity, String ruleName) {
        return fraudAlertRepository.findAllWithDetails().stream()
                .filter(a -> status == null || a.getReviewStatus() == status)
                .filter(a -> severity == null || a.getSeverity() == severity)
                .filter(a -> ruleName == null || ruleName.isBlank()
                        || a.getRuleName().equalsIgnoreCase(ruleName.trim()))
                .sorted(Comparator
                        .comparingInt((FraudAlert a) -> a.getSeverity().getPoints()).reversed()
                        .thenComparing(a -> a.getTransaction().getTxnTime(), Comparator.reverseOrder())
                        .thenComparing(FraudAlert::getAlertId, Comparator.reverseOrder()))
                .map(a -> {
                    BankTransaction t = a.getTransaction();
                    Account acc = t.getAccount();
                    return new AlertView(
                            a.getAlertId(),
                            a.getRuleName(),
                            a.getSeverity(),
                            a.getReviewStatus(),
                            acc.getCustomer().getFullName(),
                            acc.getAccountId(),
                            t.getTxnId(),
                            t.getTxnType(),
                            t.getAmount(),
                            t.getChannel(),
                            t.getCity(),
                            t.getTxnTime());
                })
                .toList();
    }

    /**
     * Q1: Branch performance - active accounts and total deposits per branch.
     */
    public List<BranchPerformance> getBranchPerformance() {
        List<Branch> branches = branchRepository.findAll();
        List<Account> accounts = accountRepository.findAllWithDetails();

        Map<Integer, List<Account>> activeByBranch = accounts.stream()
                .filter(a -> a.getStatus() == AccountStatus.ACTIVE)
                .collect(Collectors.groupingBy(a -> a.getBranch().getBranchId()));

        return branches.stream()
                .map(b -> {
                    List<Account> active = activeByBranch.getOrDefault(b.getBranchId(), List.of());
                    BigDecimal total = active.stream()
                            .map(Account::getBalance)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    return new BranchPerformance(
                            b.getBranchId(),
                            b.getBranchName(),
                            b.getCity(),
                            active.size(),
                            total);
                })
                .sorted(Comparator.comparing(BranchPerformance::totalBalance).reversed()
                        .thenComparing(BranchPerformance::branchId))
                .toList();
    }

    /**
     * Q2: Top customers by total balance using DENSE_RANK semantics.
     */
    public List<TopCustomerWealth> getTopCustomers(int limit) {
        List<Customer> customers = customerRepository.findAll();
        Map<Integer, BigDecimal> balanceByCustomer = accountRepository.findAllWithDetails().stream()
                .collect(Collectors.groupingBy(
                        a -> a.getCustomer().getCustomerId(),
                        Collectors.mapping(Account::getBalance, Collectors.reducing(BigDecimal.ZERO, BigDecimal::add))));

        List<Customer> sorted = customers.stream()
                .filter(c -> balanceByCustomer.containsKey(c.getCustomerId()))
                .sorted(Comparator
                        .comparing((Customer c) -> balanceByCustomer.get(c.getCustomerId())).reversed()
                        .thenComparing(Customer::getCustomerId))
                .toList();

        List<TopCustomerWealth> result = new ArrayList<>();
        int rank = 0;
        BigDecimal prevBalance = null;
        for (Customer c : sorted) {
            BigDecimal bal = balanceByCustomer.get(c.getCustomerId());
            if (prevBalance == null || bal.compareTo(prevBalance) != 0) {
                rank++;
                prevBalance = bal;
            }
            if (rank > limit) {
                break;
            }
            result.add(new TopCustomerWealth(
                    rank,
                    c.getCustomerId(),
                    c.getFullName(),
                    c.getCity(),
                    c.getKycStatus(),
                    bal));
        }
        return result;
    }

    /**
     * Q3: Monthly cash flow (inflow vs outflow vs net) for SUCCESS transactions.
     */
    public List<MonthlyCashFlow> getMonthlyCashFlow() {
        List<BankTransaction> successTxns = transactionRepository.findAllOrderedWithAccountAndCustomer().stream()
                .filter(t -> t.getStatus() == TransactionStatus.SUCCESS)
                .toList();

        Map<String, List<BankTransaction>> byMonth = new TreeMap<>();
        for (BankTransaction t : successTxns) {
            String month = t.getTxnTime().format(MONTH_FORMATTER);
            byMonth.computeIfAbsent(month, k -> new ArrayList<>()).add(t);
        }

        return byMonth.entrySet().stream()
                .map(entry -> {
                    BigDecimal inflow = BigDecimal.ZERO;
                    BigDecimal outflow = BigDecimal.ZERO;
                    for (BankTransaction t : entry.getValue()) {
                        if (isInflow(t.getTxnType())) {
                            inflow = inflow.add(t.getAmount());
                        } else {
                            outflow = outflow.add(t.getAmount());
                        }
                    }
                    return new MonthlyCashFlow(
                            entry.getKey(),
                            entry.getValue().size(),
                            inflow,
                            outflow,
                            inflow.subtract(outflow));
                })
                .toList();
    }

    /**
     * Q4: Account ledger with running net movement for SUCCESS transactions.
     */
    public List<AccountLedgerRow> getAccountLedger(Integer accountId) {
        if (!accountRepository.existsById(accountId)) {
            throw new IllegalArgumentException("Account not found: " + accountId);
        }

        List<BankTransaction> txns = transactionRepository
                .findByAccountAccountIdAndStatusOrderByTxnTimeAscTxnIdAsc(accountId, TransactionStatus.SUCCESS);

        List<AccountLedgerRow> rows = new ArrayList<>();
        BigDecimal running = BigDecimal.ZERO;
        for (BankTransaction t : txns) {
            running = isInflow(t.getTxnType())
                    ? running.add(t.getAmount())
                    : running.subtract(t.getAmount());
            rows.add(new AccountLedgerRow(
                    t.getTxnId(),
                    t.getTxnTime(),
                    t.getTxnType(),
                    t.getAmount(),
                    t.getChannel(),
                    t.getCity(),
                    running));
        }
        return rows;
    }

    /**
     * Q5: Failure rate by channel.
     */
    public List<ChannelFailureRate> getChannelFailureRates() {
        Map<Channel, List<BankTransaction>> byChannel = transactionRepository.findAll().stream()
                .collect(Collectors.groupingBy(BankTransaction::getChannel));

        return byChannel.entrySet().stream()
                .map(e -> {
                    long total = e.getValue().size();
                    long failed = e.getValue().stream()
                            .filter(t -> t.getStatus() == TransactionStatus.FAILED)
                            .count();
                    double pct = total == 0 ? 0.0 : round2(100.0 * failed / total);
                    return new ChannelFailureRate(e.getKey(), total, failed, pct);
                })
                .sorted(Comparator.comparingDouble(ChannelFailureRate::failurePct).reversed()
                        .thenComparing(r -> r.channel().name()))
                .toList();
    }

    /**
     * Q6: Dormant accounts (> daysThreshold days inactive relative to latest transaction date).
     */
    public List<DormantAccount> getDormantAccounts(int daysThreshold) {
        List<BankTransaction> allTxns = transactionRepository.findAll();
        if (allTxns.isEmpty()) {
            return List.of();
        }
        LocalDateTime maxTxnTime = allTxns.stream()
                .map(BankTransaction::getTxnTime)
                .max(LocalDateTime::compareTo)
                .orElseThrow();

        Map<Integer, LocalDateTime> lastTxnByAccount = allTxns.stream()
                .collect(Collectors.toMap(
                        t -> t.getAccount().getAccountId(),
                        BankTransaction::getTxnTime,
                        (a, b) -> a.isAfter(b) ? a : b));

        return accountRepository.findAllWithDetails().stream()
                .map(acc -> {
                    LocalDateTime last = lastTxnByAccount.get(acc.getAccountId());
                    long daysInactive = last == null
                            ? Long.MAX_VALUE
                            : ChronoUnit.DAYS.between(last.toLocalDate(), maxTxnTime.toLocalDate());
                    return new DormantAccount(
                            acc.getAccountId(),
                            acc.getCustomer().getFullName(),
                            acc.getBalance(),
                            last,
                            daysInactive);
                })
                .filter(d -> d.daysInactive() > daysThreshold)
                .sorted(Comparator.comparingLong(DormantAccount::daysInactive).reversed())
                .toList();
    }

    /**
     * Q7: Fraud alerts summary by rule and severity.
     */
    public List<RuleAlertSummary> getAlertSummaryByRule() {
        return summarizeAlertsByRule(fraudAlertRepository.findAll());
    }

    private List<RuleAlertSummary> summarizeAlertsByRule(List<FraudAlert> alerts) {
        Map<String, List<FraudAlert>> grouped = alerts.stream()
                .collect(Collectors.groupingBy(
                        a -> a.getRuleName() + "|" + a.getSeverity().name(),
                        LinkedHashMap::new,
                        Collectors.toList()));

        return grouped.values().stream()
                .map(list -> new RuleAlertSummary(
                        list.get(0).getRuleName(),
                        list.get(0).getSeverity(),
                        list.size()))
                .sorted(Comparator
                        .comparingInt((RuleAlertSummary r) -> r.severity().getPoints()).reversed()
                        .thenComparingLong(RuleAlertSummary::count).reversed())
                .toList();
    }

    /**
     * Q10: Peak hours for SUCCESS transactions.
     */
    public List<PeakHourStat> getPeakHours() {
        Map<Integer, List<BankTransaction>> byHour = transactionRepository.findAll().stream()
                .filter(t -> t.getStatus() == TransactionStatus.SUCCESS)
                .collect(Collectors.groupingBy(
                        t -> t.getTxnTime().getHour(),
                        TreeMap::new,
                        Collectors.toList()));

        return byHour.entrySet().stream()
                .map(e -> new PeakHourStat(
                        e.getKey(),
                        e.getValue().size(),
                        e.getValue().stream()
                                .map(BankTransaction::getAmount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add)))
                .toList();
    }

    public List<TransactionView> getTransactions(Integer accountId) {
        return transactionRepository.findAllOrderedWithAccountAndCustomer().stream()
                .filter(t -> accountId == null || t.getAccount().getAccountId().equals(accountId))
                .sorted(Comparator.comparing(BankTransaction::getTxnTime).reversed()
                        .thenComparing(BankTransaction::getTxnId, Comparator.reverseOrder()))
                .map(t -> new TransactionView(
                        t.getTxnId(),
                        t.getAccount().getAccountId(),
                        t.getAccount().getCustomer().getFullName(),
                        t.getTxnType(),
                        t.getAmount(),
                        t.getTxnTime(),
                        t.getChannel(),
                        t.getCity(),
                        t.getStatus()))
                .toList();
    }

    public List<CustomerSummary> getCustomers() {
        return customerRepository.findAll().stream()
                .sorted(Comparator.comparing(Customer::getCustomerId))
                .map(c -> new CustomerSummary(
                        c.getCustomerId(),
                        c.getFullName(),
                        c.getEmail(),
                        c.getPhone(),
                        c.getCity(),
                        c.getKycStatus(),
                        c.getJoinedDate()))
                .toList();
    }

    public List<BalanceAudit> getAuditTrail() {
        return balanceAuditRepository.findAllByOrderByAuditIdDesc();
    }

    private boolean isInflow(TransactionType type) {
        return type == TransactionType.DEPOSIT || type == TransactionType.TRANSFER_IN;
    }

    private double round2(double val) {
        return Math.round(val * 100.0) / 100.0;
    }
}

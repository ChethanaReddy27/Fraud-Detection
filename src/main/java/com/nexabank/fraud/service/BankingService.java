package com.nexabank.fraud.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nexabank.fraud.dto.AnalyticsDtos.FraudEngineRunResult;
import com.nexabank.fraud.dto.AnalyticsDtos.TransactionResultResponse;
import com.nexabank.fraud.dto.RecordTransactionRequest;
import com.nexabank.fraud.dto.TransferRequest;
import com.nexabank.fraud.dto.TransferResultResponse;
import com.nexabank.fraud.model.Account;
import com.nexabank.fraud.model.AccountStatus;
import com.nexabank.fraud.model.BalanceAudit;
import com.nexabank.fraud.model.BankTransaction;
import com.nexabank.fraud.model.Customer;
import com.nexabank.fraud.model.FraudAlert;
import com.nexabank.fraud.model.KycStatus;
import com.nexabank.fraud.model.ReviewStatus;
import com.nexabank.fraud.model.TransactionStatus;
import com.nexabank.fraud.model.TransactionType;
import com.nexabank.fraud.repository.AccountRepository;
import com.nexabank.fraud.repository.BalanceAuditRepository;
import com.nexabank.fraud.repository.BankTransactionRepository;
import com.nexabank.fraud.repository.CustomerRepository;
import com.nexabank.fraud.repository.FraudAlertRepository;

@Service
public class BankingService {

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final BankTransactionRepository transactionRepository;
    private final BalanceAuditRepository balanceAuditRepository;
    private final FraudAlertRepository fraudAlertRepository;
    private final FraudRuleService fraudRuleService;
    private final Environment environment;

    public BankingService(AccountRepository accountRepository,
                          CustomerRepository customerRepository,
                          BankTransactionRepository transactionRepository,
                          BalanceAuditRepository balanceAuditRepository,
                          FraudAlertRepository fraudAlertRepository,
                          FraudRuleService fraudRuleService,
                          Environment environment) {
        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.transactionRepository = transactionRepository;
        this.balanceAuditRepository = balanceAuditRepository;
        this.fraudAlertRepository = fraudAlertRepository;
        this.fraudRuleService = fraudRuleService;
        this.environment = environment;
    }

    /**
     * ACID fund transfer matching sp_transfer_funds with deterministic pessimistic row locking.
     */
    @Transactional
    public TransferResultResponse transferFunds(TransferRequest request) {
        if (request.fromAccountId().equals(request.toAccountId())) {
            throw new IllegalArgumentException("Cannot transfer to the same account");
        }

        // Lock rows in ascending account_id order to prevent deadlocks under concurrent transfers
        Integer firstId = Math.min(request.fromAccountId(), request.toAccountId());
        Integer secondId = Math.max(request.fromAccountId(), request.toAccountId());

        Account first = accountRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found: " + firstId));
        Account second = accountRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found: " + secondId));

        Account from = request.fromAccountId().equals(firstId) ? first : second;
        Account to = request.toAccountId().equals(firstId) ? first : second;

        if (from.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalStateException("Sender account is not active: " + from.getStatus());
        }
        if (to.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalStateException("Receiver account is not active: " + to.getStatus());
        }

        LocalDateTime now = LocalDateTime.now();
        String city = request.city().trim();

        if (from.getBalance().compareTo(request.amount()) < 0) {
            transactionRepository.save(new BankTransaction(
                    from, TransactionType.TRANSFER_OUT, request.amount(), now,
                    request.channel(), city, TransactionStatus.FAILED));
            return new TransferResultResponse(
                    "FAILED: insufficient balance",
                    from.getAccountId(),
                    to.getAccountId(),
                    request.amount(),
                    from.getBalance(),
                    0,
                    now);
        }

        BigDecimal oldFrom = from.getBalance();
        BigDecimal oldTo = to.getBalance();
        BigDecimal newFrom = oldFrom.subtract(request.amount());
        BigDecimal newTo = oldTo.add(request.amount());

        from.setBalance(newFrom);
        to.setBalance(newTo);
        accountRepository.save(from);
        accountRepository.save(to);

        recordBalanceAuditIfHandledInApp(from.getAccountId(), oldFrom, newFrom);
        recordBalanceAuditIfHandledInApp(to.getAccountId(), oldTo, newTo);

        transactionRepository.save(new BankTransaction(
                from, TransactionType.TRANSFER_OUT, request.amount(), now,
                request.channel(), city, TransactionStatus.SUCCESS));
        transactionRepository.save(new BankTransaction(
                to, TransactionType.TRANSFER_IN, request.amount(), now,
                request.channel(), city, TransactionStatus.SUCCESS));
        transactionRepository.flush();

        FraudEngineRunResult engineResult = fraudRuleService.runAllRules();

        return new TransferResultResponse(
                "SUCCESS",
                from.getAccountId(),
                to.getAccountId(),
                request.amount(),
                newFrom,
                engineResult.newAlertsCreated(),
                now);
    }

    /**
     * Records a single deposit, withdrawal, or transfer transaction with balance validation and fraud evaluation.
     */
    @Transactional
    public TransactionResultResponse recordTransaction(RecordTransactionRequest request) {
        Account account = accountRepository.findByIdForUpdate(request.accountId())
                .orElseThrow(() -> new IllegalArgumentException("Account not found: " + request.accountId()));

        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalStateException("Account is not active: " + account.getStatus());
        }

        LocalDateTime txnTime = request.txnTime() != null ? request.txnTime() : LocalDateTime.now();
        String city = request.city().trim();
        boolean outgoing = request.txnType() == TransactionType.WITHDRAWAL
                || request.txnType() == TransactionType.TRANSFER_OUT;

        if (outgoing && account.getBalance().compareTo(request.amount()) < 0) {
            BankTransaction failedTxn = transactionRepository.save(new BankTransaction(
                    account, request.txnType(), request.amount(), txnTime,
                    request.channel(), city, TransactionStatus.FAILED));
            return new TransactionResultResponse(
                    "FAILED: insufficient balance",
                    failedTxn.getTxnId(),
                    account.getAccountId(),
                    request.txnType(),
                    request.amount(),
                    account.getBalance(),
                    0,
                    txnTime);
        }

        BigDecimal oldBalance = account.getBalance();
        BigDecimal newBalance = outgoing
                ? oldBalance.subtract(request.amount())
                : oldBalance.add(request.amount());

        account.setBalance(newBalance);
        accountRepository.save(account);
        recordBalanceAuditIfHandledInApp(account.getAccountId(), oldBalance, newBalance);

        BankTransaction savedTxn = transactionRepository.save(new BankTransaction(
                account, request.txnType(), request.amount(), txnTime,
                request.channel(), city, TransactionStatus.SUCCESS));
        transactionRepository.flush();

        FraudEngineRunResult engineResult = fraudRuleService.runAllRules();

        return new TransactionResultResponse(
                "SUCCESS",
                savedTxn.getTxnId(),
                account.getAccountId(),
                request.txnType(),
                request.amount(),
                newBalance,
                engineResult.newAlertsCreated(),
                txnTime);
    }

    @Transactional
    public void updateAccountStatus(Integer accountId, AccountStatus status) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found: " + accountId));
        account.setStatus(status);
        accountRepository.save(account);
    }

    @Transactional
    public void updateCustomerKyc(Integer customerId, KycStatus kycStatus) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new IllegalArgumentException("Customer not found: " + customerId));
        customer.setKycStatus(kycStatus);
        customerRepository.save(customer);
    }

    @Transactional
    public void updateAlertReviewStatus(Integer alertId, ReviewStatus reviewStatus) {
        FraudAlert alert = fraudAlertRepository.findById(alertId)
                .orElseThrow(() -> new IllegalArgumentException("Alert not found: " + alertId));
        alert.setReviewStatus(reviewStatus);
        fraudAlertRepository.save(alert);
    }

    private void recordBalanceAuditIfHandledInApp(Integer accountId, BigDecimal oldBalance, BigDecimal newBalance) {
        if (!environment.acceptsProfiles(Profiles.of("mysql")) && oldBalance.compareTo(newBalance) != 0) {
            balanceAuditRepository.save(new BalanceAudit(accountId, oldBalance, newBalance));
        }
    }
}

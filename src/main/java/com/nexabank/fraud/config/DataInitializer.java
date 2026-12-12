package com.nexabank.fraud.config;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.nexabank.fraud.model.Account;
import com.nexabank.fraud.model.AccountStatus;
import com.nexabank.fraud.model.AccountType;
import com.nexabank.fraud.model.BankTransaction;
import com.nexabank.fraud.model.Branch;
import com.nexabank.fraud.model.Channel;
import com.nexabank.fraud.model.Customer;
import com.nexabank.fraud.model.KycStatus;
import com.nexabank.fraud.model.TransactionStatus;
import com.nexabank.fraud.model.TransactionType;
import com.nexabank.fraud.repository.AccountRepository;
import com.nexabank.fraud.repository.BankTransactionRepository;
import com.nexabank.fraud.repository.BranchRepository;
import com.nexabank.fraud.repository.CustomerRepository;
import com.nexabank.fraud.service.FraudRuleService;

@Component
public class DataInitializer implements CommandLineRunner {

    private final BranchRepository branchRepository;
    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final BankTransactionRepository transactionRepository;
    private final FraudRuleService fraudRuleService;

    public DataInitializer(BranchRepository branchRepository,
                           CustomerRepository customerRepository,
                           AccountRepository accountRepository,
                           BankTransactionRepository transactionRepository,
                           FraudRuleService fraudRuleService) {
        this.branchRepository = branchRepository;
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.fraudRuleService = fraudRuleService;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (branchRepository.count() > 0) {
            fraudRuleService.runAllRules();
            return;
        }

        List<Branch> branches = branchRepository.saveAll(List.of(
                new Branch("Hyderabad Main", "Hyderabad"),
                new Branch("Banjara Hills", "Hyderabad"),
                new Branch("Chennai Central", "Chennai"),
                new Branch("Bengaluru MG Road", "Bengaluru"),
                new Branch("Mumbai Fort", "Mumbai")
        ));

        List<Customer> customers = customerRepository.saveAll(List.of(
                new Customer("Ravi Kumar", "ravi.kumar@mail.com", "9000000001", "Hyderabad", KycStatus.VERIFIED, LocalDate.of(2023, 2, 14)),
                new Customer("Anjali Sharma", "anjali.s@mail.com", "9000000002", "Hyderabad", KycStatus.VERIFIED, LocalDate.of(2023, 5, 20)),
                new Customer("Suresh Reddy", "suresh.r@mail.com", "9000000003", "Chennai", KycStatus.VERIFIED, LocalDate.of(2022, 11, 3)),
                new Customer("Priya Nair", "priya.n@mail.com", "9000000004", "Bengaluru", KycStatus.VERIFIED, LocalDate.of(2024, 1, 9)),
                new Customer("Mohammed Irfan", "irfan.m@mail.com", "9000000005", "Mumbai", KycStatus.PENDING, LocalDate.of(2025, 6, 30)),
                new Customer("Kavya Iyer", "kavya.i@mail.com", "9000000006", "Chennai", KycStatus.VERIFIED, LocalDate.of(2024, 8, 18)),
                new Customer("Vikram Singh", "vikram.s@mail.com", "9000000007", "Mumbai", KycStatus.PENDING, LocalDate.of(2025, 3, 12)),
                new Customer("Deepa Menon", "deepa.m@mail.com", "9000000008", "Bengaluru", KycStatus.VERIFIED, LocalDate.of(2023, 9, 25))
        ));

        List<Account> accounts = accountRepository.saveAll(List.of(
                acct(customers.get(0), branches.get(0), AccountType.SAVINGS, 150000, LocalDate.of(2023, 2, 14)), // 1
                acct(customers.get(0), branches.get(1), AccountType.CURRENT, 480000, LocalDate.of(2023, 3, 1)),  // 2
                acct(customers.get(1), branches.get(1), AccountType.SALARY, 62000, LocalDate.of(2023, 5, 20)),   // 3
                acct(customers.get(2), branches.get(2), AccountType.SAVINGS, 920000, LocalDate.of(2022, 11, 3)), // 4
                acct(customers.get(3), branches.get(3), AccountType.SAVINGS, 75000, LocalDate.of(2024, 1, 9)),   // 5
                acct(customers.get(4), branches.get(4), AccountType.CURRENT, 310000, LocalDate.of(2025, 6, 30)), // 6 (KYC pending)
                acct(customers.get(5), branches.get(2), AccountType.SALARY, 45000, LocalDate.of(2024, 8, 18)),   // 7
                acct(customers.get(6), branches.get(4), AccountType.SAVINGS, 8000, LocalDate.of(2025, 3, 12)),   // 8 (dormant)
                acct(customers.get(7), branches.get(3), AccountType.SAVINGS, 210000, LocalDate.of(2023, 9, 25)), // 9
                acct(customers.get(1), branches.get(0), AccountType.SAVINGS, 30000, LocalDate.of(2024, 2, 2))    // 10 (dormant)
        ));

        transactionRepository.saveAll(List.of(
                // Dormant accounts (last activity in August)
                tx(accounts.get(9), TransactionType.DEPOSIT, 30000, "2026-08-10T10:00:00", Channel.BRANCH, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(7), TransactionType.DEPOSIT, 8000, "2026-08-20T11:00:00", Channel.BRANCH, "Mumbai", TransactionStatus.SUCCESS),
                // October: normal activity
                tx(accounts.get(0), TransactionType.DEPOSIT, 85000, "2026-10-01T10:00:00", Channel.NETBANKING, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(2), TransactionType.DEPOSIT, 62000, "2026-10-01T09:00:00", Channel.NETBANKING, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(4), TransactionType.DEPOSIT, 50000, "2026-10-01T10:30:00", Channel.NETBANKING, "Bengaluru", TransactionStatus.SUCCESS),
                tx(accounts.get(6), TransactionType.DEPOSIT, 45000, "2026-10-01T09:30:00", Channel.NETBANKING, "Chennai", TransactionStatus.SUCCESS),
                tx(accounts.get(1), TransactionType.DEPOSIT, 200000, "2026-10-02T10:15:00", Channel.NETBANKING, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(3), TransactionType.DEPOSIT, 300000, "2026-10-02T11:00:00", Channel.BRANCH, "Chennai", TransactionStatus.SUCCESS),
                tx(accounts.get(8), TransactionType.DEPOSIT, 100000, "2026-10-03T11:15:00", Channel.BRANCH, "Bengaluru", TransactionStatus.SUCCESS),
                tx(accounts.get(0), TransactionType.WITHDRAWAL, 5000, "2026-10-03T18:20:00", Channel.ATM, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(2), TransactionType.WITHDRAWAL, 10000, "2026-10-04T12:30:00", Channel.ATM, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(0), TransactionType.TRANSFER_OUT, 12000, "2026-10-05T20:10:00", Channel.UPI, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(3), TransactionType.WITHDRAWAL, 25000, "2026-10-08T15:00:00", Channel.ATM, "Chennai", TransactionStatus.SUCCESS),
                tx(accounts.get(2), TransactionType.TRANSFER_OUT, 3500, "2026-10-10T19:45:00", Channel.UPI, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(4), TransactionType.WITHDRAWAL, 8000, "2026-10-12T17:00:00", Channel.ATM, "Bengaluru", TransactionStatus.SUCCESS),
                tx(accounts.get(6), TransactionType.TRANSFER_OUT, 2000, "2026-10-15T21:00:00", Channel.UPI, "Chennai", TransactionStatus.SUCCESS),
                tx(accounts.get(8), TransactionType.WITHDRAWAL, 15000, "2026-10-18T13:00:00", Channel.ATM, "Bengaluru", TransactionStatus.SUCCESS),
                tx(accounts.get(5), TransactionType.DEPOSIT, 500000, "2026-10-20T12:00:00", Channel.BRANCH, "Mumbai", TransactionStatus.SUCCESS),
                // November: normal activity + failed txns
                tx(accounts.get(0), TransactionType.DEPOSIT, 85000, "2026-11-01T10:05:00", Channel.NETBANKING, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(2), TransactionType.DEPOSIT, 62000, "2026-11-01T09:10:00", Channel.NETBANKING, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(4), TransactionType.DEPOSIT, 50000, "2026-11-01T10:40:00", Channel.NETBANKING, "Bengaluru", TransactionStatus.SUCCESS),
                tx(accounts.get(6), TransactionType.DEPOSIT, 45000, "2026-11-01T09:35:00", Channel.NETBANKING, "Chennai", TransactionStatus.SUCCESS),
                tx(accounts.get(0), TransactionType.WITHDRAWAL, 7000, "2026-11-04T18:00:00", Channel.ATM, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(1), TransactionType.WITHDRAWAL, 20000, "2026-11-05T12:00:00", Channel.ATM, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(3), TransactionType.WITHDRAWAL, 40000, "2026-11-06T14:00:00", Channel.ATM, "Chennai", TransactionStatus.SUCCESS),
                tx(accounts.get(8), TransactionType.WITHDRAWAL, 20000, "2026-11-10T12:00:00", Channel.ATM, "Bengaluru", TransactionStatus.SUCCESS),
                tx(accounts.get(8), TransactionType.TRANSFER_OUT, 50000, "2026-11-12T19:30:00", Channel.UPI, "Bengaluru", TransactionStatus.FAILED),
                tx(accounts.get(4), TransactionType.WITHDRAWAL, 90000, "2026-11-15T11:00:00", Channel.ATM, "Bengaluru", TransactionStatus.FAILED),
                tx(accounts.get(2), TransactionType.TRANSFER_OUT, 4000, "2026-11-18T20:00:00", Channel.UPI, "Hyderabad", TransactionStatus.FAILED),
                // Scenario A: high-value outflows (plus 02:15 AM midnight withdrawal on account 4)
                tx(accounts.get(3), TransactionType.TRANSFER_OUT, 450000, "2026-11-20T02:15:00", Channel.NETBANKING, "Chennai", TransactionStatus.SUCCESS),
                tx(accounts.get(5), TransactionType.WITHDRAWAL, 250000, "2026-11-21T23:50:00", Channel.BRANCH, "Mumbai", TransactionStatus.SUCCESS),
                // Scenario B: rapid-fire UPI transfers just under 10,000 (account 2)
                tx(accounts.get(1), TransactionType.TRANSFER_OUT, 9900, "2026-11-22T14:00:10", Channel.UPI, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(1), TransactionType.TRANSFER_OUT, 9900, "2026-11-22T14:02:30", Channel.UPI, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(1), TransactionType.TRANSFER_OUT, 9900, "2026-11-22T14:04:45", Channel.UPI, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(1), TransactionType.TRANSFER_OUT, 9900, "2026-11-22T14:06:20", Channel.UPI, "Hyderabad", TransactionStatus.SUCCESS),
                tx(accounts.get(1), TransactionType.TRANSFER_OUT, 9900, "2026-11-22T14:08:00", Channel.UPI, "Hyderabad", TransactionStatus.SUCCESS),
                // Scenario C: impossible travel (Bengaluru -> Mumbai in 40 minutes, account 9)
                tx(accounts.get(8), TransactionType.WITHDRAWAL, 10000, "2026-11-25T10:00:00", Channel.ATM, "Bengaluru", TransactionStatus.SUCCESS),
                tx(accounts.get(8), TransactionType.WITHDRAWAL, 10000, "2026-11-25T10:40:00", Channel.ATM, "Mumbai", TransactionStatus.SUCCESS)
        ));
        transactionRepository.flush();

        fraudRuleService.runAllRules();
    }

    private Account acct(Customer customer, Branch branch, AccountType type, double balance, LocalDate openedDate) {
        return new Account(customer, branch, type, BigDecimal.valueOf(balance), AccountStatus.ACTIVE, openedDate);
    }

    private BankTransaction tx(Account account, TransactionType type, double amount, String isoTime,
                               Channel channel, String city, TransactionStatus status) {
        return new BankTransaction(account, type, BigDecimal.valueOf(amount),
                LocalDateTime.parse(isoTime), channel, city, status);
    }
}

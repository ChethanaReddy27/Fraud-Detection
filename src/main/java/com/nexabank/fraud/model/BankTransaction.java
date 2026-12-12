package com.nexabank.fraud.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "transactions",
        indexes = @Index(name = "idx_txn_account_time", columnList = "account_id, txn_time"))
public class BankTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer txnId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionType txnType;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private LocalDateTime txnTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Channel channel;

    @Column(nullable = false, length = 50)
    private String city;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status = TransactionStatus.SUCCESS;

    protected BankTransaction() { }

    public BankTransaction(Account account, TransactionType txnType, BigDecimal amount,
                           LocalDateTime txnTime, Channel channel, String city, TransactionStatus status) {
        this.account = account;
        this.txnType = txnType;
        this.amount = amount;
        this.txnTime = txnTime;
        this.channel = channel;
        this.city = city;
        this.status = status;
    }

    public Integer getTxnId() { return txnId; }
    public Account getAccount() { return account; }
    public TransactionType getTxnType() { return txnType; }
    public BigDecimal getAmount() { return amount; }
    public LocalDateTime getTxnTime() { return txnTime; }
    public Channel getChannel() { return channel; }
    public String getCity() { return city; }
    public TransactionStatus getStatus() { return status; }
}

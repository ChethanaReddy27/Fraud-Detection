package com.nexabank.fraud.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "balance_audit")
public class BalanceAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer auditId;

    @Column(nullable = false)
    private Integer accountId;

    @Column(precision = 15, scale = 2)
    private BigDecimal oldBalance;

    @Column(precision = 15, scale = 2)
    private BigDecimal newBalance;

    @Column(nullable = false)
    private LocalDateTime changedAt = LocalDateTime.now();

    protected BalanceAudit() { }

    public BalanceAudit(Integer accountId, BigDecimal oldBalance, BigDecimal newBalance) {
        this.accountId = accountId;
        this.oldBalance = oldBalance;
        this.newBalance = newBalance;
    }

    public Integer getAuditId() { return auditId; }
    public Integer getAccountId() { return accountId; }
    public BigDecimal getOldBalance() { return oldBalance; }
    public BigDecimal getNewBalance() { return newBalance; }
    public LocalDateTime getChangedAt() { return changedAt; }
}

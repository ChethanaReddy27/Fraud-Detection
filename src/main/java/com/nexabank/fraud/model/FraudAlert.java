package com.nexabank.fraud.model;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "fraud_alerts",
        uniqueConstraints = @UniqueConstraint(name = "uq_txn_rule", columnNames = {"txn_id", "rule_name"}))
public class FraudAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer alertId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "txn_id", nullable = false)
    private BankTransaction transaction;

    @Column(name = "rule_name", nullable = false, length = 50)
    private String ruleName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private AlertSeverity severity;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private ReviewStatus reviewStatus = ReviewStatus.OPEN;

    protected FraudAlert() { }

    public FraudAlert(BankTransaction transaction, String ruleName, AlertSeverity severity) {
        this.transaction = transaction;
        this.ruleName = ruleName;
        this.severity = severity;
    }

    public Integer getAlertId() { return alertId; }
    public BankTransaction getTransaction() { return transaction; }
    public String getRuleName() { return ruleName; }
    public AlertSeverity getSeverity() { return severity; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public ReviewStatus getReviewStatus() { return reviewStatus; }
    public void setReviewStatus(ReviewStatus reviewStatus) { this.reviewStatus = reviewStatus; }
}

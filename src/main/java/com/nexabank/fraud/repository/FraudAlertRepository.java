package com.nexabank.fraud.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.nexabank.fraud.model.FraudAlert;

public interface FraudAlertRepository extends JpaRepository<FraudAlert, Integer> {

    boolean existsByTransactionTxnIdAndRuleName(Integer txnId, String ruleName);

    @Query("""
            select f from FraudAlert f
            join fetch f.transaction t
            join fetch t.account a
            join fetch a.customer c
            order by f.createdAt desc, f.alertId desc
            """)
    List<FraudAlert> findAllWithDetails();
}

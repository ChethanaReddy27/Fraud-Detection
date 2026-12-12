package com.nexabank.fraud.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.nexabank.fraud.model.BankTransaction;
import com.nexabank.fraud.model.TransactionStatus;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, Integer> {

    @Query("""
            select t from BankTransaction t
            join fetch t.account a
            join fetch a.customer c
            order by t.account.accountId asc, t.txnTime asc, t.txnId asc
            """)
    List<BankTransaction> findAllOrderedWithAccountAndCustomer();

    List<BankTransaction> findByAccountAccountIdAndStatusOrderByTxnTimeAscTxnIdAsc(
            Integer accountId, TransactionStatus status);
}

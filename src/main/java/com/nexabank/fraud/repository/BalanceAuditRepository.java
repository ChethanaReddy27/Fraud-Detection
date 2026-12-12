package com.nexabank.fraud.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nexabank.fraud.model.BalanceAudit;

public interface BalanceAuditRepository extends JpaRepository<BalanceAudit, Integer> {

    List<BalanceAudit> findAllByOrderByAuditIdDesc();
}

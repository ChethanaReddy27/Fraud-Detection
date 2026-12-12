package com.nexabank.fraud.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nexabank.fraud.model.Branch;

public interface BranchRepository extends JpaRepository<Branch, Integer> {
}

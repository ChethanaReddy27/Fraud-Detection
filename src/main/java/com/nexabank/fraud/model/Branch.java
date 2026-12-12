package com.nexabank.fraud.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "branches")
public class Branch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer branchId;

    @Column(nullable = false, length = 50)
    private String branchName;

    @Column(nullable = false, length = 50)
    private String city;

    protected Branch() { }

    public Branch(String branchName, String city) {
        this.branchName = branchName;
        this.city = city;
    }

    public Integer getBranchId() { return branchId; }
    public String getBranchName() { return branchName; }
    public String getCity() { return city; }
}

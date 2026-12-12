package com.nexabank.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import com.nexabank.fraud.repository.BalanceAuditRepository;
import com.nexabank.fraud.repository.FraudAlertRepository;
import com.nexabank.fraud.service.AnalyticsService;
import com.nexabank.fraud.service.FraudRuleService;

@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class FraudDetectionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FraudAlertRepository fraudAlertRepository;

    @Autowired
    private BalanceAuditRepository balanceAuditRepository;

    @Autowired
    private AnalyticsService analyticsService;

    @Autowired
    private FraudRuleService fraudRuleService;

    @Test
    @Order(1)
    void seededPlantedFraudScenariosAreDetectedOnStartup() {
        var alerts = fraudAlertRepository.findAll();
        // 2 HIGH_VALUE_TXN + 2 RAPID_FIRE_TXNS + 1 IMPOSSIBLE_TRAVEL + 2 KYC_PENDING_LARGE_TXN + 1 MIDNIGHT_WITHDRAWAL
        assertThat(alerts).hasSize(8);
        assertThat(alerts).extracting("ruleName").containsExactlyInAnyOrder(
                FraudRuleService.RULE_HIGH_VALUE,
                FraudRuleService.RULE_HIGH_VALUE,
                FraudRuleService.RULE_RAPID_FIRE,
                FraudRuleService.RULE_RAPID_FIRE,
                FraudRuleService.RULE_IMPOSSIBLE_TRAVEL,
                FraudRuleService.RULE_KYC_PENDING_LARGE,
                FraudRuleService.RULE_KYC_PENDING_LARGE,
                FraudRuleService.RULE_MIDNIGHT_WITHDRAWAL
        );

        // Re-running rules is completely idempotent
        var rerun = fraudRuleService.runAllRules();
        assertThat(rerun.newAlertsCreated()).isZero();
        assertThat(rerun.totalAlertsNow()).isEqualTo(8);
    }

    @Test
    @Order(2)
    void analyticsQueriesReturnExpectedResults() throws Exception {
        // Q6: Dormant accounts (> 90 days before 2026-11-25) -> accounts 10 and 8
        var dormant = analyticsService.getDormantAccounts(90);
        assertThat(dormant).extracting("accountId").containsExactly(10, 8);

        // Q9: Account 6 (1 HIGH + 2 MEDIUM = 11) and Account 4 (2 HIGH = 10) are CRITICAL
        var risks = analyticsService.getAccountRiskViews();
        assertThat(risks.get(0).accountId()).isEqualTo(6);
        assertThat(risks.get(0).riskScore()).isEqualTo(11L);
        assertThat(risks.get(0).riskLevel()).isEqualTo("CRITICAL - freeze & investigate");

        mockMvc.perform(get("/api/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeAccounts").value(10))
                .andExpect(jsonPath("$.openAlerts").value(8))
                .andExpect(jsonPath("$.criticalAccounts").value(2));

        mockMvc.perform(get("/api/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].branchName").value("Chennai Central"));

        mockMvc.perform(get("/api/analytics/top-customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].rank").value(1))
                .andExpect(jsonPath("$[0].fullName").value("Suresh Reddy"));

        mockMvc.perform(get("/api/analytics/channel-failures"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/accounts/1/ledger"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].runningNet").value(85000));
    }

    @Test
    @Order(3)
    void transferProcedureHandlesValidationInsufficientFundsAndAudit() throws Exception {
        // Same-account validation error
        mockMvc.perform(post("/api/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": 1,
                                  "toAccountId": 1,
                                  "amount": 500,
                                  "channel": "UPI",
                                  "city": "Hyderabad"
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Insufficient balance records FAILED attempt without modifying balance
        mockMvc.perform(post("/api/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": 8,
                                  "toAccountId": 1,
                                  "amount": 999999,
                                  "channel": "UPI",
                                  "city": "Mumbai"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("FAILED: insufficient balance"))
                .andExpect(jsonPath("$.fromBalanceAfter").value(8000));

        // Valid transfer succeeds and records 2 balance_audit rows
        mockMvc.perform(post("/api/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": 1,
                                  "toAccountId": 3,
                                  "amount": 20000,
                                  "channel": "UPI",
                                  "city": "Hyderabad"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("SUCCESS"))
                .andExpect(jsonPath("$.fromBalanceAfter").value(130000));

        assertThat(balanceAuditRepository.findAll()).hasSize(2);
    }

    @Test
    @Order(4)
    void midnightWithdrawalTriggersAlertAndAccountFreezeBlocksTransfers() throws Exception {
        // Record a midnight withdrawal (02:15 AM, >= 50,000) -> triggers MIDNIGHT_WITHDRAWAL
        mockMvc.perform(post("/api/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "accountId": 4,
                                  "txnType": "WITHDRAWAL",
                                  "amount": 75000,
                                  "channel": "ATM",
                                  "city": "Chennai",
                                  "txnTime": "2026-11-26T02:15:00"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("SUCCESS"))
                .andExpect(jsonPath("$.alertsTriggered").value(1));

        // Freeze account 4 -> transfer from account 4 should fail with 422
        mockMvc.perform(patch("/api/accounts/4/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "FROZEN"}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": 4,
                                  "toAccountId": 1,
                                  "amount": 1000,
                                  "channel": "UPI",
                                  "city": "Chennai"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity());

        // Review an alert
        Integer firstAlertId = fraudAlertRepository.findAll().get(0).getAlertId();
        mockMvc.perform(patch("/api/alerts/" + firstAlertId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reviewStatus": "REVIEWED"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("REVIEWED"));
    }
}

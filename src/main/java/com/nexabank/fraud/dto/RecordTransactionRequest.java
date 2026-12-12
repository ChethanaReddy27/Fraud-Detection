package com.nexabank.fraud.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.nexabank.fraud.model.Channel;
import com.nexabank.fraud.model.TransactionType;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record RecordTransactionRequest(
        @NotNull(message = "accountId is required") Integer accountId,
        @NotNull(message = "txnType is required") TransactionType txnType,
        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", message = "amount must be greater than zero")
        BigDecimal amount,
        @NotNull(message = "channel is required") Channel channel,
        @NotBlank(message = "city is required") String city,
        LocalDateTime txnTime) {
}

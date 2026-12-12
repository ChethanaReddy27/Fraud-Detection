package com.nexabank.fraud.dto;

import java.math.BigDecimal;

import com.nexabank.fraud.model.Channel;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record TransferRequest(
        @NotNull(message = "fromAccountId is required") Integer fromAccountId,
        @NotNull(message = "toAccountId is required") Integer toAccountId,
        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", message = "amount must be greater than zero")
        BigDecimal amount,
        @NotNull(message = "channel is required") Channel channel,
        @NotBlank(message = "city is required") String city) {
}

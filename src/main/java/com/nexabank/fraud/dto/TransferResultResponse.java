package com.nexabank.fraud.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransferResultResponse(
        String result,
        Integer fromAccountId,
        Integer toAccountId,
        BigDecimal amount,
        BigDecimal fromBalanceAfter,
        int alertsTriggered,
        LocalDateTime timestamp) {
}

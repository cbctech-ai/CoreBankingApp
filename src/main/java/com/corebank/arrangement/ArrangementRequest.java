package com.corebank.arrangement;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Creates an arrangement from a product.
 * amount and termMonths are required for LENDING and DEPOSITS.
 * conditions: negotiated values per property, e.g. {"PRINCIPALINT": {"rate": "11.5"}}. Only attributes the
 * product marks as negotiable may be given, within their ranges.
 */
public record ArrangementRequest(
        @NotBlank String productId,
        @NotBlank String customerId,
        String currency,
        String settlementAccount,
        @DecimalMin("0.01") BigDecimal amount,
        Integer termMonths,
        Map<String, Map<String, String>> conditions) {
}

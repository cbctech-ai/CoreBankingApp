package com.corebank.arrangement;

import jakarta.validation.constraints.NotNull;

import java.util.Map;

/**
 * REPAY: inputs {"amount": "500"} (optional; default pays everything due).
 * CHANGE_CONDITION: propertyId plus attributes, e.g. {"propertyId": "PRINCIPALINT", "attributes": {"rate": "9"}}.
 * PAYOFF, CLOSE: no inputs.
 */
public record ActivityRequest(@NotNull ActivityType activityType, String propertyId, Map<String, String> attributes,
                              Map<String, String> inputs) {
}

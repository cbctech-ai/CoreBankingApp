package com.corebank.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What a module tells the accounting engine: the event type, the accounts playing each role and the
 * amounts by type. The accounting rules decide which entries this becomes.
 * amountCurrencies: currency of an amount type when it differs from the event currency (cross-currency events).
 * valueDate: null means today; a later date holds the event until that date, an earlier one back-values it.
 */
public record EventRequest(String eventType, String sourceRef, String currency, String narrative,
                           Map<String, String> roles, Map<String, BigDecimal> amounts, Boolean checkFunds,
                           Map<String, String> amountCurrencies, LocalDate valueDate) {

    public EventRequest {
        roles = roles == null ? new LinkedHashMap<>() : roles;
        amounts = amounts == null ? new LinkedHashMap<>() : amounts;
        amountCurrencies = amountCurrencies == null ? new LinkedHashMap<>() : amountCurrencies;
    }

    public String currencyOf(String amountType) { return amountCurrencies.getOrDefault(amountType, currency); }

    public static Builder of(String eventType, String currency) { return new Builder(eventType, currency); }

    public static final class Builder {
        private final String eventType;
        private final String currency;
        private String sourceRef;
        private String narrative;
        private Boolean checkFunds;
        private LocalDate valueDate;
        private final Map<String, String> roles = new LinkedHashMap<>();
        private final Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        private final Map<String, String> amountCurrencies = new LinkedHashMap<>();

        private Builder(String eventType, String currency) {
            this.eventType = eventType;
            this.currency = currency;
        }

        public Builder source(String ref) { this.sourceRef = ref; return this; }
        public Builder narrative(String n) { this.narrative = n; return this; }
        public Builder role(String role, String account) { if (account != null) roles.put(role, account); return this; }
        public Builder amount(String type, BigDecimal amount) { if (amount != null && amount.signum() != 0) amounts.put(type, amount); return this; }
        public Builder amount(String type, BigDecimal amount, String currency) {
            if (amount != null && amount.signum() != 0) {
                amounts.put(type, amount);
                if (currency != null && !currency.equals(this.currency)) amountCurrencies.put(type, currency);
            }
            return this;
        }
        public Builder checkFunds(Boolean check) { this.checkFunds = check; return this; }
        public Builder valueDate(LocalDate d) { this.valueDate = d; return this; }
        public EventRequest build() {
            return new EventRequest(eventType, sourceRef, currency, narrative, roles, amounts, checkFunds, amountCurrencies, valueDate);
        }
    }
}

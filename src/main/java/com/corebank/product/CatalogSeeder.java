package com.corebank.product;

import com.corebank.account.AccountCategory;
import com.corebank.product.ProductRequests.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static java.util.Map.entry;

/**
 * Starter catalogue loaded on first start: properties, four product groups and one product in each.
 * Everything here can be changed or extended through the catalogue API.
 */
@Component
public class CatalogSeeder {

    private static final String MAKER = "SYSTEM";
    private static final String CHECKER = "SYSTEM_INIT";

    private final ProductCatalogService catalog;

    public CatalogSeeder(ProductCatalogService catalog) {
        this.catalog = catalog;
    }

    @Transactional
    public void seedIfEmpty(String currency) {
        if (!catalog.listProperties().isEmpty()) return;

        prop("CRINTEREST", PropertyClass.INTEREST, "Credit interest on account balances");
        prop("PRINCIPALINT", PropertyClass.INTEREST, "Interest on loan principal");
        prop("DEPOSITINT", PropertyClass.INTEREST, "Interest on term deposits");
        prop("TERMAMOUNT", PropertyClass.TERM_AMOUNT, "Amount and term");
        prop("SCHEDULE", PropertyClass.PAYMENT_SCHEDULE, "Repayment schedule");
        prop("ARRFEE", PropertyClass.CHARGE, "Arrangement fee at start");
        prop("PAYOFFFEE", PropertyClass.CHARGE, "Early repayment fee");
        prop("BREAKFEE", PropertyClass.CHARGE, "Early withdrawal penalty");
        prop("OVERDRAFT", PropertyClass.LIMIT, "Overdraft limit");
        prop("LOANINSURANCE", PropertyClass.INSURANCE, "Life and disability cover on loans");

        catalog.createGroup(new GroupRequest("CURRENT.ACCOUNTS", ProductLine.ACCOUNTS, "Current accounts",
                AccountCategory.CURRENT, List.of("CRINTEREST", "OVERDRAFT", "ARRFEE"), List.of()));
        catalog.createGroup(new GroupRequest("SAVINGS.ACCOUNTS", ProductLine.ACCOUNTS, "Savings accounts",
                AccountCategory.SAVINGS, List.of("CRINTEREST"), List.of("CRINTEREST")));
        catalog.createGroup(new GroupRequest("PERSONAL.LOANS", ProductLine.LENDING, "Personal loans", null,
                List.of("TERMAMOUNT", "PRINCIPALINT", "SCHEDULE", "ARRFEE", "PAYOFFFEE", "LOANINSURANCE"),
                List.of("TERMAMOUNT", "PRINCIPALINT", "SCHEDULE")));
        catalog.createGroup(new GroupRequest("TERM.DEPOSITS", ProductLine.DEPOSITS, "Fixed term deposits", null,
                List.of("TERMAMOUNT", "DEPOSITINT", "BREAKFEE"), List.of("TERMAMOUNT", "DEPOSITINT")));

        List<String> accountCurrencies = new java.util.ArrayList<>(List.of(currency));
        for (String c : List.of("EUR", "GBP")) if (!accountCurrencies.contains(c)) accountCurrencies.add(c);

        product("CURRENT.ACCOUNT", "CURRENT.ACCOUNTS", "Everyday current account", accountCurrencies, List.of(
                cond("CRINTEREST", Map.of("rate", "0", "dayBasis", "ACT365"), Map.of()),
                cond("OVERDRAFT", Map.of("overdraftLimit", "0"), Map.of("overdraftLimit", "0..5000"))));

        product("SAVINGS.ACCOUNT", "SAVINGS.ACCOUNTS", "Savings account", accountCurrencies, List.of(
                cond("CRINTEREST", Map.of("rate", "3", "dayBasis", "ACT365"), Map.of("rate", "0..5"))));

        product("PERSONAL.LOAN", "PERSONAL.LOANS", "Personal loan", List.of(currency), List.of(
                cond("TERMAMOUNT", Map.of("minAmount", "1000", "maxAmount", "50000", "minTermMonths", "6", "maxTermMonths", "60"), Map.of()),
                cond("PRINCIPALINT", Map.of("rate", "12", "dayBasis", "ACT365"), Map.of("rate", "9..15")),
                cond("SCHEDULE", Map.of("repaymentType", "ANNUITY", "frequencyMonths", "1"), Map.of("repaymentType", "*")),
                cond("ARRFEE", Map.of("event", "NEW", "percentage", "1", "minimum", "50"), Map.of()),
                cond("PAYOFFFEE", Map.of("event", "PAYOFF", "percentage", "2"), Map.of("percentage", "0..2")),
                cond("LOANINSURANCE", Map.of("insured", "true", "premiumRate", "1"), Map.ofEntries(
                        entry("insured", "*"), entry("provider", "*"), entry("insuredCustomerId", "*"),
                        entry("insuranceType", "*"), entry("lifeCover", "*"), entry("lifeCoverAmount", "*"),
                        entry("disabilityCover", "*"), entry("disabilityCoverAmount", "*"),
                        entry("premiumAmount", "*"), entry("reason", "*")))));

        product("FIXED.DEPOSIT", "TERM.DEPOSITS", "Fixed term deposit", List.of(currency), List.of(
                cond("TERMAMOUNT", Map.of("minAmount", "1000", "minTermMonths", "3", "maxTermMonths", "60"), Map.of()),
                cond("DEPOSITINT", Map.of("rate", "5", "dayBasis", "ACT365"), Map.of("rate", "4..6")),
                cond("BREAKFEE", Map.of("event", "PAYOFF", "percentage", "1"), Map.of())));
    }

    private void prop(String id, PropertyClass pc, String description) {
        catalog.createProperty(new PropertyRequest(id, pc, description));
    }

    private static ConditionRequest cond(String prop, Map<String, String> attrs, Map<String, String> negotiable) {
        return new ConditionRequest(prop, attrs, negotiable);
    }

    private void product(String id, String group, String description, List<String> currencies, List<ConditionRequest> conds) {
        ProductVersion v = catalog.createProduct(new ProductRequest(id, group, description, currencies, null, conds), MAKER);
        catalog.authoriseVersion(id, v.getVersionNo(), CHECKER);
    }
}

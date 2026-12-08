package com.corebank.mfi;

import com.corebank.product.*;
import com.corebank.product.ProductRequests.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Adds the microfinance starter set when it is missing: the MICROFINANCE.LOANS product group and a JLG.LOAN
 * product (weekly by default, frequency and dates set from the centre, no prepayment penalty as the RBI requires,
 * repaid at centre meetings only: close of business does not take unpaid instalments from savings),
 * plus the default limits.
 */
@Component
public class MfiSeeder {

    private final ProductCatalogService catalog;
    private final MfiSetupService setup;

    public MfiSeeder(ProductCatalogService catalog, MfiSetupService setup) {
        this.catalog = catalog;
        this.setup = setup;
    }

    @Transactional
    public void seedIfMissing(String currency) {
        setup.parameters();
        List<String> props = catalog.listProperties().stream().map(ProductProperty::getId).toList();
        if (!props.containsAll(List.of("TERMAMOUNT", "PRINCIPALINT", "SCHEDULE", "ARRFEE"))) return;
        if (catalog.listGroups().stream().noneMatch(g -> g.getId().equals("MICROFINANCE.LOANS"))) {
            catalog.createGroup(new GroupRequest("MICROFINANCE.LOANS", ProductLine.LENDING, "Microfinance group loans (JLG and SHG)", null,
                    List.of("TERMAMOUNT", "PRINCIPALINT", "SCHEDULE", "ARRFEE"), List.of("TERMAMOUNT", "PRINCIPALINT", "SCHEDULE")));
        }
        if (catalog.listProducts().stream().noneMatch(p -> p.getId().equals("JLG.LOAN"))) {
            ProductVersion v = catalog.createProduct(new ProductRequest("JLG.LOAN", "MICROFINANCE.LOANS",
                    "Joint liability group loan", List.of(currency), null, List.of(
                    new ConditionRequest("TERMAMOUNT", Map.of("minAmount", "5000", "maxAmount", "100000",
                            "minTermMonths", "6", "maxTermMonths", "24"), Map.of()),
                    new ConditionRequest("PRINCIPALINT", Map.of("rate", "24", "dayBasis", "ACT365"), Map.of("rate", "18..26")),
                    new ConditionRequest("SCHEDULE", Map.of("repaymentType", "ANNUITY", "frequency", "WEEKLY", "autoCollect", "false"),
                            Map.of("frequency", "*", "firstDueDate", "*", "instalments", "1..104")),
                    new ConditionRequest("ARRFEE", Map.of("event", "NEW", "percentage", "1"), Map.of()))), "SYSTEM");
            catalog.authoriseVersion("JLG.LOAN", v.getVersionNo(), "SYSTEM_INIT");
        }
    }
}

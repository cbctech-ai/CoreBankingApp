package com.corebank.product;

import com.corebank.account.AccountCategory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class ProductRequests {
    private ProductRequests() {}

    public record PropertyRequest(@NotBlank String id, @NotNull PropertyClass propertyClass, String description) {}

    public record GroupRequest(@NotBlank String id, @NotNull ProductLine line, String description,
                               AccountCategory accountCategory, @NotEmpty List<String> properties,
                               List<String> mandatoryProperties) {}

    public record ConditionRequest(@NotBlank String propertyId, @NotNull Map<String, String> attributes,
                                   Map<String, String> negotiable) {}

    /** Creates the product and its first version. */
    public record ProductRequest(@NotBlank String id, @NotBlank String groupId, String description,
                                 @NotEmpty List<String> currencies, LocalDate effectiveDate,
                                 @NotEmpty List<@Valid ConditionRequest> conditions) {}

    /**
     * A new dated version. Conditions given here replace the same property's conditions from the
     * previous version; properties not mentioned are copied over unchanged.
     */
    public record VersionRequest(@NotNull LocalDate effectiveDate, @NotEmpty List<@Valid ConditionRequest> conditions) {}
}

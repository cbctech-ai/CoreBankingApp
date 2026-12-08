package com.corebank.customer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Past;

import java.time.LocalDate;

public record CustomerRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z][A-Za-z0-9.]{2,19}", message = "3-20 letters/digits, starting with a letter") String mnemonic,
        @NotBlank String shortName,
        String fullName,
        @NotNull Customer.CustomerType type,
        @Past LocalDate dateOfBirth,
        String nationality,
        String residence,
        String sector,
        String industry,
        String email,
        String phone,
        String address,
        String idDocumentType,
        String idDocumentNumber,
        String riskRating) {
}

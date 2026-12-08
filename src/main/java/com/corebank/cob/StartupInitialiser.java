package com.corebank.cob;

import com.corebank.account.AccountService;
import com.corebank.common.BankDateService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Makes sure the bank date, the local-currency internal accounts and the starter product catalogue exist. */
@Component
public class StartupInitialiser implements ApplicationRunner {

    private final AccountService accounts;
    private final com.corebank.product.CatalogSeeder seeder;
    private final com.corebank.accounting.AccountingSeeder accountingSeeder;
    private final BankDateService dates;
    private final com.corebank.mfi.MfiSeeder mfiSeeder;
    private final String localCurrency;

    public StartupInitialiser(AccountService accounts, com.corebank.product.CatalogSeeder seeder,
                              com.corebank.accounting.AccountingSeeder accountingSeeder, BankDateService dates,
                              com.corebank.mfi.MfiSeeder mfiSeeder,
                              @Value("${bank.local-currency:USD}") String localCurrency) {
        this.accounts = accounts;
        this.seeder = seeder;
        this.accountingSeeder = accountingSeeder;
        this.dates = dates;
        this.mfiSeeder = mfiSeeder;
        this.localCurrency = localCurrency;
    }

    @Override
    public void run(ApplicationArguments args) {
        dates.current();
        accounts.ensureInternalAccounts(localCurrency);
        accountingSeeder.seedIfEmpty();
        seeder.seedIfEmpty(localCurrency);
        mfiSeeder.seedIfMissing(localCurrency);
    }
}

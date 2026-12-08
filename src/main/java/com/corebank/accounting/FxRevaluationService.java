package com.corebank.accounting;

import com.corebank.account.Account;
import com.corebank.account.AccountService;
import com.corebank.account.InternalAccounts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Revalues the bank's currency positions. Every cross-currency deal leaves a balance in the position account of each
 * currency. Valued at today's mid rates, the positions should net to zero in local currency; whatever they do not net
 * to is the bank's foreign exchange gain or loss so far. Revaluation books the change to P&L against the local-currency
 * position, so after each run the positions net to zero again.
 */
@Service
@Transactional
public class FxRevaluationService {

    private final AccountService accounts;
    private final AccountingService accounting;
    private final FxService fx;

    public FxRevaluationService(AccountService accounts, AccountingService accounting, FxService fx) {
        this.accounts = accounts;
        this.accounting = accounting;
        this.fx = fx;
    }

    /** Net local-currency value of all position accounts at the mid rates of a date, by currency. */
    @Transactional(readOnly = true)
    public Map<String, Object> positions(LocalDate date) {
        Map<String, Object> byCcy = new LinkedHashMap<>();
        BigDecimal net = BigDecimal.ZERO;
        for (Account a : accounts.list()) {
            if (!InternalAccounts.POSITION.equals(a.getInternalCode())) continue;
            BigDecimal lcy = fx.toLcy(a.getBalance(), a.getCurrency(), date);
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("account", a.getAccountNumber());
            r.put("balance", a.getBalance());
            r.put("midRate", fx.mid(a.getCurrency(), date));
            r.put("balanceLcy", lcy);
            byCcy.put(a.getCurrency(), r);
            net = net.add(lcy);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", date);
        out.put("positions", byCcy);
        out.put("unrealisedLcy", net);
        return out;
    }

    /** Books the revaluation result for a date. Returns the amount booked (positive gain, negative loss). */
    public BigDecimal revalue(LocalDate date) {
        BigDecimal net = (BigDecimal) positions(date).get("unrealisedLcy");
        if (net.signum() == 0) return BigDecimal.ZERO;
        accounting.raise(EventRequest.of(Events.FX_REVALUATION, fx.localCurrency()).source("REVAL-" + date)
                .narrative("Currency revaluation " + date)
                .amount(net.signum() > 0 ? "GAIN" : "LOSS", net.abs()).build());
        return net;
    }
}

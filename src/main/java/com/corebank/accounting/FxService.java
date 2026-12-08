package com.corebank.accounting;

import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/** Exchange rates against the local currency, conversions and local-currency equivalents. */
@Service
@Transactional
public class FxService {

    private final FxRateRepository rates;
    private final BankDateService dates;
    private final String localCurrency;

    public FxService(FxRateRepository rates, BankDateService dates, @Value("${bank.local-currency:USD}") String localCurrency) {
        this.rates = rates;
        this.dates = dates;
        this.localCurrency = localCurrency;
    }

    public String localCurrency() { return localCurrency; }

    public boolean isLocal(String currency) { return localCurrency.equals(currency); }

    public FxRate setRate(String currency, LocalDate effectiveDate, BigDecimal midRate, BigDecimal spreadPercent, String user) {
        if (currency == null || currency.length() != 3) throw BusinessException.badRequest("Currency must be a 3-letter code");
        String ccy = currency.toUpperCase();
        if (isLocal(ccy)) throw BusinessException.badRequest(ccy + " is the local currency; its rate is always 1");
        if (midRate == null || midRate.signum() <= 0) throw BusinessException.badRequest("Mid rate must be positive");
        if (spreadPercent != null && (spreadPercent.signum() < 0 || spreadPercent.compareTo(BigDecimal.TEN) > 0)) {
            throw BusinessException.badRequest("Spread must be between 0 and 10 percent");
        }
        return rates.save(new FxRate(ccy, effectiveDate != null ? effectiveDate : dates.today(), midRate, spreadPercent, user));
    }

    /** Mid rate in force on a date (local-currency units per unit). */
    @Transactional(readOnly = true)
    public BigDecimal mid(String currency, LocalDate date) {
        if (isLocal(currency)) return BigDecimal.ONE;
        return rate(currency, date).getMidRate();
    }

    @Transactional(readOnly = true)
    public FxRate rate(String currency, LocalDate date) {
        return rates.findFirstByCurrencyAndEffectiveDateLessThanEqualOrderByEffectiveDateDescIdDesc(currency, date)
                .orElseThrow(() -> BusinessException.badRequest("No exchange rate for " + currency + " on " + date));
    }

    @Transactional(readOnly = true)
    public boolean hasRate(String currency, LocalDate date) {
        return isLocal(currency) || rates.findFirstByCurrencyAndEffectiveDateLessThanEqualOrderByEffectiveDateDescIdDesc(currency, date).isPresent();
    }

    @Transactional(readOnly = true)
    public BigDecimal toLcy(BigDecimal amount, String currency, LocalDate date) {
        if (isLocal(currency)) return amount;
        return amount.multiply(mid(currency, date)).setScale(2, RoundingMode.HALF_EVEN);
    }

    public record Conversion(String fromCurrency, BigDecimal fromAmount, String toCurrency, BigDecimal toAmount,
                             BigDecimal customerRate, BigDecimal midRate) {}

    /**
     * Converts an amount the customer pays in one currency into the amount received in another.
     * With customerRate the bank's spread applies on each foreign side: it buys the currency it receives
     * below mid and sells the currency it pays out above mid.
     */
    @Transactional(readOnly = true)
    public Conversion convert(BigDecimal amount, String from, String to, LocalDate date, boolean customerRate) {
        if (from.equals(to)) return new Conversion(from, amount, to, amount, BigDecimal.ONE, BigDecimal.ONE);
        BigDecimal buy = mid(from, date), sell = mid(to, date);
        BigDecimal mid = buy.divide(sell, MathContext.DECIMAL64);
        if (customerRate) {
            if (!isLocal(from)) buy = buy.multiply(BigDecimal.ONE.subtract(pct(rate(from, date).getSpreadPercent())));
            if (!isLocal(to)) sell = sell.multiply(BigDecimal.ONE.add(pct(rate(to, date).getSpreadPercent())));
        }
        BigDecimal r = buy.divide(sell, MathContext.DECIMAL64);
        return new Conversion(from, amount, to, amount.multiply(r).setScale(2, RoundingMode.HALF_DOWN),
                r.setScale(8, RoundingMode.HALF_UP), mid.setScale(8, RoundingMode.HALF_UP));
    }

    private static BigDecimal pct(BigDecimal p) { return p.divide(BigDecimal.valueOf(100), MathContext.DECIMAL64); }

    /** Latest rate per currency on a date. */
    @Transactional(readOnly = true)
    public List<FxRate> current(LocalDate date) {
        Map<String, FxRate> out = new TreeMap<>();
        for (FxRate r : rates.findAllByOrderByCurrencyAscEffectiveDateDescIdDesc()) {
            if (!r.getEffectiveDate().isAfter(date)) out.putIfAbsent(r.getCurrency(), r);
        }
        return new ArrayList<>(out.values());
    }

    @Transactional(readOnly = true)
    public List<FxRate> history(String currency) { return rates.findByCurrencyOrderByEffectiveDateDescIdDesc(currency.toUpperCase()); }

    /** Foreign currencies that have a rate, plus the local currency. */
    @Transactional(readOnly = true)
    public List<String> currencies() {
        Set<String> s = new TreeSet<>();
        s.add(localCurrency);
        rates.findAll().forEach(r -> s.add(r.getCurrency()));
        return new ArrayList<>(s);
    }

    public long count() { return rates.count(); }
}

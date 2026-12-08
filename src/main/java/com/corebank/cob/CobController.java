package com.corebank.cob;

import com.corebank.common.BankDate;
import com.corebank.common.BankDateService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/cob")
public class CobController {

    private final CloseOfBusinessService cob;
    private final BankDateService dates;

    public CobController(CloseOfBusinessService cob, BankDateService dates) {
        this.cob = cob;
        this.dates = dates;
    }

    @GetMapping("/date")
    public BankDate date() {
        return dates.current();
    }

    @PostMapping("/run")
    public Map<String, Object> run() {
        return cob.run();
    }

    /** Runs close of business several times in a row (handy for testing month-end and loan due dates). */
    @PostMapping("/run-days")
    public Map<String, Object> runDays(@RequestParam int days) {
        Map<String, Object> last = Map.of();
        for (int i = 0; i < Math.min(days, 400); i++) last = cob.run();
        return last;
    }
}

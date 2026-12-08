package com.corebank.arrangement;

import com.corebank.product.Conditions;
import com.corebank.product.PropertyClass;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class ConditionService {

    private final ArrangementConditionRepository repo;

    public ConditionService(ArrangementConditionRepository repo) {
        this.repo = repo;
    }

    /** For each property, the latest condition with an effective date on or before the given date. */
    @Transactional(readOnly = true)
    public ConditionSet onDate(String arrangementId, LocalDate date) {
        ConditionSet set = new ConditionSet();
        // Ordered by property, then effective date, then id: later rows overwrite earlier ones.
        for (ArrangementCondition c : repo.findByArrangementIdOrderByPropertyIdAscEffectiveDateAscIdAsc(arrangementId)) {
            if (c.getEffectiveDate().isAfter(date)) continue;
            set.put(new Conditions(c.getPropertyId(), c.getPropertyClass(), c.getAttributes()));
        }
        return set;
    }

    @Transactional(readOnly = true)
    public List<ArrangementCondition> history(String arrangementId) {
        return repo.findByArrangementIdOrderByPropertyIdAscEffectiveDateAscIdAsc(arrangementId);
    }

    public ArrangementCondition add(String arrangementId, String propertyId, PropertyClass pc, LocalDate effective,
                                    String activityRef, Map<String, String> attributes) {
        return repo.save(new ArrangementCondition(arrangementId, propertyId, pc, effective, activityRef, attributes));
    }
}

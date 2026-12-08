package com.corebank.product;

import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.RecordStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
@Transactional
public class ProductCatalogService {

    private final ProductPropertyRepository properties;
    private final ProductGroupRepository groups;
    private final ProductRepository products;
    private final ProductVersionRepository versions;
    private final BankDateService dates;

    public ProductCatalogService(ProductPropertyRepository properties, ProductGroupRepository groups,
                                 ProductRepository products, ProductVersionRepository versions, BankDateService dates) {
        this.properties = properties;
        this.groups = groups;
        this.products = products;
        this.versions = versions;
        this.dates = dates;
    }

    // ---------------------------------------------------------------- properties and groups

    public ProductProperty createProperty(ProductRequests.PropertyRequest r) {
        String id = r.id().toUpperCase();
        if (properties.existsById(id)) throw BusinessException.badRequest("Property " + id + " already exists");
        return properties.save(new ProductProperty(id, r.propertyClass(), r.description()));
    }

    public ProductGroup createGroup(ProductRequests.GroupRequest r) {
        String id = r.id().toUpperCase();
        if (groups.existsById(id)) throw BusinessException.badRequest("Product group " + id + " already exists");
        List<String> props = r.properties().stream().map(String::toUpperCase).toList();
        for (String p : props) {
            ProductProperty prop = property(p);
            if (!prop.getPropertyClass().getLines().contains(r.line())) {
                throw BusinessException.badRequest("Property " + p + " (" + prop.getPropertyClass() + ") cannot be used in " + r.line());
            }
        }
        List<String> mandatory = r.mandatoryProperties() == null ? List.of()
                : r.mandatoryProperties().stream().map(String::toUpperCase).toList();
        if (!props.containsAll(mandatory)) throw BusinessException.badRequest("Mandatory properties must be part of the group");
        var category = r.accountCategory() != null ? r.accountCategory() : r.line().defaultCategory();
        if (r.line() == ProductLine.ACCOUNTS && category != com.corebank.account.AccountCategory.CURRENT
                && category != com.corebank.account.AccountCategory.SAVINGS) {
            throw BusinessException.badRequest("ACCOUNTS groups must use CURRENT or SAVINGS accounts");
        }
        if (r.line() != ProductLine.ACCOUNTS) category = r.line().defaultCategory();
        ProductGroup g = new ProductGroup(id, r.line(), r.description(), category);
        g.setProperties(props);
        g.setMandatoryProperties(mandatory);
        return groups.save(g);
    }

    // ---------------------------------------------------------------- products and versions

    public ProductVersion createProduct(ProductRequests.ProductRequest r, String user) {
        String id = r.id().toUpperCase();
        if (products.existsById(id)) throw BusinessException.badRequest("Product " + id + " already exists");
        ProductGroup g = group(r.groupId().toUpperCase());
        List<String> ccys = r.currencies().stream().map(String::toUpperCase).toList();
        products.save(new Product(id, g.getId(), g.getLine(), r.description(), ccys));
        ProductVersion v = new ProductVersion(id, 1, r.effectiveDate() != null ? r.effectiveDate() : dates.today());
        for (ProductRequests.ConditionRequest c : r.conditions()) v.getConditions().add(buildCondition(g, c));
        checkMandatory(g, v);
        v.markInput(user);
        return versions.save(v);
    }

    public ProductVersion newVersion(String productId, ProductRequests.VersionRequest r, String user) {
        Product p = product(productId);
        ProductGroup g = group(p.getGroupId());
        ProductVersion last = versions.findFirstByProductIdOrderByVersionNoDesc(p.getId())
                .orElseThrow(() -> BusinessException.notFound("Product version for", productId));
        if (last.getRecordStatus() == RecordStatus.UNAUTHORISED) {
            throw BusinessException.badRequest("Version " + last.getVersionNo() + " is still awaiting authorisation");
        }
        ProductVersion base = versions.findFirstByProductIdAndRecordStatusAndEffectiveDateLessThanEqualOrderByEffectiveDateDescVersionNoDesc(
                p.getId(), RecordStatus.LIVE, LocalDate.of(9999, 12, 31)).orElse(last);
        if (r.effectiveDate().isBefore(dates.today())) {
            throw BusinessException.badRequest("Effective date cannot be in the past");
        }
        ProductVersion v = new ProductVersion(p.getId(), last.getVersionNo() + 1, r.effectiveDate());
        Map<String, ProductCondition> byProp = new LinkedHashMap<>();
        for (ProductCondition c : base.getConditions()) {
            byProp.put(c.getPropertyId(), new ProductCondition(c.getPropertyId(), c.getPropertyClass(), c.getAttributes(), c.getNegotiable()));
        }
        for (ProductRequests.ConditionRequest c : r.conditions()) {
            ProductCondition built = buildCondition(g, c);
            byProp.put(built.getPropertyId(), built);
        }
        v.getConditions().addAll(byProp.values());
        checkMandatory(g, v);
        v.markInput(user);
        return versions.save(v);
    }

    public ProductVersion authoriseVersion(String productId, int versionNo, String user) {
        ProductVersion v = version(productId, versionNo);
        v.markAuthorised(user);
        return v;
    }

    public ProductVersion rejectVersion(String productId, int versionNo, String user) {
        ProductVersion v = version(productId, versionNo);
        v.markRejected(user);
        return v;
    }

    /** The authorised version in force on a date. */
    @Transactional(readOnly = true)
    public ProductVersion effective(String productId, LocalDate date) {
        product(productId);
        return versions.findFirstByProductIdAndRecordStatusAndEffectiveDateLessThanEqualOrderByEffectiveDateDescVersionNoDesc(
                        productId.toUpperCase(), RecordStatus.LIVE, date)
                .orElseThrow(() -> BusinessException.badRequest("Product " + productId + " has no authorised version effective on " + date));
    }

    // ---------------------------------------------------------------- validation

    private ProductCondition buildCondition(ProductGroup g, ProductRequests.ConditionRequest c) {
        String propId = c.propertyId().toUpperCase();
        if (!g.getProperties().contains(propId)) {
            throw BusinessException.badRequest("Property " + propId + " is not part of product group " + g.getId());
        }
        PropertyClass pc = property(propId).getPropertyClass();
        Map<String, String> attrs = normalise(pc, propId, c.attributes());
        Map<String, String> neg = new LinkedHashMap<>();
        if (c.negotiable() != null) {
            c.negotiable().forEach((attr, rule) -> {
                AttrType t = pc.type(attr);
                if (t == null) throw BusinessException.badRequest(propId + ": unknown negotiable attribute " + attr);
                String r = rule == null || rule.isBlank() ? "*" : rule.trim();
                if (!r.equals("*")) {
                    if (!t.isNumeric() || !r.contains("..")) {
                        throw BusinessException.badRequest(propId + "." + attr + ": negotiable rule must be '*' or 'min..max' for numbers");
                    }
                    String[] mm = r.split("\\.\\.", -1);
                    if (!mm[0].isEmpty()) t.normalise(attr, mm[0], List.of());
                    if (!mm[1].isEmpty()) t.normalise(attr, mm[1], List.of());
                }
                neg.put(attr, r);
            });
        }
        validateClass(pc, propId, new Conditions(propId, pc, attrs));
        return new ProductCondition(propId, pc, attrs, neg);
    }

    /** Normalises attribute values against the property class definition. */
    public Map<String, String> normalise(PropertyClass pc, String propId, Map<String, String> raw) {
        Map<String, String> out = new LinkedHashMap<>();
        raw.forEach((attr, value) -> {
            AttrType t = pc.type(attr);
            if (t == null) throw BusinessException.badRequest(propId + ": unknown attribute " + attr + " for " + pc + " " + pc.getAttributes().keySet());
            String n = t.normalise(propId + "." + attr, value, pc.choices(attr));
            if (n != null) out.put(attr, n);
        });
        return out;
    }

    /** Rules that make a condition usable, whatever product or arrangement it sits in. */
    public void validateClass(PropertyClass pc, String propId, Conditions c) {
        switch (pc) {
            case TERM_AMOUNT -> {
                range(propId, "amount", c.decimal("minAmount"), c.decimal("maxAmount"));
                range(propId, "term", toDec(c.integer("minTermMonths")), toDec(c.integer("maxTermMonths")));
            }
            case INTEREST -> {
                if (c.decimal("rate") == null) throw BusinessException.badRequest(propId + ": rate is required");
                if (c.decimal("rate").signum() < 0) throw BusinessException.badRequest(propId + ": rate cannot be negative");
            }
            case PAYMENT_SCHEDULE -> {
                if (c.text("repaymentType") == null) throw BusinessException.badRequest(propId + ": repaymentType is required");
                Integer f = c.integer("frequencyMonths");
                if (f != null && f != 1) throw BusinessException.badRequest(propId + ": frequencyMonths must be 1; use frequency WEEKLY or FORTNIGHTLY for shorter periods");
                Integer n = c.integer("instalments");
                if (n != null && n < 1) throw BusinessException.badRequest(propId + ": instalments must be at least 1");
            }
            case CHARGE -> {
                if (c.text("event") == null) throw BusinessException.badRequest(propId + ": event is required");
                if (c.decimal("amount") == null && c.decimal("percentage") == null) {
                    throw BusinessException.badRequest(propId + ": give an amount or a percentage");
                }
            }
            case LIMIT -> {
                if (c.decimalOrZero("overdraftLimit").signum() < 0) throw BusinessException.badRequest(propId + ": limit cannot be negative");
            }
            case INSURANCE -> { /* checked per arrangement, where the loan amount is known */ }
        }
    }

    private static BigDecimal toDec(Integer i) { return i == null ? null : BigDecimal.valueOf(i); }

    private static void range(String propId, String what, BigDecimal min, BigDecimal max) {
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw BusinessException.badRequest(propId + ": minimum " + what + " is above maximum");
        }
    }

    private void checkMandatory(ProductGroup g, ProductVersion v) {
        for (String m : g.getMandatoryProperties()) {
            if (v.condition(m) == null) throw BusinessException.badRequest("Product must define mandatory property " + m);
        }
        Set<String> seen = new HashSet<>();
        for (ProductCondition c : v.getConditions()) {
            if (!seen.add(c.getPropertyId())) throw BusinessException.badRequest("Property " + c.getPropertyId() + " is given twice");
        }
    }

    // ---------------------------------------------------------------- lookups

    @Transactional(readOnly = true)
    public ProductProperty property(String id) {
        return properties.findById(id.toUpperCase()).orElseThrow(() -> BusinessException.notFound("Property", id));
    }

    @Transactional(readOnly = true)
    public ProductGroup group(String id) {
        return groups.findById(id.toUpperCase()).orElseThrow(() -> BusinessException.notFound("Product group", id));
    }

    @Transactional(readOnly = true)
    public Product product(String id) {
        return products.findById(id.toUpperCase()).orElseThrow(() -> BusinessException.notFound("Product", id));
    }

    @Transactional(readOnly = true)
    public ProductVersion version(String productId, int versionNo) {
        return versions.findByProductIdAndVersionNo(productId.toUpperCase(), versionNo)
                .orElseThrow(() -> BusinessException.notFound("Product version", productId + "/" + versionNo));
    }

    @Transactional(readOnly = true) public List<ProductProperty> listProperties() { return properties.findAll(); }
    @Transactional(readOnly = true) public List<ProductGroup> listGroups() { return groups.findAll(); }
    @Transactional(readOnly = true) public List<Product> listProducts() { return products.findAll(); }
    @Transactional(readOnly = true) public List<ProductVersion> listVersions(String productId) {
        return versions.findByProductIdOrderByVersionNoAsc(productId.toUpperCase());
    }
    @Transactional(readOnly = true) public boolean isEmpty() { return products.count() == 0; }
}

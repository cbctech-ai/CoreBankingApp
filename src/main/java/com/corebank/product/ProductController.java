package com.corebank.product;

import com.corebank.common.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/catalog")
public class ProductController {

    private final ProductCatalogService service;
    private final com.corebank.common.BankDateService dates;

    public ProductController(ProductCatalogService service, com.corebank.common.BankDateService dates) {
        this.service = service;
        this.dates = dates;
    }

    /** The built-in property classes, their attributes and allowed values. */
    @GetMapping("/property-classes")
    public List<Map<String, Object>> propertyClasses() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PropertyClass pc : PropertyClass.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("propertyClass", pc);
            m.put("description", pc.getDescription());
            m.put("lines", pc.getLines());
            Map<String, Object> attrs = new LinkedHashMap<>();
            pc.getAttributes().forEach((a, t) -> attrs.put(a, t == AttrType.CHOICE ? t + " " + pc.choices(a) : t.toString()));
            m.put("attributes", attrs);
            out.add(m);
        }
        return out;
    }

    @GetMapping("/properties") public List<ProductProperty> properties() { return service.listProperties(); }

    @PostMapping("/properties") @ResponseStatus(HttpStatus.CREATED)
    public ProductProperty createProperty(@Valid @RequestBody ProductRequests.PropertyRequest r) { return service.createProperty(r); }

    @GetMapping("/groups") public List<ProductGroup> groups() { return service.listGroups(); }

    @PostMapping("/groups") @ResponseStatus(HttpStatus.CREATED)
    public ProductGroup createGroup(@Valid @RequestBody ProductRequests.GroupRequest r) { return service.createGroup(r); }

    @GetMapping("/products") public List<Product> products() { return service.listProducts(); }

    @PostMapping("/products") @ResponseStatus(HttpStatus.CREATED)
    public ProductVersion createProduct(@Valid @RequestBody ProductRequests.ProductRequest r,
                                        @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.createProduct(r, CurrentUser.of(user));
    }

    @GetMapping("/products/{id}/versions") public List<ProductVersion> versions(@PathVariable String id) { return service.listVersions(id); }

    @PostMapping("/products/{id}/versions") @ResponseStatus(HttpStatus.CREATED)
    public ProductVersion newVersion(@PathVariable String id, @Valid @RequestBody ProductRequests.VersionRequest r,
                                     @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.newVersion(id, r, CurrentUser.of(user));
    }

    @PostMapping("/products/{id}/versions/{no}/authorise")
    public ProductVersion authorise(@PathVariable String id, @PathVariable int no,
                                    @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.authoriseVersion(id, no, CurrentUser.of(user));
    }

    @PostMapping("/products/{id}/versions/{no}/reject")
    public ProductVersion reject(@PathVariable String id, @PathVariable int no,
                                 @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.rejectVersion(id, no, CurrentUser.of(user));
    }

    /** Conditions in force for new arrangements on a date (default: today's business date). */
    @GetMapping("/products/{id}/effective")
    public ProductVersion effective(@PathVariable String id,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.effective(id, date != null ? date : dates.today());
    }
}

package io.github.mohith027.orderflow.catalogue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import jakarta.persistence.criteria.Predicate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
@Profile("postgres")
class CatalogueController {
    private static final String CATEGORY = "[a-z][a-z0-9-]{0,39}";
    private final ProductRepository products;

    CatalogueController(ProductRepository products) {
        this.products = products;
    }

    record Item(String sku, String name, String category, long unitPricePaise, long version) {
        static Item from(Product product) {
            return new Item(product.getSku(), product.getName(), product.getCategory(),
                    product.getUnitPricePaise(), product.getVersion());
        }
    }

    record Results(List<Item> items, int page, int size, long total) {}

    enum Order { NAME, PRICE_ASC, PRICE_DESC }

    @GetMapping("/categories")
    List<String> categories() {
        return products.categories();
    }

    @GetMapping("/products/{sku}")
    Item detail(@PathVariable String sku) {
        return Item.from(requireProduct(sku));
    }

    @GetMapping("/products")
    Results browse(@RequestParam(defaultValue = "") @Size(max = 120) @Pattern(regexp = "[^\\p{Cc}]*") String q,
                   @RequestParam(required = false) @Pattern(regexp = CATEGORY) String category,
                   @RequestParam(required = false) @Min(0) Long minPaise,
                   @RequestParam(required = false) @Min(0) Long maxPaise,
                   @RequestParam(defaultValue = "NAME") Order sort,
                   @RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        if (minPaise != null && maxPaise != null && minPaise > maxPaise) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid price range.");
        }
        Sort order = switch (sort) {
            case NAME -> Sort.by("name");
            case PRICE_ASC -> Sort.by("unitPricePaise");
            case PRICE_DESC -> Sort.by("unitPricePaise").descending();
        };
        Specification<Product> filters = (product, query, cb) -> {
            var terms = new ArrayList<Predicate>();
            if (!q.isBlank()) {
                // Preserve literal substring semantics while allowing PostgreSQL trigram indexes.
                String term = q.strip().toLowerCase(Locale.ROOT)
                        .replace("!", "!!").replace("%", "!%").replace("_", "!_");
                String pattern = "%" + term + "%";
                terms.add(cb.or(cb.like(cb.lower(product.get("name")), pattern, '!'),
                        cb.like(cb.lower(product.get("sku")), pattern, '!')));
            }
            if (category != null) terms.add(cb.equal(product.get("category"), category));
            if (minPaise != null) terms.add(cb.ge(product.get("unitPricePaise"), minPaise));
            if (maxPaise != null) terms.add(cb.le(product.get("unitPricePaise"), maxPaise));
            return cb.and(terms.toArray(Predicate[]::new));
        };
        var results = products.findAll(filters, PageRequest.of(page, size, order.and(Sort.by("sku"))));
        return new Results(results.map(Item::from).getContent(), page, size, results.getTotalElements());
    }

    record Edit(@NotBlank @Size(max = 120) @Pattern(regexp = "[^\\p{Cc}]+") String name,
                @NotNull @Pattern(regexp = CATEGORY) String category,
                @NotNull @Min(1) @Max(1_000_000_000_000L) Long unitPricePaise,
                @NotNull @Min(0) Long version) {}

    @Transactional
    @PutMapping("/admin/products/{sku}")
    public Item edit(@PathVariable String sku, @Valid @RequestBody Edit input) {
        Product product = requireProduct(sku);
        if (input.version() != product.getVersion()) {
            throw new OptimisticLockingFailureException("Stale product");
        }
        product.revise(input.name().strip(), input.category(), input.unitPricePaise());
        products.flush(); // JPA checks the version again during the write.
        return Item.from(product);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail conflict() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Product changed. Reload before editing.");
    }

    private Product requireProduct(String sku) {
        return products.findById(sku).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found."));
    }
}

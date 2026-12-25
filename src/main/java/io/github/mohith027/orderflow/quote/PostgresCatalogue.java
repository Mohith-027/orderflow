package io.github.mohith027.orderflow.quote;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.mohith027.orderflow.catalogue.Product;
import io.github.mohith027.orderflow.catalogue.ProductRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("postgres")
class PostgresCatalogue implements PriceCatalogue {

    private final ProductRepository products;

    PostgresCatalogue(ProductRepository products) {
        this.products = products;
    }

    @Override
    public Map<String, Long> pricesInPaise(Set<String> skus) {
        return products.findBySkuIn(skus).stream()
                .collect(Collectors.toUnmodifiableMap(Product::getSku, Product::getUnitPricePaise));
    }
}

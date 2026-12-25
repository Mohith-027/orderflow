package io.github.mohith027.orderflow.quote;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!postgres")
class SampleCatalogue implements PriceCatalogue {

    private static final Map<String, Long> PRICES_IN_PAISE = Map.of(
            "MUG-01", 24_950L,
            "BOOK-01", 12_500L,
            "PEN-01", 1_575L);

    @Override
    public Map<String, Long> pricesInPaise(Set<String> skus) {
        return skus.stream()
                .filter(PRICES_IN_PAISE::containsKey)
                .collect(Collectors.toUnmodifiableMap(sku -> sku, PRICES_IN_PAISE::get));
    }
}

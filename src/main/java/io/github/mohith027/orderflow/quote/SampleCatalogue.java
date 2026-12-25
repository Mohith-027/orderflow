package io.github.mohith027.orderflow.quote;

import java.util.Map;
import java.util.OptionalLong;

import org.springframework.stereotype.Component;

@Component
class SampleCatalogue implements PriceCatalogue {

    private static final Map<String, Long> PRICES_IN_PAISE = Map.of(
            "MUG-01", 24_950L,
            "BOOK-01", 12_500L,
            "PEN-01", 1_575L);

    @Override
    public OptionalLong unitPricePaise(String sku) {
        Long price = PRICES_IN_PAISE.get(sku);
        return price == null ? OptionalLong.empty() : OptionalLong.of(price);
    }
}

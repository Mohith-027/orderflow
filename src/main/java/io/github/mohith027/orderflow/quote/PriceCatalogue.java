package io.github.mohith027.orderflow.quote;

import java.util.Map;
import java.util.Set;

@FunctionalInterface
interface PriceCatalogue {
    Map<String, Long> pricesInPaise(Set<String> skus);
}

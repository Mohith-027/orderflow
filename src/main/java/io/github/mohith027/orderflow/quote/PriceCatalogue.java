package io.github.mohith027.orderflow.quote;

import java.util.OptionalLong;

@FunctionalInterface
interface PriceCatalogue {
    OptionalLong unitPricePaise(String sku);
}

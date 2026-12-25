package io.github.mohith027.orderflow.quote;

import java.util.List;

public record Quote(String currency, List<Line> items, long subtotalPaise) {

    public Quote {
        items = List.copyOf(items);
    }

    public record Line(String sku, int quantity, long unitPricePaise, long lineTotalPaise) {
    }
}

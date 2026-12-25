package io.github.mohith027.orderflow.quote;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

@Service
class QuoteService {

    private final PriceCatalogue catalogue;

    QuoteService(PriceCatalogue catalogue) {
        this.catalogue = catalogue;
    }

    Quote calculate(QuoteRequest request) {
        Set<String> seen = new HashSet<>();
        for (var item : request.items()) {
            if (!seen.add(item.sku())) {
                throw new InvalidQuoteException("Duplicate SKU " + item.sku() + ". Use one line per SKU.");
            }
        }
        var prices = catalogue.pricesInPaise(seen);
        List<Quote.Line> lines = new ArrayList<>();
        long subtotal = 0;
        for (var item : request.items()) {
            Long price = prices.get(item.sku());
            if (price == null) {
                throw new InvalidQuoteException("Unknown SKU " + item.sku() + ".");
            }
            long lineTotal = Math.multiplyExact(price, item.quantity());
            subtotal = Math.addExact(subtotal, lineTotal);
            lines.add(new Quote.Line(item.sku(), item.quantity(), price, lineTotal));
        }
        return new Quote("INR", lines, subtotal);
    }
}

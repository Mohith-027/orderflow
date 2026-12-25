package io.github.mohith027.orderflow.quote;

import java.util.List;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuoteServiceTests {

    @Test
    void pricesLinesInOrderWithoutLosingPaise() {
        var service = new QuoteService(sku -> OptionalLong.of(sku.equals("A") ? 201L : 99L));
        var request = new QuoteRequest(List.of(
                new QuoteRequest.Item("A", 3),
                new QuoteRequest.Item("B", 2)));

        var quote = service.calculate(request);

        assertThat(quote.items()).containsExactly(
                new Quote.Line("A", 3, 201, 603),
                new Quote.Line("B", 2, 99, 198));
        assertThat(quote.subtotalPaise()).isEqualTo(801);
    }

    @Test
    void rejectsTheWholeQuoteIfOneSkuIsUnavailable() {
        var service = new QuoteService(sku -> sku.equals("A") ? OptionalLong.of(100) : OptionalLong.empty());
        var request = new QuoteRequest(List.of(
                new QuoteRequest.Item("A", 1),
                new QuoteRequest.Item("B", 1)));

        assertThatThrownBy(() -> service.calculate(request))
                .isInstanceOf(InvalidQuoteException.class)
                .hasMessageContaining("Unknown SKU B");
    }
}

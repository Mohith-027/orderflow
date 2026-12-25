package io.github.mohith027.orderflow.quote;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record QuoteRequest(
        @NotEmpty @Size(max = 20) List<@NotNull @Valid Item> items) {

    public record Item(
            @NotNull @Pattern(regexp = "[A-Z0-9][A-Z0-9-]{0,31}") String sku,
            @Min(1) @Max(99) int quantity) {
    }
}

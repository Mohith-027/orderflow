package io.github.mohith027.orderflow.quote;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class QuoteController {

    private final QuoteService service;

    QuoteController(QuoteService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/quotes")
    Quote quote(@Valid @RequestBody QuoteRequest request) {
        return service.calculate(request);
    }

    @ExceptionHandler(InvalidQuoteException.class)
    ProblemDetail invalidQuote(InvalidQuoteException exception) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, exception.getMessage());
        problem.setTitle("Invalid order quote");
        return problem;
    }
}

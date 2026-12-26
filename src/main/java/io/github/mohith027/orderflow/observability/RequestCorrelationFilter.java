package io.github.mohith027.orderflow.observability;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
class RequestCorrelationFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(RequestCorrelationFilter.class);
    private static final String HEADER = "X-Correlation-Id";
    private static final String CONTEXT_KEY = "correlationId";
    private static final Pattern UUID_TEXT =
            Pattern.compile("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + "/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String supplied = request.getHeader(HEADER);
        String correlationId = supplied != null && UUID_TEXT.matcher(supplied).matches()
                ? supplied : UUID.randomUUID().toString();
        String previousId = MDC.get(CONTEXT_KEY);
        MDC.put(CONTEXT_KEY, correlationId);
        response.setHeader(HEADER, correlationId);
        long started = System.nanoTime();
        boolean completed = false;
        try {
            chain.doFilter(request, response);
            completed = true;
        } finally {
            try {
                Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                log.info("api_request method={} route={} status={} durationMs={}", request.getMethod(),
                        route == null ? "unmatched" : route, completed ? response.getStatus() : 500,
                        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
            } finally {
                if (previousId == null) {
                    MDC.remove(CONTEXT_KEY);
                } else {
                    MDC.put(CONTEXT_KEY, previousId);
                }
            }
        }
    }
}

package io.github.mohith027.orderflow.observability;

import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.MeterRegistry;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Aspect
@Component
@Profile("metrics")
@Order(Ordered.LOWEST_PRECEDENCE - 1)
class OperationTiming {
    private static final Logger LOG = LoggerFactory.getLogger(OperationTiming.class);
    private final MeterRegistry meters;

    OperationTiming(MeterRegistry meters) {
        this.meters = meters;
    }

    @Around("""
            execution(* io.github.mohith027.orderflow.quote.QuoteService.calculate(..)) ||
            execution(* io.github.mohith027.orderflow.order.Orders.place(..)) ||
            execution(public * io.github.mohith027.orderflow.order.Payments.*(..)) &&
                !execution(* io.github.mohith027.orderflow.order.Payments.expireOne(..)) ||
            execution(public * io.github.mohith027.orderflow.order.Fulfilment.*(..))
            """)
    Object measure(ProceedingJoinPoint call) throws Throwable {
        var signature = call.getSignature();
        String operation = signature.getDeclaringType().getSimpleName() + "." + signature.getName();
        long start = System.nanoTime();
        String outcome = "success";
        try {
            return call.proceed();
        } catch (Throwable failure) {
            outcome = "error";
            throw failure;
        } finally {
            long elapsed = System.nanoTime() - start;
            meters.timer("orderflow.operation", "operation", operation, "outcome", outcome)
                    .record(elapsed, TimeUnit.NANOSECONDS);
            LOG.info("operation={} outcome={} elapsedMs={}", operation, outcome,
                    TimeUnit.NANOSECONDS.toMillis(elapsed));
        }
    }
}

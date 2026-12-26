package io.github.mohith027.orderflow.observability;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.TextMapGetter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
public class OrderTrace {
    private static final String TRACE_PARENT = "traceparent";
    private static final W3CTraceContextPropagator PROPAGATOR = W3CTraceContextPropagator.getInstance();
    private static final TextMapGetter<String> GETTER = new TextMapGetter<>() {
        @Override
        public Iterable<String> keys(String header) {
            return List.of(TRACE_PARENT);
        }

        @Override
        public String get(String header, String key) {
            return TRACE_PARENT.equals(key) ? header : null;
        }
    };

    private final Tracer tracer;

    OrderTrace(ObjectProvider<OpenTelemetry> telemetry) {
        this.tracer = telemetry.getIfAvailable(OpenTelemetry::noop).getTracer("orderflow.order-events");
    }

    public static String currentTraceParent() {
        var header = new AtomicReference<String>();
        PROPAGATOR.inject(Context.current(), header, (carrier, key, value) -> {
            if (TRACE_PARENT.equals(key)) carrier.set(value);
        });
        return header.get();
    }

    public Span publish(String header) {
        return start("orderflow.outbox.publish", SpanKind.PRODUCER, header);
    }

    public Span consume(String header) {
        return start("orderflow.notifications.consume", SpanKind.CONSUMER, header);
    }

    private Span start(String name, SpanKind kind, String header) {
        var parent = PROPAGATOR.extract(Context.root(), header, GETTER);
        return tracer.spanBuilder(name).setSpanKind(kind).setParent(parent).startSpan();
    }
}

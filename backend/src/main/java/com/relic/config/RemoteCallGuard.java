package com.relic.config;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import java.util.function.Predicate;

/** V18: circuit breaker + bulkhead không chờ. Mỗi service có bộ đếm riêng. */
public final class RemoteCallGuard {
    private final CircuitBreaker breaker;
    private final Semaphore slots;
    private final MeterRegistry meters;
    private final String name;
    public RemoteCallGuard(String name, MeterRegistry meters, Predicate<Throwable> ignored,
                           int concurrency, Duration openFor) {
        this.name = name; this.meters = meters;
        slots = new Semaphore(concurrency);
        breaker = CircuitBreaker.of(name, CircuitBreakerConfig.custom()
                .slidingWindowSize(10).minimumNumberOfCalls(5).failureRateThreshold(50)
                .waitDurationInOpenState(openFor).permittedNumberOfCallsInHalfOpenState(2)
                .ignoreException(ignored).build());
        if (meters != null) {
            // 0=CLOSED, 1=OPEN, 2=HALF_OPEN, 3=trạng thái khác. Không tag theo user/URL/UUID.
            meters.gauge("relic.remote.circuit.state", java.util.List.of(io.micrometer.core.instrument.Tag.of("service",name)),
                breaker, b -> switch (b.getState()) { case CLOSED -> 0; case OPEN -> 1; case HALF_OPEN -> 2; default -> 3; });
            meters.gauge("relic.remote.slots.available", java.util.List.of(io.micrometer.core.instrument.Tag.of("service",name)),slots,Semaphore::availablePermits);
            breaker.getEventPublisher().onCallNotPermitted(e -> count("open"));
        }
    }
    private void count(String reason) {
        if (meters != null) meters.counter("relic.remote.rejected", "service",name,"reason",reason).increment();
    }
    public <T> T call(Supplier<T> action) {
        // Không xếp hàng request và không retry: service chậm không chiếm hết thread Core.
        if (!slots.tryAcquire()) { count("bulkhead"); throw new Rejected(); }
        try { return breaker.executeSupplier(action); }
        finally { slots.release(); }
    }
    public CircuitBreaker.State state() { return breaker.getState(); }
    public static final class Rejected extends RuntimeException {
        public Rejected() { super("Service phụ đang quá tải"); }
    }
}

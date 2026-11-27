package com.relic.config;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class RemoteCallGuardTest {
    @Test void opensAfterFiveFailuresAndRecovers() throws Exception {
        var meters = new SimpleMeterRegistry();
        var guard = new RemoteCallGuard("analytics",meters,e->false,2,Duration.ofMillis(30));
        for (int i=0;i<5;i++) assertThrows(IllegalStateException.class,()->guard.call(()->{throw new IllegalStateException();}));
        assertEquals(CircuitBreaker.State.OPEN,guard.state());
        assertEquals(1.0,meters.get("relic.remote.circuit.state").tag("service","analytics").gauge().value());
        // Dùng guard riêng với thời gian mở dài để kiểm tra fail-fast không phụ thuộc scheduler.
        var blocked = new RemoteCallGuard("notice",meters,e->false,2,Duration.ofSeconds(20));
        for (int i=0;i<5;i++) assertThrows(IllegalStateException.class,()->blocked.call(()->{throw new IllegalStateException();}));
        assertThrows(CallNotPermittedException.class,()->blocked.call(()->"không được gọi"));
        assertEquals(1.0,meters.get("relic.remote.rejected").tags("service","notice","reason","open").counter().count());
        Thread.sleep(80);
        assertEquals("ok",guard.call(()->"ok"));
        assertEquals("ok",guard.call(()->"ok"));
        assertEquals(CircuitBreaker.State.CLOSED,guard.state());
    }
    @Test void ignoredBusinessFailureDoesNotOpenCircuit() {
        var guard=new RemoteCallGuard("test",null,e->e instanceof IllegalArgumentException,1,Duration.ofSeconds(20));
        for(int i=0;i<10;i++) assertThrows(IllegalArgumentException.class,()->guard.call(()->{throw new IllegalArgumentException();}));
        assertEquals(CircuitBreaker.State.CLOSED,guard.state());
    }
    @Test void bulkheadRejectsWithoutBlockingAndReleasesSlot() throws Exception {
        var guard=new RemoteCallGuard("test",null,e->false,1,Duration.ofSeconds(20));
        var entered=new CountDownLatch(1); var release=new CountDownLatch(1);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var first=pool.submit(()->guard.call(()->{
                entered.countDown();
                try { if (!release.await(5,TimeUnit.SECONDS)) throw new IllegalStateException("timeout"); }
                catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
                return "done";
            }));
            try {
                assertTrue(entered.await(2,TimeUnit.SECONDS));
                assertThrows(RemoteCallGuard.Rejected.class,()->guard.call(()->"blocked"));
            } finally {release.countDown();}
            assertEquals("done",first.get(2,TimeUnit.SECONDS));
            assertEquals("next",guard.call(()->"next"));
        }
    }
}

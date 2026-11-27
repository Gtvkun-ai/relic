package com.relic.assistant;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class AiController {
    private final AiRanker ranker;
    private final byte[] token;
    private final Semaphore concurrent = new Semaphore(2);
    private long window = System.nanoTime();
    private int calls;
    AiController(AiRanker ranker, @Value("${relic.ai.token}") String token) {
        this.ranker = ranker;
        this.token = token.getBytes(StandardCharsets.UTF_8);
        if (this.token.length < 32) throw new IllegalArgumentException("AI token must be >= 32 bytes");
    }
    @GetMapping("/health") Map<String,String> health() { return Map.of("status", "UP", "service", "relic-ai"); }
    @PostMapping("/internal/v1/ai/rank")
    AiContracts.Selection rank(@RequestHeader(value="X-Relic-Service-Token", required=false) String supplied,
                               @RequestBody AiContracts.Request request) {
        if (supplied == null || !MessageDigest.isEqual(token, supplied.getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        validate(request);
        if (!concurrent.tryAcquire()) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        try {
            // Giới hạn chi phí toàn service (local demo, mỗi instance), không retry model khi lỗi.
            if (!allowCall()) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
            try { return ranker.rank(request); }
            catch (RuntimeException ex) { throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE); }
        } finally { concurrent.release(); }
    }
    private synchronized boolean allowCall() {
        long now = System.nanoTime();
        if (now - window >= java.util.concurrent.TimeUnit.MINUTES.toNanos(1)) { window=now; calls=0; }
        return calls++ < 12;
    }
    private static void validate(AiContracts.Request r) {
        if (r == null || r.preference()==null || r.preference().isBlank() || r.preference().length()>500
                || r.candidates()==null || r.candidates().isEmpty() || r.candidates().size()>24
                || r.candidates().stream().anyMatch(c -> c==null || c.id()==null || c.name()==null || c.name().length()>220
                || c.description()==null || c.description().length()>400 || c.price()==null
                || !"VND".equals(c.currency()))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
}

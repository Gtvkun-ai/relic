package com.relic.catalog.application;

import com.relic.catalog.domain.ProductStatus;
import com.relic.config.RemoteCallGuard;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import com.relic.catalog.infrastructure.ProductRepository;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/** V17: Core giữ quyền lọc sản phẩm và dữ liệu giá. Service AI chỉ trả thứ tự UUID. */
@Service
public class CollectorAssistant {
    private static final BigDecimal MAX_BUDGET = new BigDecimal("1000000000000");
    private final ProductRepository products;
    private final RestClient ai;
    private final RemoteCallGuard guard;
    // Constructor cũ giữ cho unit test không cần Spring context.
    public CollectorAssistant(ProductRepository products, boolean enabled, String url, String token) {
        this(products,enabled,url,token,RestClient.builder(),null);
    }
    @Autowired
    public CollectorAssistant(ProductRepository products,
                              @Value("${relic.ai.enabled:false}") boolean enabled,
                              @Value("${relic.ai.url:http://ai-service:8083}") String url,
                              @Value("${relic.ai.token:}") String token,
                              ObjectProvider<RestClient.Builder> builders, ObjectProvider<MeterRegistry> meters) {
        this(products,enabled,url,token,builders.getIfAvailable(RestClient::builder),meters.getIfAvailable());
    }
    private CollectorAssistant(ProductRepository products,
                              boolean enabled, String url, String token, RestClient.Builder builder, MeterRegistry meters) {
        this.products = products;
        guard = new RemoteCallGuard("ai",meters,e -> false,4,Duration.ofSeconds(30));
        if (enabled) {
            if (token.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32)
                throw new IllegalArgumentException("RELIC_AI_TOKEN phải có ít nhất 32 byte");
            var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
            // 14s > TOTAL_BUDGET 13s của ai-service (để ai-service tự fallback trước), < 16s AbortSignal của frontend.
            factory.setReadTimeout(Duration.ofSeconds(14));
            ai = builder.baseUrl(url).requestFactory(factory).defaultHeader("X-Relic-Service-Token",token).build();
        } else ai = null;
    }
    public record Request(String preference, BigDecimal maxBudget, boolean limitedOnly) {}
    public record Candidate(UUID id, String slug, String name, String description, BigDecimal price,
                            String currency, boolean limitedEdition, Integer editionSize) {}
    public record Result(String mode, List<Candidate> products) {}
    record RankRequest(String preference, List<Candidate> candidates) {}
    record Selection(List<UUID> ids) {}

    public Result recommend(Request input) {
        if (input == null || input.preference()==null || input.preference().isBlank() || input.preference().length()>500
                || (input.maxBudget()!=null && (input.maxBudget().signum()<=0 || input.maxBudget().compareTo(MAX_BUDGET)>0
                || input.maxBudget().stripTrailingZeros().scale()>0)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Sở thích 1–500 ký tự; ngân sách VND nguyên dương tối đa 1 nghìn tỷ");
        BigDecimal budget = input.maxBudget()==null ? MAX_BUDGET : input.maxBudget();
        // Đọc PostgreSQL, không dùng cache; query kết thúc trước khi gọi HTTP tới AI.
        var candidates = products.findAssistantCandidates(ProductStatus.ACTIVE, budget, input.limitedOnly(),
                PageRequest.of(0,24,Sort.by(Sort.Order.asc("price"), Sort.Order.asc("id"))))
                .stream().map(p -> new Candidate(p.getId(),p.getSlug(),p.getName(),
                        truncate(p.getDescription()),p.getPrice(),p.getCurrency(),p.isLimitedEdition(),p.getEditionSize())).toList();
        if (candidates.isEmpty()) return new Result("NO_MATCH",List.of());
        if (ai != null) {
            try {
                var ranked = guard.call(() -> {
                    Selection selection = ai.post().uri("/internal/v1/ai/rank").body(new RankRequest(input.preference().strip(), candidates))
                            .retrieve().body(Selection.class);
                    return verify(selection, candidates);
                });
                return new Result("AI", ranked);
            } catch (RestClientException | IllegalArgumentException | CallNotPermittedException | RemoteCallGuard.Rejected ex) {
                // AI lỗi, quá tải hoặc trả ID không hợp lệ: chức năng lọc vẫn dùng được.
            }
        }
        return new Result("FILTER", candidates.stream().limit(3).toList());
    }
    private static String truncate(String s) { return s.length()<=400 ? s : s.substring(0,400); }
    static List<Candidate> verify(Selection selection, List<Candidate> candidates) {
        if (selection==null || selection.ids()==null || selection.ids().size()>3)
            throw new IllegalArgumentException("Invalid AI response");
        var allowed = new HashMap<UUID,Candidate>();
        candidates.forEach(c -> allowed.put(c.id(),c));
        var result = new ArrayList<Candidate>();
        var seen = new HashSet<UUID>();
        for (UUID id : selection.ids()) {
            if (!allowed.containsKey(id) || !seen.add(id)) throw new IllegalArgumentException("Unknown or duplicate ID");
            result.add(allowed.get(id));
        }
        return List.copyOf(result);
    }
}

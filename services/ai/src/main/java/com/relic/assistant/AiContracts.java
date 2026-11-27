package com.relic.assistant;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Hợp đồng HTTP tối thiểu; không chứa JWT, email hay thông tin đơn hàng. */
public final class AiContracts {
    private AiContracts() {}
    public record Candidate(UUID id, String slug, String name, String description, BigDecimal price,
                            String currency, boolean limitedEdition, Integer editionSize) {}
    public record Request(String preference, List<Candidate> candidates) {}
    public record Selection(List<UUID> ids) {}
}

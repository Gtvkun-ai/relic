package com.relic.assistant;

import java.util.*;

/** Không bao giờ tin ID do LLM tự sinh. Chỉ chấp nhận UUID thuộc snapshot từ Core. */
final class SelectionParser {
    static List<UUID> parse(String raw, List<AiContracts.Candidate> candidates) {
        if (raw == null || raw.length() > 500) throw new IllegalArgumentException("Invalid selection");
        if (raw.strip().equals("NONE")) return List.of();
        var allowed = new HashSet<UUID>();
        candidates.forEach(c -> allowed.add(c.id()));
        var result = new LinkedHashSet<UUID>();
        for (String item : raw.strip().split("\\s*,\\s*", -1)) {
            UUID id = UUID.fromString(item.strip());
            if (!allowed.contains(id) || !result.add(id) || result.size() > 3)
                throw new IllegalArgumentException("Invalid selection");
        }
        return List.copyOf(result);
    }
}

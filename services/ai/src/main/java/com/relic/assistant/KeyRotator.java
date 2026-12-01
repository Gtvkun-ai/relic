package com.relic.assistant;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Nguồn API key xoay vòng (round-robin) cho Gemini kèm circuit breaker nhẹ.
 * Đọc danh sách key từ RELIC_AI_KEYS (phân tách dấu phẩy); nếu trống thì fallback về
 * một key duy nhất OPENAI_API_KEY để giữ tương thích ngược.
 */
@Component
class KeyRotator {
    // Ngưỡng 5xx liên tiếp để tạm nghỉ (circuit breaker nhẹ) và thời gian nghỉ.
    private static final int SERVER_ERROR_THRESHOLD = 3;
    private static final Duration COOLDOWN = Duration.ofSeconds(5);

    private final List<String> keys;
    private final AtomicInteger cursor = new AtomicInteger(0);
    // Trạng thái theo từng key: loại vĩnh viễn trong phiên (401/403) và đếm 5xx liên tiếp + mốc nghỉ.
    private final ConcurrentHashMap<String, Boolean> disabledForSession = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicInteger> serverErrors = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> cooldownUntil = new ConcurrentHashMap<>();

    KeyRotator(@Value("${relic.ai.keys:}") String keysCsv,
               @Value("${OPENAI_API_KEY:}") String fallbackKey) {
        this.keys = parse(keysCsv, fallbackKey);
    }

    private static List<String> parse(String keysCsv, String fallbackKey) {
        var list = new ArrayList<String>();
        if (keysCsv != null && !keysCsv.isBlank()) {
            for (String k : Arrays.asList(keysCsv.split(","))) {
                String trimmed = k.strip();
                if (!trimmed.isEmpty()) list.add(trimmed);
            }
        }
        // Chỉ dùng OPENAI_API_KEY khi RELIC_AI_KEYS không cho ra key nào.
        if (list.isEmpty() && fallbackKey != null && !fallbackKey.isBlank()) list.add(fallbackKey.strip());
        return List.copyOf(list);
    }

    /** Tổng số key đã cấu hình (gồm cả key đang bị loại/nghỉ). */
    int configuredCount() { return keys.size(); }

    /**
     * Danh sách key còn dùng được cho LƯỢT gọi hiện tại, theo thứ tự round-robin bắt đầu từ con trỏ.
     * Con trỏ nhích 1 bước để request kế dùng key kế. Bỏ qua key đã loại trong phiên hoặc đang nghỉ.
     */
    List<String> activeKeysSnapshot() {
        var snapshot = new ArrayList<String>(keys.size());
        if (keys.isEmpty()) return snapshot;
        int start = Math.floorMod(cursor.getAndIncrement(), keys.size());
        long now = System.nanoTime();
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get((start + i) % keys.size());
            if (Boolean.TRUE.equals(disabledForSession.get(key))) continue;
            Long until = cooldownUntil.get(key);
            if (until != null && now < until) continue;
            if (!snapshot.contains(key)) snapshot.add(key);
        }
        return snapshot;
    }

    /** 401/403: key sai/hết hạn → loại khỏi vòng xoay trong suốt phiên hiện tại. */
    void markBadKey(String key) { disabledForSession.put(key, Boolean.TRUE); }

    /** 5xx: tăng đếm lỗi liên tiếp; đủ ngưỡng thì đặt cooldown tạm nghỉ key này. */
    void markServerError(String key) {
        int count = serverErrors.computeIfAbsent(key, k -> new AtomicInteger(0)).incrementAndGet();
        if (count >= SERVER_ERROR_THRESHOLD) cooldownUntil.put(key, System.nanoTime() + COOLDOWN.toNanos());
    }

    /** Gọi thành công: reset đếm 5xx và bỏ cooldown của key. */
    void markSuccess(String key) {
        var counter = serverErrors.get(key);
        if (counter != null) counter.set(0);
        cooldownUntil.remove(key);
    }
}

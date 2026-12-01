package com.relic.assistant;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import static org.mockito.Mockito.*;

/** Kiểm chứng round-robin + loại key + nhánh fallback 503 (→ backend FILTER). */
class KeyRotatorTest {
    private static final String TOKEN = "test-only-service-token-32-bytes-minimum";

    @Test void roundRobinAdvancesKeyEachRequest() {
        var rotator = new KeyRotator("k1,k2,k3", "");
        // Mỗi lượt bắt đầu từ con trỏ kế tiếp.
        assertThat(rotator.activeKeysSnapshot()).containsExactly("k1", "k2", "k3");
        assertThat(rotator.activeKeysSnapshot()).containsExactly("k2", "k3", "k1");
        assertThat(rotator.activeKeysSnapshot()).containsExactly("k3", "k1", "k2");
    }

    @Test void fallbackToOpenAiKeyWhenListEmpty() {
        var rotator = new KeyRotator("", "legacy-key");
        assertThat(rotator.configuredCount()).isEqualTo(1);
        assertThat(rotator.activeKeysSnapshot()).containsExactly("legacy-key");
    }

    @Test void markBadKeyRemovesItFromRotation() {
        var rotator = new KeyRotator("k1,k2", "");
        rotator.markBadKey("k1");
        assertThat(rotator.activeKeysSnapshot()).containsExactly("k2");
        assertThat(rotator.activeKeysSnapshot()).containsExactly("k2");
    }

    @Test void repeatedServerErrorsTriggerCooldown() {
        var rotator = new KeyRotator("k1,k2", "");
        for (int i = 0; i < 3; i++) rotator.markServerError("k1");
        // k1 đang nghỉ (cooldown) → tạm thời chỉ còn k2.
        assertThat(rotator.activeKeysSnapshot()).containsExactly("k2");
    }

    @Test void controllerReturns503WhenRankerUnavailableSoBackendFallsBackToFilter() {
        // Khi hết key, AiRanker ném AiUnavailableException (RuntimeException); AiController phải
        // trả ResponseStatusException 503 — backend bắt 503 và rơi về mode:"FILTER".
        var ranker = mock(AiRanker.class);
        var controller = new AiController(ranker, TOKEN);
        var id = UUID.randomUUID();
        var candidates = List.of(new AiContracts.Candidate(id, "demo", "Demo", "Test", BigDecimal.TEN, "VND", true, 10));
        var request = new AiContracts.Request("demo", candidates);
        when(ranker.rank(request)).thenThrow(new GeminiRankClient.AiUnavailableException("hết key"));

        assertThatThrownBy(() -> controller.rank(TOKEN, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("503");
        // Không rò exception lạ: controller nuốt RuntimeException thành 503 chuẩn.
        assertThat(((ResponseStatusException) catchThrowable(() -> controller.rank(TOKEN, request)))
                .getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}

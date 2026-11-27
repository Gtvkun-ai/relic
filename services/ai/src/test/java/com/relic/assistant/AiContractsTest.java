package com.relic.assistant;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiContractsTest {
    private static final String TOKEN = "test-only-service-token-32-bytes-minimum";
    private final UUID id = UUID.randomUUID();
    private final List<AiContracts.Candidate> candidates = List.of(new AiContracts.Candidate(id,"demo","Demo","Test",BigDecimal.TEN,"VND",true,10));
    @Test void allowsOnlyExistingUniqueIdsOrNone() {
        assertThat(SelectionParser.parse(id.toString(),candidates)).containsExactly(id);
        assertThat(SelectionParser.parse("NONE",candidates)).isEmpty();
        assertThatIllegalArgumentException().isThrownBy(() -> SelectionParser.parse(UUID.randomUUID().toString(),candidates));
        assertThatIllegalArgumentException().isThrownBy(() -> SelectionParser.parse(id+","+id,candidates));
        assertThatIllegalArgumentException().isThrownBy(() -> SelectionParser.parse("Here is a price: 1 VND",candidates));
    }
    @Test void invalidTokenNeverCallsModel() {
        var ranker = mock(AiRanker.class);
        var controller = new AiController(ranker,TOKEN);
        var request = new AiContracts.Request("demo",candidates);
        assertThatThrownBy(() -> controller.rank("wrong",request)).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("401");
        verifyNoInteractions(ranker);
    }
    @Test void rejectsInvalidInputAndRateLimitsCalls() {
        var ranker = mock(AiRanker.class);
        var controller = new AiController(ranker,TOKEN);
        assertThatThrownBy(() -> controller.rank(TOKEN,new AiContracts.Request("x".repeat(501),candidates))).isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
        var request = new AiContracts.Request("demo",candidates);
        when(ranker.rank(request)).thenReturn(new AiContracts.Selection(List.of(id)));
        // Rate limit uses a rolling monotonic window starting with first request.
        for (int i=0;i<12;i++) assertThat(controller.rank(TOKEN,request).ids()).containsExactly(id);
        assertThatThrownBy(() -> controller.rank(TOKEN,request)).isInstanceOf(ResponseStatusException.class).hasMessageContaining("429");
        verify(ranker,times(12)).rank(request);
    }
}

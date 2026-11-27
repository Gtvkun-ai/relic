package com.relic.catalog.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.relic.catalog.infrastructure.ProductRepository;

class CollectorAssistantTest {
    private final UUID id = UUID.randomUUID();
    private final CollectorAssistant.Candidate candidate = new CollectorAssistant.Candidate(id,"relic","Relic","Demo",BigDecimal.TEN,"VND",true,20);
    @Test void modelCanOnlySelectCanonicalCatalogObjects() {
        assertThat(CollectorAssistant.verify(new CollectorAssistant.Selection(List.of(id)), List.of(candidate))).containsExactly(candidate);
        assertThat(CollectorAssistant.verify(new CollectorAssistant.Selection(List.of()), List.of(candidate))).isEmpty();
    }
    @Test void rejectsUnknownDuplicateAndNullSelections() {
        assertThatIllegalArgumentException().isThrownBy(() -> CollectorAssistant.verify(new CollectorAssistant.Selection(List.of(UUID.randomUUID())), List.of(candidate)));
        assertThatIllegalArgumentException().isThrownBy(() -> CollectorAssistant.verify(new CollectorAssistant.Selection(List.of(id,id)), List.of(candidate)));
        assertThatIllegalArgumentException().isThrownBy(() -> CollectorAssistant.verify(null, List.of(candidate)));
    }
    @Test void invalidBudgetAndPromptNeverQueryDatabase() {
        var repo = mock(ProductRepository.class);
        var assistant = new CollectorAssistant(repo,false,"","");
        assertThatThrownBy(() -> assistant.recommend(new CollectorAssistant.Request("",BigDecimal.TEN,true))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> assistant.recommend(new CollectorAssistant.Request("demo",new BigDecimal("0.1"),true))).isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(repo);
    }
}

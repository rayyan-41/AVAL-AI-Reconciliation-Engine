package aval.engine;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import aval.common.enums.TransactionType;
import aval.domain.ai.SemanticEmbedding;
import aval.domain.ai.StandardizedTransaction;
import aval.domain.core.MatchingConfig;
import aval.persistence.DataStore;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SemanticMatchingEngineTest {

    private static StandardizedTransaction tx() {
        return new StandardizedTransaction(UUID.randomUUID(), LocalDate.of(2026, 3, 4),
            BigDecimal.TEN, "Payment", TransactionType.DEBIT, UUID.randomUUID());
    }

    @Test
    void searchesOnlyTheBankEntriesItWasGiven() throws Exception {
        VectorizationEngine vectors = mock(VectorizationEngine.class);
        when(vectors.vectorize(any())).thenReturn(mock(SemanticEmbedding.class));
        DataStore store = mock(DataStore.class);
        StandardizedTransaction bank = tx();

        new SemanticMatchingEngine(vectors, store, new MatchingConfig())
            .generateHypotheses(List.of(tx()), List.of(bank));

        verify(store).findSimilarBankTransactions(any(), eq(List.of(bank.getTransactionId())), anyInt());
    }
}

package aval.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import aval.common.enums.MatchType;
import aval.common.enums.TransactionType;
import aval.common.enums.UnresolvableReason;
import aval.common.enums.UserRole;
import aval.domain.SystemUser;
import aval.domain.ai.MatchHypothesis;
import aval.domain.ai.StandardizedTransaction;
import aval.domain.core.ClientOrganization;
import aval.domain.core.MatchingConfig;
import aval.domain.core.ReconciliationWorkspace;
import aval.engine.MatchingEngine;
import aval.engine.RuleBasedMatchingEngine;
import aval.engine.VectorizationEngine;
import aval.persistence.DataStore;
import aval.service.ReconciliationService;
import aval.service.ReportService;
import io.javalin.http.ConflictResponse;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkspaceSessionTest {

    private final SystemUser user =
        new SystemUser(UUID.randomUUID(), "Amna", "1", "amna", UserRole.ADMIN, "DHA V");

    private static StandardizedTransaction tx(String amount, String narrative) {
        return new StandardizedTransaction(UUID.randomUUID(), LocalDate.of(2026, 3, 4),
            new BigDecimal(amount), narrative, TransactionType.DEBIT, UUID.randomUUID());
    }

    private static int size(Map<String, Object> view, String key) {
        return ((List<?>) view.get(key)).size();
    }

    @Test
    void rejectedAndDisposedEntriesStayAccountedFor() throws Exception {
        StandardizedTransaction ledger = tx("100.00", "Rent");
        StandardizedTransaction bank = tx("100.00", "RENT PMT");
        StandardizedTransaction fee = tx("5.00", "Wire fee");
        MatchHypothesis match = new MatchHypothesis(ledger, bank, 0.80, MatchType.AI_PROBABILISTIC);
        MatchingEngine engine = mock(MatchingEngine.class);
        when(engine.generateHypotheses(anyList(), anyList(), any())).thenReturn(List.of(match));
        ClientOrganization client = new ClientOrganization(UUID.randomUUID(), "Acme", "");
        WorkspaceSession session = new WorkspaceSession(
            new ReconciliationWorkspace(UUID.randomUUID(), client, null),
            new ReconciliationService(mock(VectorizationEngine.class), engine, mock(DataStore.class)),
            List.of(ledger), List.of(bank, fee));
        Path report = Files.createTempFile("aval-test", ".csv");

        session.startMatching().run();
        assertEquals(1, size(session.view(), "unmatchedBank")); // the fee
        assertThrows(ReportService.UnresolvedItemsException.class,
            () -> session.writeReport(new ReportService(), report.toString()));

        session.review(List.of(match.getHypothesisId()), false, user);
        assertEquals(1, size(session.view(), "unmatchedLedger"));
        assertEquals(2, size(session.view(), "unmatchedBank"));

        session.markUnresolvable(List.of(), List.of(fee.getTransactionId()), UnresolvableReason.BANK_CHARGE,
            "fee", user);
        assertThrows(ConflictResponse.class, () -> session.markUnresolvable(List.of(),
            List.of(fee.getTransactionId()), UnresolvableReason.BANK_CHARGE, "again", user));
        session.link(ledger.getTransactionId(), bank.getTransactionId(), "same rent", user);
        assertEquals(0, size(session.view(), "unmatchedLedger"));
        assertEquals(0, size(session.view(), "unmatchedBank"));

        session.dismissAnomalies();
        session.writeReport(new ReportService(), report.toString());
        String csv = Files.readString(report);
        assertTrue(csv.contains("UNRESOLVABLE") && csv.contains("RECONCILED"));
        Files.delete(report);
    }

    @Test
    void eachTransactionIsMatchedOnlyOnce() {
        // Two rents six days apart, plus two identical fees on one day.
        List<StandardizedTransaction> ledger = List.of(
            on(2, "3200.00"), on(8, "3200.00"), on(5, "40.00"), on(5, "40.00"));
        List<StandardizedTransaction> bank = List.of(
            on(2, "3200.00"), on(8, "3200.00"), on(5, "40.00"), on(5, "40.00"));
        ClientOrganization client = new ClientOrganization(UUID.randomUUID(), "Acme", "");
        WorkspaceSession session = new WorkspaceSession(
            new ReconciliationWorkspace(UUID.randomUUID(), client, null),
            new ReconciliationService(mock(VectorizationEngine.class),
                new RuleBasedMatchingEngine(new MatchingConfig()), mock(DataStore.class)),
            ledger, bank);

        session.startMatching().run();
        assertEquals(2, count(session, "AUTO_RECONCILED")); // the rents, paired by date
        assertEquals(4, count(session, "PENDING_REVIEW")); // the fees are a true tie

        session.review(matches(session).stream().map(WorkspaceSession.Match::id).toList(), true, user);
        session.undo();
        assertEquals(4, count(session, "PENDING_REVIEW"));
        assertEquals(0, count(session, "APPROVED"));
        assertEquals(false, session.view().get("canUndo"));

        session.review(matches(session).stream().map(WorkspaceSession.Match::id).toList(), true, user);
        assertEquals(2, count(session, "APPROVED"));
        assertEquals(0, count(session, "PENDING_REVIEW"));
        assertEquals(0, size(session.view(), "unmatchedLedger"));
    }

    private static StandardizedTransaction on(int day, String amount) {
        return new StandardizedTransaction(UUID.randomUUID(), LocalDate.of(2026, 3, day),
            new BigDecimal(amount), "Payment", TransactionType.DEBIT, UUID.randomUUID());
    }

    @SuppressWarnings("unchecked")
    private static List<WorkspaceSession.Match> matches(WorkspaceSession session) {
        return (List<WorkspaceSession.Match>) session.view().get("matches");
    }

    private static long count(WorkspaceSession session, String status) {
        return matches(session).stream().filter(m -> m.status().equals(status)).count();
    }
}

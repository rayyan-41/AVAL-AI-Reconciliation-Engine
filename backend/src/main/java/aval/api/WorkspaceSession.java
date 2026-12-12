package aval.api;

import aval.common.enums.HypothesisStatus;
import aval.common.enums.TransactionSide;
import aval.common.enums.UnresolvableReason;
import aval.domain.SystemUser;
import aval.domain.ai.Anomaly;
import aval.domain.ai.MatchHypothesis;
import aval.domain.ai.ReconciliationRecord;
import aval.domain.ai.StandardizedTransaction;
import aval.domain.ai.UnresolvableRecord;
import aval.domain.core.MatchingConfig;
import aval.domain.core.ReconciliationWorkspace;
import aval.engine.AnomalyDetectionEngine;
import aval.service.ReconciliationResult;
import aval.service.ReconciliationService;
import aval.service.ReportService;
import io.javalin.http.ConflictResponse;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Working state of one reconciliation workspace; the web counterpart of the desktop MainUIContext.
 *
 * shortcut: match results live in memory (as in the desktop app) and are lost when the server
 * restarts; load them from the database when runs need to survive restarts.
 */
final class WorkspaceSession {

    final ReconciliationWorkspace workspace;
    private final ReconciliationService reconciliation;
    private final AnomalyDetectionEngine detector = new AnomalyDetectionEngine();

    private List<StandardizedTransaction> ledger;
    private List<StandardizedTransaction> bank;
    private String ledgerFile;
    private String bankFile;
    private final List<MatchHypothesis> matches = new ArrayList<>();
    private final List<ReconciliationRecord> records = new ArrayList<>();
    private final List<UnresolvableRecord> exceptions = new ArrayList<>();
    private final List<Anomaly> anomalies = new ArrayList<>();
    private boolean hasRun;
    /** One entry per review action: each match it changed, with the justification it had before. */
    private final Deque<Map<MatchHypothesis, String>> decisions = new ArrayDeque<>();
    /** Non-null while a long job runs; holds the current pipeline stage. */
    private String stage;
    private String error;

    WorkspaceSession(ReconciliationWorkspace workspace, ReconciliationService reconciliation,
            List<StandardizedTransaction> ledger, List<StandardizedTransaction> bank) {
        this.workspace = workspace;
        this.reconciliation = reconciliation;
        this.ledger = ledger;
        this.bank = bank;
    }

    private void requireIdle() {
        if (stage != null) throw new ConflictResponse("Wait for the current job to finish.");
    }

    /** Claims the session for a long job (ingestion or matching). */
    synchronized void begin(String firstStage) {
        requireIdle();
        stage = firstStage;
        error = null;
    }

    synchronized void fail(String message) {
        stage = null;
        error = message;
    }

    /** Installs a freshly ingested source; earlier results no longer apply. */
    synchronized void loaded(TransactionSide side, String fileName, List<StandardizedTransaction> transactions) {
        if (side == TransactionSide.LEDGER) {
            ledger = transactions;
            ledgerFile = fileName;
        } else {
            bank = transactions;
            bankFile = fileName;
        }
        matches.clear();
        records.clear();
        exceptions.clear();
        anomalies.clear();
        decisions.clear();
        hasRun = false;
        stage = null;
    }

    /** Claims the session now; the returned job does the matching and may run on another thread. */
    synchronized Runnable startMatching() {
        requireIdle();
        if (ledger.isEmpty() || bank.isEmpty()) throw new ConflictResponse("Load both files first.");
        begin("PREPARE");
        List<StandardizedTransaction> ledgerInput = List.copyOf(ledger);
        List<StandardizedTransaction> bankInput = List.copyOf(bank);
        return () -> match(ledgerInput, bankInput);
    }

    private void match(List<StandardizedTransaction> ledgerInput, List<StandardizedTransaction> bankInput) {
        try {
            ReconciliationResult result = reconciliation.runMatching(workspace, ledgerInput, bankInput, s -> {
                synchronized (this) {
                    stage = s.name();
                }
            });
            synchronized (this) {
                matches.clear();
                matches.addAll(result.getHypotheses());
                records.clear();
                records.addAll(result.getAutoReconciledRecords());
                exceptions.clear();
                anomalies.clear();
                decisions.clear();
                anomalies.addAll(detector.identifyAnomalies(unmatched(ledger), unmatched(bank)));
                hasRun = true;
                stage = null;
            }
        } catch (RuntimeException e) {
            e.printStackTrace();
            fail("Matching failed. Check that the database and Ollama are running.");
        }
    }

    /** Transactions not claimed by a live match, a reconciliation record or an exception. */
    private List<StandardizedTransaction> unmatched(List<StandardizedTransaction> source) {
        Set<UUID> claimed = new HashSet<>();
        Stream.concat(
                matches.stream().filter(m -> m.getStatus() != HypothesisStatus.REJECTED),
                records.stream().map(ReconciliationRecord::getHypothesis))
            .forEach(m -> {
                claimed.add(m.getLedgerTransaction().getTransactionId());
                claimed.add(m.getBankTransaction().getTransactionId());
            });
        exceptions.forEach(e -> claimed.add(e.getTransaction().getTransactionId()));
        return source.stream().filter(t -> !claimed.contains(t.getTransactionId())).toList();
    }

    private static boolean sharesSide(MatchHypothesis a, MatchHypothesis b) {
        return a.getLedgerTransaction().getTransactionId().equals(b.getLedgerTransaction().getTransactionId())
            || a.getBankTransaction().getTransactionId().equals(b.getBankTransaction().getTransactionId());
    }

    /** Approves or rejects pending matches; approving one rejects the others that share a side. */
    synchronized void review(List<UUID> ids, boolean approve, SystemUser user) {
        requireIdle();
        Map<MatchHypothesis, String> changed = new LinkedHashMap<>();
        try {
            for (MatchHypothesis match : matches) {
                if (!ids.contains(match.getHypothesisId()) || match.getStatus() != HypothesisStatus.PENDING_REVIEW) {
                    continue;
                }
                String before = match.getJustification();
                if (!approve) {
                    reconciliation.rejectHypothesis(match, user);
                    changed.put(match, before);
                    continue;
                }
                records.add(reconciliation.confirmHypothesis(match, user));
                changed.put(match, before);
                for (MatchHypothesis other : matches) {
                    if (other.getStatus() == HypothesisStatus.PENDING_REVIEW && sharesSide(match, other)) {
                        String otherBefore = other.getJustification();
                        reconciliation.rejectHypothesis(other, user);
                        changed.put(other, otherBefore);
                    }
                }
            }
        } finally {
            // Recorded even when a later save fails, so what did happen can still be undone.
            if (!changed.isEmpty()) decisions.push(changed);
        }
    }

    /** Puts the last review action's matches back into the waiting pile. */
    synchronized void undo() {
        requireIdle();
        Map<MatchHypothesis, String> last = decisions.peek();
        if (last == null) throw new ConflictResponse("There is nothing to undo.");
        last.forEach((match, justification) -> {
            match.setStatus(HypothesisStatus.PENDING_REVIEW);
            match.setJustification(justification);
        });
        records.removeIf(record -> last.containsKey(record.getHypothesis()));
        reconciliation.reopen(List.copyOf(last.keySet()));
        decisions.pop();
    }

    private List<StandardizedTransaction> pick(List<StandardizedTransaction> source, List<UUID> ids) {
        List<StandardizedTransaction> found = unmatched(source).stream()
            .filter(t -> ids.contains(t.getTransactionId())).toList();
        if (found.size() != ids.size()) {
            throw new ConflictResponse("Some of those entries are no longer unmatched.");
        }
        return found;
    }

    synchronized void link(UUID ledgerId, UUID bankId, String note, SystemUser user) {
        requireIdle();
        records.add(reconciliation.forceReconcile(
            pick(ledger, List.of(ledgerId)).get(0), pick(bank, List.of(bankId)).get(0), user, note));
    }

    /** Returns false when the sums differ by more than the tolerance (an anomaly is logged). */
    synchronized boolean consolidate(List<UUID> ledgerIds, List<UUID> bankIds, double tolerancePct, SystemUser user) {
        requireIdle();
        List<ReconciliationRecord> created = reconciliation.consolidateMultiSource(
            workspace, pick(ledger, ledgerIds), pick(bank, bankIds), tolerancePct / 100.0, anomalies, user);
        records.addAll(created);
        return !created.isEmpty();
    }

    synchronized void markUnresolvable(List<UUID> ledgerIds, List<UUID> bankIds, UnresolvableReason reason,
            String note, SystemUser user) {
        requireIdle();
        List<StandardizedTransaction> fromLedger = pick(ledger, ledgerIds);
        List<StandardizedTransaction> fromBank = pick(bank, bankIds);
        for (StandardizedTransaction tx : fromLedger) {
            exceptions.add(reconciliation.markAsUnresolvable(tx, TransactionSide.LEDGER, reason, note, user));
        }
        for (StandardizedTransaction tx : fromBank) {
            exceptions.add(reconciliation.markAsUnresolvable(tx, TransactionSide.BANK, reason, note, user));
        }
    }

    synchronized void dismissAnomalies() {
        anomalies.clear();
    }

    synchronized void writeReport(ReportService reports, String path)
            throws IOException, ReportService.UnresolvedItemsException {
        requireIdle();
        if (!hasRun) throw new ConflictResponse("Run reconciliation before exporting a report.");
        reports.generateReconciliationReport(records, unmatched(ledger), unmatched(bank),
            matches.stream().filter(m -> m.getStatus() == HypothesisStatus.PENDING_REVIEW).toList(),
            anomalies, exceptions, path);
    }

    record Tx(UUID id, String date, double amount, String narrative, String type) {
        static Tx of(StandardizedTransaction t) {
            return new Tx(t.getTransactionId(), t.getValueDate().toString(), t.getAmount().doubleValue(),
                t.getNarrative(), t.getType().name());
        }
    }

    record Match(UUID id, Tx ledger, Tx bank, double confidence, String type, String status, String note) {
        static Match of(MatchHypothesis m) {
            return new Match(m.getHypothesisId(), Tx.of(m.getLedgerTransaction()), Tx.of(m.getBankTransaction()),
                m.getConfidenceScore(), m.getMatchType().name(), m.getStatus().name(), m.getJustification());
        }
    }

    synchronized Map<String, Object> view() {
        MatchingConfig config = workspace.getMatchingConfig();
        // Reconciliation records include manual links and consolidations, which never enter `matches`.
        Map<UUID, MatchHypothesis> all = new LinkedHashMap<>();
        matches.forEach(m -> all.put(m.getHypothesisId(), m));
        records.forEach(r -> all.put(r.getHypothesis().getHypothesisId(), r.getHypothesis()));

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("stage", stage);
        view.put("error", error);
        view.put("hasRun", hasRun);
        view.put("canUndo", !decisions.isEmpty());
        view.put("ledger", ledger.stream().map(Tx::of).toList());
        view.put("bank", bank.stream().map(Tx::of).toList());
        view.put("ledgerFile", ledgerFile);
        view.put("bankFile", bankFile);
        view.put("matches", all.values().stream().map(Match::of).toList());
        view.put("unmatchedLedger", hasRun ? unmatched(ledger).stream().map(Tx::of).toList() : List.of());
        view.put("unmatchedBank", hasRun ? unmatched(bank).stream().map(Tx::of).toList() : List.of());
        view.put("anomalies", anomalies.stream()
            .map(a -> Map.of("category", a.getCategory().name(), "description", a.getDescription())).toList());
        view.put("exceptions", exceptions.stream()
            .map(e -> Map.of("tx", Tx.of(e.getTransaction()), "side", e.getSide().name(),
                "reason", e.getReason().name(), "note", e.getAuditNote()))
            .toList());
        view.put("policy", Map.of(
            "autoConfirm", config.getAutoConfirmThreshold(), "reviewFloor", config.getReviewFloor(),
            "dateToleranceDays", config.getRuleBasedDateToleranceDays(),
            "candidates", config.getSemanticMaxCandidates()));
        return view;
    }
}

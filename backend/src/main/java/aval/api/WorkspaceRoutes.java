package aval.api;

import aval.common.enums.DataSourceType;
import aval.common.enums.TransactionSide;
import aval.common.enums.UnresolvableReason;
import aval.common.enums.WorkspaceStatus;
import aval.domain.SystemUser;
import aval.domain.core.ClientOrganization;
import aval.domain.core.MatchingConfig;
import aval.domain.core.ReconciliationWorkspace;
import aval.domain.ingestion.FinancialDataset;
import aval.engine.VectorizationEngine;
import aval.persistence.DataStore;
import aval.service.EmailService;
import aval.service.IngestionService;
import aval.service.ReconciliationService;
import aval.service.ReportService;
import io.javalin.Javalin;
import io.javalin.http.BadRequestResponse;
import io.javalin.http.ConflictResponse;
import io.javalin.http.Context;
import io.javalin.http.NotFoundResponse;
import io.javalin.http.ServiceUnavailableResponse;
import io.javalin.http.UploadedFile;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Everything under /api/clients/{client}: one client's current reconciliation workspace. */
final class WorkspaceRoutes {

    private static final long MAX_UPLOAD_BYTES = 10 * 1024 * 1024;

    /** Services the workspace needs; {@code email} is null when SMTP is not configured. */
    record Services(DataStore store, IngestionService ingestion, ReconciliationService reconciliation,
            VectorizationEngine vectorization, EmailService email) {}

    record Review(List<UUID> ids, boolean approve) {}

    record Link(UUID ledgerId, UUID bankId, String note) {}

    record Consolidation(List<UUID> ledgerIds, List<UUID> bankIds, double tolerancePct) {}

    record Disposition(List<UUID> ledgerIds, List<UUID> bankIds, UnresolvableReason reason, String note) {}

    record Recipient(String to) {}

    private final Services services;
    private final ReportService reports = new ReportService();
    private final Map<UUID, WorkspaceSession> sessions = new ConcurrentHashMap<>();

    WorkspaceRoutes(Services services) {
        this.services = services;
    }

    void register(Javalin app) {
        String base = "/api/clients/{client}";

        app.get(base + "/workspace", ctx -> ctx.json(session(ctx).view()));

        app.get(base + "/history", ctx -> ctx.json(
            services.store().getReconciliationHistoryForOrg(client(ctx).getOrgId()).stream()
                .map(r -> Map.of("date", r.date, "transactions", r.txns, "matched", r.matched,
                    "rate", r.rate, "unmatched", r.anomalies, "status", r.status))
                .toList()));

        app.post(base + "/upload/{side}", this::upload);

        app.post(base + "/reconcile", ctx -> {
            WorkspaceSession session = session(ctx);
            Thread.ofVirtual().start(session.startMatching());
            ctx.status(202).json(session.view());
        });

        app.post(base + "/review", ctx -> {
            Review in = ctx.bodyAsClass(Review.class);
            WorkspaceSession session = session(ctx);
            session.review(required(in.ids()), in.approve(), user(ctx));
            ctx.json(session.view());
        });

        app.post(base + "/review/undo", ctx -> {
            WorkspaceSession session = session(ctx);
            session.undo();
            ctx.json(session.view());
        });

        app.post(base + "/link", ctx -> {
            Link in = ctx.bodyAsClass(Link.class);
            WorkspaceSession session = session(ctx);
            session.link(in.ledgerId(), in.bankId(), note(in.note()), user(ctx));
            ctx.json(session.view());
        });

        app.post(base + "/consolidate", ctx -> {
            Consolidation in = ctx.bodyAsClass(Consolidation.class);
            List<UUID> ledgerIds = required(in.ledgerIds());
            List<UUID> bankIds = required(in.bankIds());
            if (ledgerIds.size() + bankIds.size() < 3) throw new BadRequestResponse("Pick at least three entries.");
            if (!(in.tolerancePct() >= 0 && in.tolerancePct() <= 100)) {
                throw new BadRequestResponse("Tolerance must be between 0 and 100.");
            }
            WorkspaceSession session = session(ctx);
            boolean done = session.consolidate(ledgerIds, bankIds, in.tolerancePct(), user(ctx));
            Map<String, Object> view = session.view();
            if (!done) view.put("notice", "The sums differ by more than the tolerance. An anomaly was logged.");
            ctx.json(view);
        });

        app.post(base + "/unresolvable", ctx -> {
            Disposition in = ctx.bodyAsClass(Disposition.class);
            if (in.reason() == null) throw new BadRequestResponse("Choose a reason.");
            if (in.ledgerIds() == null || in.bankIds() == null || in.ledgerIds().size() + in.bankIds().size() == 0) {
                throw new BadRequestResponse("Pick at least one entry.");
            }
            WorkspaceSession session = session(ctx);
            session.markUnresolvable(in.ledgerIds(), in.bankIds(), in.reason(), note(in.note()), user(ctx));
            ctx.json(session.view());
        });

        app.post(base + "/anomalies/dismiss", ctx -> {
            WorkspaceSession session = session(ctx);
            session.dismissAnomalies();
            ctx.json(session.view());
        });

        app.get(base + "/report.csv", ctx -> {
            ClientOrganization client = client(ctx);
            Path report = report(session(ctx));
            try {
                ctx.contentType("text/csv; charset=utf-8");
                ctx.header("Content-Disposition", "attachment; filename=\"reconciliation_report_"
                    + client.getName().replaceAll("[^A-Za-z0-9]+", "_") + ".csv\"");
                ctx.result(Files.readAllBytes(report));
            } finally {
                Files.deleteIfExists(report);
            }
        });

        app.post(base + "/email", ctx -> {
            String to = ctx.bodyAsClass(Recipient.class).to();
            if (to == null || !to.matches("[^\\s@,;]+@[^\\s@,;]+\\.[^\\s@,;]+")) {
                throw new BadRequestResponse("Enter one email address.");
            }
            if (services.email() == null) {
                throw new ServiceUnavailableResponse("Email is not configured in aval.properties.");
            }
            ClientOrganization client = client(ctx);
            Path report = report(session(ctx));
            try {
                services.email().sendReport(to, client.getName(), report.toFile());
                ctx.status(204);
            } catch (Exception e) {
                e.printStackTrace();
                throw new ServiceUnavailableResponse("The mail server did not accept the report.");
            } finally {
                Files.deleteIfExists(report);
            }
        });
    }

    private void upload(Context ctx) throws IOException {
        TransactionSide side = switch (ctx.pathParam("side")) {
            case "ledger" -> TransactionSide.LEDGER;
            case "bank" -> TransactionSide.BANK;
            default -> throw new NotFoundResponse();
        };
        String extension = side == TransactionSide.LEDGER ? ".xlsx" : ".pdf";
        UploadedFile file = ctx.uploadedFile("file");
        if (file == null || !file.filename().toLowerCase().endsWith(extension)) {
            throw new BadRequestResponse("Choose a " + extension + " file.");
        }
        if (file.size() > MAX_UPLOAD_BYTES) throw new BadRequestResponse("The file is larger than 10 MB.");
        if (!services.vectorization().healthCheck()) {
            throw new ServiceUnavailableResponse("Ollama is not reachable, so files cannot be indexed.");
        }

        WorkspaceSession session = session(ctx);
        session.begin("INGEST");
        File temp = File.createTempFile("aval-upload-", extension);
        try (InputStream content = file.content()) {
            Files.copy(content, temp.toPath(), StandardCopyOption.REPLACE_EXISTING);
            FinancialDataset dataset = services.ingestion().ingestFile(session.workspace.getWorkspaceId(),
                temp.getPath(),
                side == TransactionSide.LEDGER ? DataSourceType.INTERNAL_EXCEL : DataSourceType.EXTERNAL_PDF);
            var transactions = dataset == null ? null : services.ingestion().standardize(dataset);
            if (transactions == null || transactions.isEmpty()) {
                throw new IllegalStateException("No transactions in upload");
            }
            session.loaded(side, file.filename(), transactions);
        } catch (RuntimeException e) {
            e.printStackTrace();
            session.fail(null);
            throw new BadRequestResponse("No transactions could be read from that file.");
        } finally {
            Files.deleteIfExists(temp.toPath());
        }
        ctx.json(session.view());
    }

    /** Writes the CSV to a temp file (the caller deletes it) and closes the workspace. */
    private Path report(WorkspaceSession session) throws IOException, SQLException {
        Path report = Files.createTempFile("aval-report-", ".csv");
        try {
            session.writeReport(reports, report.toString());
        } catch (ReportService.UnresolvedItemsException e) {
            Files.deleteIfExists(report);
            throw new ConflictResponse("Review the pending matches and anomalies first.");
        } catch (RuntimeException e) {
            Files.deleteIfExists(report);
            throw e;
        }
        services.store().updateWorkspaceStatus(session.workspace.getWorkspaceId(), WorkspaceStatus.COMPLETED);
        return report;
    }

    private ClientOrganization client(Context ctx) {
        UUID id;
        try {
            id = UUID.fromString(ctx.pathParam("client"));
        } catch (IllegalArgumentException e) {
            throw new NotFoundResponse("Unknown client.");
        }
        ClientOrganization client = services.store().findClientOrganizationById(id);
        if (client == null) throw new NotFoundResponse("Unknown client.");
        return client;
    }

    private WorkspaceSession session(Context ctx) {
        ClientOrganization client = client(ctx);
        return sessions.computeIfAbsent(client.getOrgId(), id -> {
            DataStore store = services.store();
            ReconciliationWorkspace workspace = store.findLatestWorkspaceForClient(id).orElseGet(() -> {
                ReconciliationWorkspace created =
                    new ReconciliationWorkspace(UUID.randomUUID(), client, new MatchingConfig());
                store.saveReconciliationWorkspace(created);
                return created;
            });
            return new WorkspaceSession(workspace, services.reconciliation(),
                store.getLedgerTransactionsForWorkspace(workspace.getWorkspaceId()),
                store.getBankTransactionsForWorkspace(workspace.getWorkspaceId()));
        });
    }

    private static SystemUser user(Context ctx) {
        return ctx.sessionAttribute("user");
    }

    private static List<UUID> required(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) throw new BadRequestResponse("Pick at least one entry.");
        return ids;
    }

    private static String note(String note) {
        if (note == null || note.isBlank()) throw new BadRequestResponse("A note is required.");
        if (note.length() > 1000) throw new BadRequestResponse("The note is too long.");
        return note.strip();
    }
}

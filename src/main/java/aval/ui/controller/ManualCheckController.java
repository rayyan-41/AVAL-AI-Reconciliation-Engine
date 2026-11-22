package aval.ui.controller;

import aval.common.enums.TransactionSide;
import aval.common.enums.UnresolvableReason;
import aval.common.enums.HypothesisStatus;
import aval.common.enums.UserRole;
import aval.domain.SystemUser;
import aval.domain.ai.Anomaly;
import aval.domain.ai.MatchHypothesis;
import aval.domain.ai.ReconciliationRecord;
import aval.domain.ai.StandardizedTransaction;
import aval.domain.ai.UnresolvableRecord;
import aval.service.ReconciliationService;
import aval.ui.MainUIContext;
import aval.ui.util.UIAnimationUtil;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import javafx.animation.PauseTransition;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

public class ManualCheckController {

    @FXML private Label mcTitle;
    @FXML private TextField matchSearch;
    @FXML private Label matchDetails;
    @FXML private Label ledgerEvidence;
    @FXML private Label bankEvidence;
    @FXML private HBox evidenceSides;
    @FXML private Label mcSub;
    @FXML private Label mcProgText;
    @FXML private Label reviewSaveStatus;
    private boolean savingReview;
    @FXML private ProgressBar mcProgressBar;
    @FXML private TableView<MatchHypothesis> mcTable;
    @FXML private TableColumn<MatchHypothesis, Double> mcConfCol;
    @FXML private TableColumn<MatchHypothesis, String> mcLedgerCol;
    @FXML private TableColumn<MatchHypothesis, String> mcBankCol;
    @FXML private TableColumn<MatchHypothesis, String> mcJustCol;
    @FXML private TableColumn<MatchHypothesis, Void> mcActionCol;
    @FXML private VBox anomalyPane;
    @FXML private ListView<Anomaly> anomalyList;
    @FXML private HBox mcCompleteBar;
    @FXML private Button btnApproveAllPending;
    @FXML private Button btnRejectAllPending;

    // Unified Manual Disposition Panel
    @FXML private VBox manualActionPane;
    @FXML private TableView<StandardizedTransaction> unmatchedLedgerTable;
    @FXML private TableColumn<StandardizedTransaction, String> ulDateCol;
    @FXML private TableColumn<StandardizedTransaction, String> ulAmtCol;
    @FXML private TableColumn<StandardizedTransaction, String> ulNarrCol;
    
    @FXML private TableView<StandardizedTransaction> unmatchedBankTable;
    @FXML private TableColumn<StandardizedTransaction, String> ubDateCol;
    @FXML private TableColumn<StandardizedTransaction, String> ubAmtCol;
    @FXML private TableColumn<StandardizedTransaction, String> ubNarrCol;
    
    @FXML private javafx.scene.control.ComboBox<aval.common.enums.UnresolvableReason> unresolvableReasonCombo;
    @FXML private TextField actionNoteField;
    @FXML private Label toleranceLabel;
    @FXML private TextField toleranceField;
    @FXML private Label selectionSumLabel;
    
    @FXML private Button btnForceLink;
    @FXML private Button btnConsolidate;
    @FXML private Button btnUnresolvable;
    @FXML private Label actionFeedback;

    //-------------- Attributes ----------------------//
    private static final String DECISION_CONFIRMED = "CONFIRMED";
    private static final String DECISION_REJECTED = "REJECTED";
    private IWorkspaceController workspaceController;
    private ObservableList<MatchHypothesis> hypothesesList;
    private int resolved = 0;
    private boolean anomaliesDismissed = true;
    private boolean pendedForLater = false;

    //-------------- Methods ----------------------//
    public void setWorkspaceController(IWorkspaceController wc) { this.workspaceController = wc; }

    private static final DateTimeFormatter PAIR_DATE_FMT =
        DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);

    @FXML
    public void initialize() {
        mcSub.setText("Review semantic suggestions and competing matches before approving.");
        UIAnimationUtil.applyButtonPressFeedback(btnApproveAllPending);
        UIAnimationUtil.applyButtonPressFeedback(btnRejectAllPending);
        setupUnifiedTables();
        hypothesesList = FXCollections.observableArrayList();
        FilteredList<MatchHypothesis> filtered = new FilteredList<>(hypothesesList);
        SortedList<MatchHypothesis> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(mcTable.comparatorProperty());
        mcTable.setItems(sorted);
        mcTable.setPlaceholder(new Label("No suggestions to show"));
        matchSearch.textProperty().addListener((observable, previous, text) -> {
            String query = text.strip().toLowerCase(Locale.ROOT);
            filtered.setPredicate(match -> query.isEmpty()
                || describeTransaction(match.getLedgerTransaction()).toLowerCase(Locale.ROOT).contains(query)
                || describeTransaction(match.getBankTransaction()).toLowerCase(Locale.ROOT).contains(query));
        });
        mcTable.getSelectionModel().selectedItemProperty().addListener(
            (observable, previous, match) -> showMatchDetails(previous, match)
        );
        mcTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        mcConfCol
            .prefWidthProperty()
            .bind(mcTable.widthProperty().subtract(5).multiply(0.10));
        mcLedgerCol
            .prefWidthProperty()
            .bind(mcTable.widthProperty().subtract(5).multiply(0.25));
        mcBankCol
            .prefWidthProperty()
            .bind(mcTable.widthProperty().subtract(5).multiply(0.25));
        mcJustCol
            .prefWidthProperty()
            .bind(mcTable.widthProperty().subtract(5).multiply(0.25));
        mcActionCol
            .prefWidthProperty()
            .bind(mcTable.widthProperty().subtract(5).multiply(0.15));

        // Value factories
        mcConfCol.setCellValueFactory(data ->
            new SimpleObjectProperty<>(data.getValue().getConfidenceScore())
        );
        mcLedgerCol.setCellValueFactory(data ->
            new SimpleStringProperty(
                data.getValue().getLedgerTransaction() != null
                    ? data.getValue().getLedgerTransaction().getNarrative()
                    : ""
            )
        );
        mcLedgerCol.setCellFactory(col -> matchSideCell(true));
        mcBankCol.setCellValueFactory(data ->
            new SimpleStringProperty(
                data.getValue().getBankTransaction() != null
                    ? data.getValue().getBankTransaction().getNarrative()
                    : ""
            )
        );
        mcBankCol.setCellFactory(col -> matchSideCell(false));
        mcJustCol.setCellValueFactory(data ->
            new SimpleStringProperty(data.getValue().getJustification())
        );
        mcJustCol.setCellFactory(col ->
            new TableCell<>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null) {
                        setGraphic(null);
                        setText(null);
                        return;
                    }
                    Label text = new Label(item);
                    text.setWrapText(true);
                    text.getStyleClass().add("pair-meta");
                    text.maxWidthProperty().bind(widthProperty().subtract(24));
                    setGraphic(text);
                    setText(null);
                }
            }
        );

        // Confidence pill cell — band cutoff derived from the workspace policy
        // (midpoint of the manual-review range) instead of a hardcoded value.
        mcConfCol.setCellFactory(col ->
            new TableCell<MatchHypothesis, Double>() {
                @Override
                protected void updateItem(Double conf, boolean empty) {
                    super.updateItem(conf, empty);
                    if (empty || conf == null) {
                        setGraphic(null);
                        return;
                    }
                    MatchingConfig cfg =
                        MainUIContext.getInstance().getActiveMatchingConfig();
                    double bandMid =
                        (cfg.getReviewFloor() + cfg.getAutoConfirmThreshold()) / 2.0;
                    int pct = (int) Math.round(conf * 100);
                    Label pill = new Label(pct + "%");
                    pill
                        .getStyleClass()
                        .addAll("conf-pill", conf >= bandMid ? "conf-hi" : "conf-lo");
                    setGraphic(pill);
                    setText(null);
                }
            }
        );

        // Action buttons cell
        mcActionCol.setCellFactory(col ->
            new TableCell<MatchHypothesis, Void>() {
                private final Button approve = createIconActionButton(
                    "Approve",
                    "M3 10 L8 15 L17 5",
                    "#b6d9be",
                    "#1a5c2a",
                    "#1a5c2a",
                    "#f0faf2"
                );
                private final Button reject = createIconActionButton(
                    "Reject",
                    "M4 4 L16 16 M16 4 L4 16",
                    "#f2c8cc",
                    "#991b1b",
                    "#991b1b",
                    "#fdf2f5"
                );

                {
                    approve.setOnAction(e ->
                        resolveItem(getIndex(), DECISION_CONFIRMED, getTableRow())
                    );
                    reject.setOnAction(e ->
                        resolveItem(getIndex(), DECISION_REJECTED, getTableRow())
                    );
                }

                @Override
                protected void updateItem(Void v, boolean empty) {
                    super.updateItem(v, empty);
                    MatchHypothesis item = empty
                        ? null
                        : getTableView().getItems().get(getIndex());
                    if (item == null) {
                        setGraphic(null);
                        return;
                    }
                    if (item.getStatus() == HypothesisStatus.PENDING_REVIEW) {
                        setGraphic(new HBox(8, approve, reject));
                    } else {
                        boolean confirmed = item.getStatus() == HypothesisStatus.APPROVED;
                        Label done = new Label(confirmed ? "CONFIRMED" : "REJECTED");
                        done.setStyle(
                            confirmed
                                ? "-fx-text-fill: #1a5c2a;"
                                : "-fx-text-fill: #800020;"
                        );
                        setGraphic(done);
                    }
                    setText(null);
                }
            }
        );
    }

    public void setItems(List<MatchHypothesis> pendingHypotheses) {
        List<MatchHypothesis> source =
            pendingHypotheses != null ? pendingHypotheses : List.of();
        hypothesesList.setAll(source);
        resolved = (int) hypothesesList
            .stream()
            .filter(h -> h.getStatus() != HypothesisStatus.PENDING_REVIEW)
            .count();
        mcCompleteBar.setVisible(false);
        mcCompleteBar.setManaged(false);
        updateProgress();
    }

    public void loadAnomalies() {
        List<Anomaly> anomalies = MainUIContext.getInstance().getAnomalies();
        if (anomalies != null && !anomalies.isEmpty()) {
            anomaliesDismissed = false;
            anomalyList.setItems(FXCollections.observableArrayList(anomalies));
            anomalyList.setCellFactory(lv -> new ListCell<>() {
                @Override protected void updateItem(Anomaly item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null) {
                        setGraphic(null);
                        setText(null);
                        return;
                    }
                    Label chip = new Label(item.getCategory().name().replace('_', ' '));
                    chip.getStyleClass().add("anomaly-chip");
                    Label desc = new Label(item.getDescription());
                    desc.getStyleClass().add("anomaly-desc");
                    desc.setWrapText(true);
                    HBox row = new HBox(10, chip, desc);
                    row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
                    setGraphic(row);
                    setText(null);
                }
            });
            anomalyPane.setVisible(true);
            anomalyPane.setManaged(true);
        } else {
            anomaliesDismissed = true;
            anomalyList.getItems().clear();
            anomalyPane.setVisible(false);
            anomalyPane.setManaged(false);
        }
        checkIfComplete();
    }

    @FXML
    void handleDismissAnomalies() {
        anomaliesDismissed = true;
        anomalyPane.setVisible(false);
        anomalyPane.setManaged(false);
        anomalyList.getItems().clear();
        MainUIContext.getInstance().setAnomalies(new ArrayList<>());
        checkIfComplete();
    }

    @FXML
    void handleApproveAllPending() {
        resolveAllPending(DECISION_CONFIRMED);
    }

    @FXML
    void handleRejectAllPending() {
        resolveAllPending(DECISION_REJECTED);
    }

    private void resolveAllPending(String decision) {
        List<MatchHypothesis> pending = hypothesesList
            .stream()
            .filter(h -> h.getStatus() == HypothesisStatus.PENDING_REVIEW)
            .collect(Collectors.toList());
        if (savingReview || pending.isEmpty()) {
            return;
        }

        SystemUser user = getOrCreateCurrentUser();
        ReconciliationService svc = getReconciliationServiceOrShowError();
        if (svc == null) {
            return;
        }

        persistDecisionsAsync(pending, decision, user, svc, null);
    }

    private void resolveItem(
        int index,
        String decision,
        TableRow<MatchHypothesis> row
    ) {
        if (savingReview || index < 0 || index >= mcTable.getItems().size()) {
            return;
        }

        MatchHypothesis h = mcTable.getItems().get(index);
        if (h.getStatus() != HypothesisStatus.PENDING_REVIEW) {
            return;
        }

        SystemUser user = getOrCreateCurrentUser();
        ReconciliationService svc = getReconciliationServiceOrShowError();
        if (svc == null) {
            return;
        }

        persistDecisionsAsync(List.of(h), decision, user, svc, row);
    }

    private void updateProgress() {
        int total = hypothesesList.size();
        if (total == 0) {
            mcProgressBar.setProgress(0);
            mcProgText.setText("0 of 0 resolved");
            checkIfComplete();
            return;
        }
        double prog = (double) resolved / total;
        mcProgressBar.setProgress(prog);
        mcProgText.setText(resolved + " of " + total + " resolved");
        checkIfComplete();
    }

    private void checkIfComplete() {
        int total = hypothesesList.size();
        boolean hypothesesDone = resolved >= total;
        boolean unmatchedDone  = pendedForLater || (unmatchedLedgerTable.getItems().isEmpty()
                              && unmatchedBankTable.getItems().isEmpty());
        if (hypothesesDone && anomaliesDismissed && unmatchedDone) {
            mcCompleteBar.setVisible(true);
            mcCompleteBar.setManaged(true);
        } else {
            mcCompleteBar.setVisible(false);
            mcCompleteBar.setManaged(false);
        }
    }

    @FXML
    void handleProceedToReport() {
        if (workspaceController != null) {
            workspaceController.unlockReport();
            return;
        }
        Object ctrl = MainUIContext.getInstance().getWorkspaceController();
        if (ctrl instanceof WorkspaceController) {
            ((WorkspaceController) ctrl).unlockReport();
        }
    }

    private Button createIconActionButton(
        String revealText,
        String iconPath,
        String borderColor,
        String iconColor,
        String textColor,
        String hoverBackground
    ) {
        SVGPath icon = new SVGPath();
        icon.setContent(iconPath);
        icon.setStyle(
            "-fx-fill: transparent; " +
            "-fx-stroke: " + iconColor + ";" +
            "-fx-stroke-width: 2;"
        );

        Button button = new Button();
        button.setGraphic(icon);
        button.setContentDisplay(ContentDisplay.LEFT);
        button.setGraphicTextGap(6);
        button.setText("");
        button.setMinWidth(34);
        button.setPrefWidth(34);
        button.setMaxWidth(34);
        button.setMinHeight(30);
        button.setPrefHeight(30);
        button.setStyle(
            "-fx-border-color: " + borderColor + ";" +
            "-fx-border-radius: 999;" +
            "-fx-background-radius: 999;" +
            "-fx-padding: 0 10 0 10;" +
            "-fx-font-size: 11px;" +
            "-fx-font-weight: bold;" +
            "-fx-text-fill: " + textColor + ";"
        );

        button.setAccessibleText(revealText);
        button.setTooltip(new Tooltip(revealText));
        button.getStyleClass().add("review-icon-button");
        button.setStyle(button.getStyle() + "-review-hover: " + hoverBackground + ";");
        UIAnimationUtil.applyButtonPressFeedback(button);
        return button;
    }

    private void showMatchDetails(MatchHypothesis previous, MatchHypothesis match) {
        evidenceSides.setVisible(match != null);
        evidenceSides.setManaged(match != null);
        if (match == null) {
            matchDetails.setText("Select a row to compare its source transactions.");
            return;
        }
        StandardizedTransaction ledger = match.getLedgerTransaction();
        StandardizedTransaction bank = match.getBankTransaction();
        ledgerEvidence.setText(describeTransaction(ledger));
        bankEvidence.setText(describeTransaction(bank));
        String reason = match.getJustification();
        if (ledger != null && bank != null) {
            String difference = ledger.getAmount().subtract(bank.getAmount()).abs().toPlainString();
            long days = Math.abs(ChronoUnit.DAYS.between(ledger.getValueDate(), bank.getValueDate()));
            matchDetails.setText("Amount difference " + difference + " · " + days + " days apart"
                + (reason == null || reason.isBlank() ? "" : "\n" + reason));
        } else {
            matchDetails.setText(reason == null ? "Match evidence is incomplete." : reason);
        }
        if (previous != null && previous != match) {
            int direction = mcTable.getItems().indexOf(match) >= mcTable.getItems().indexOf(previous) ? 1 : -1;
            UIAnimationUtil.reveal(evidenceSides, direction * 6, 0);
        }
    }

    private String describeTransaction(StandardizedTransaction transaction) {
        if (transaction == null) {
            return "Unavailable";
        }
        return transaction.getValueDate() + "  ·  " + transaction.getType()
            + "  " + transaction.getAmount().toPlainString() + "  ·  "
            + transaction.getNarrative() + "  ·  " + transaction.getTransactionId();
    }

    private void confirmVisualSave(TableRow<MatchHypothesis> row, MatchHypothesis match) {
        if (row == null || row.getItem() != match || UIAnimationUtil.isReducedMotion()) {
            return;
        }
        var saved = javafx.css.PseudoClass.getPseudoClass("decision-saved");
        row.pseudoClassStateChanged(saved, true);
        PauseTransition flash = new PauseTransition(Duration.millis(150));
        flash.setOnFinished(event -> row.pseudoClassStateChanged(saved, false));
        flash.play();
    }

    private SystemUser getOrCreateCurrentUser() {
        MainUIContext ctx = MainUIContext.getInstance();
        SystemUser user = ctx.getCurrentUser();
        if (user != null) {
            return user;
        }
        user = new SystemUser(
            UUID.randomUUID(),
            "Local User",
            "00000-0000000-0",
            "local-user",
            UserRole.ACCOUNTANT,
            "Local"
        );
        ctx.setCurrentUser(user);
        return user;
    }

    private ReconciliationService getReconciliationServiceOrShowError() {
        ReconciliationService svc = MainUIContext.getInstance()
            .getReconciliationService();
        if (svc != null) {
            return svc;
        }
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Cannot Save Review");
        alert.setHeaderText("Reconciliation service is not available");
        alert.setContentText(
            "Your decision could not be saved because the reconciliation service " +
            "is not initialized. Please restart the application and try again."
        );
        alert.showAndWait();
        return null;
    }

    private void persistDecisionsAsync(
        List<MatchHypothesis> hypotheses,
        String decision,
        SystemUser user,
        ReconciliationService service,
        TableRow<MatchHypothesis> row
    ) {
        MainUIContext context = MainUIContext.getInstance();
        var workspace = context.getActiveWorkspace();
        List<MatchHypothesis> saved = new ArrayList<>();
        List<ReconciliationRecord> approvals = new ArrayList<>();
        savingReview = true;
        reviewSaveStatus.setText("Saving decision…");
        btnApproveAllPending.setDisable(true);
        btnRejectAllPending.setDisable(true);
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() {
                for (MatchHypothesis match : hypotheses) {
                    if (DECISION_CONFIRMED.equals(decision)) {
                        approvals.add(service.confirmHypothesis(match, user));
                    } else {
                        service.rejectHypothesis(match, user);
                    }
                    saved.add(match);
                }
                return null;
            }
        };
        Runnable refresh = () -> {
            savingReview = false;
            btnApproveAllPending.setDisable(false);
            btnRejectAllPending.setDisable(false);
            if (context.getActiveWorkspace() == workspace) {
                approvals.forEach(context::addReconciledRecord);
                for (MatchHypothesis match : saved) {
                    if (match.getStatus() == HypothesisStatus.REJECTED) {
                        returnRejectedToUnmatched(match, context);
                    }
                }
                loadUnmatchedTransactions();
            }
            resolved = (int) hypothesesList.stream()
                .filter(match -> match.getStatus() != HypothesisStatus.PENDING_REVIEW)
                .count();
            mcTable.refresh();
            updateProgress();
        };
        task.setOnSucceeded(event -> {
            refresh.run();
            reviewSaveStatus.setText(saved.size() == 1 ? "Decision saved" : saved.size() + " decisions saved");
            confirmVisualSave(row, hypotheses.get(0));
        });
        task.setOnFailed(event -> {
            refresh.run();
            reviewSaveStatus.setText((saved.isEmpty() ? "Decision could not be saved. "
                : saved.size() + " saved. Remaining decisions were not saved. ")
                + task.getException().getMessage());
            UIAnimationUtil.reveal(reviewSaveStatus);
        });
        Thread thread = new Thread(task);
        thread.setDaemon(true);
        thread.start();
    }

    private void returnRejectedToUnmatched(MatchHypothesis match, MainUIContext context) {
        StandardizedTransaction ledger = match.getLedgerTransaction();
        StandardizedTransaction bank = match.getBankTransaction();
        if (ledger != null && hypothesesList.stream().noneMatch(candidate ->
            candidate.getStatus() != HypothesisStatus.REJECTED && candidate.getLedgerTransaction() != null
                && candidate.getLedgerTransaction().getTransactionId().equals(ledger.getTransactionId()))) {
            var unmatched = new ArrayList<>(context.getUnmatchedLedger());
            if (unmatched.stream().noneMatch(transaction -> transaction.getTransactionId().equals(ledger.getTransactionId()))) {
                unmatched.add(ledger);
                context.setUnmatchedLedger(unmatched);
            }
        }
        if (bank != null && hypothesesList.stream().noneMatch(candidate ->
            candidate.getStatus() != HypothesisStatus.REJECTED && candidate.getBankTransaction() != null
                && candidate.getBankTransaction().getTransactionId().equals(bank.getTransactionId()))) {
            var unmatched = new ArrayList<>(context.getUnmatchedBank());
            if (unmatched.stream().noneMatch(transaction -> transaction.getTransactionId().equals(bank.getTransactionId()))) {
                unmatched.add(bank);
                context.setUnmatchedBank(unmatched);
            }
        }
    }

    /**
     * Structured cell for one side of a match pair: narrative on top,
     * reference + value date underneath, amount emphasised at the bottom.
     */
    private TableCell<MatchHypothesis, String> matchSideCell(boolean ledgerSide) {
        return new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                MatchHypothesis h = null;
                if (!empty && getTableRow() != null) {
                    h = getTableRow().getItem();
                }
                StandardizedTransaction tx = h == null
                    ? null
                    : (ledgerSide ? h.getLedgerTransaction() : h.getBankTransaction());
                if (tx == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label narr = new Label(tx.getNarrative());
                narr.getStyleClass().add("pair-narr");
                Label meta = new Label(
                    tx.getTransactionId().toString().substring(0, 8).toUpperCase() +
                        " · " +
                        tx.getValueDate().format(PAIR_DATE_FMT)
                );
                meta.getStyleClass().add("pair-meta");
                Label amt = new Label(
                    String.format(Locale.ENGLISH, "$%,.2f", tx.getAmount())
                );
                amt.getStyleClass().add("pair-amt");
                VBox box = new VBox(2, narr, meta, amt);
                setGraphic(box);
                setText(null);
            }
        };
    }

    // ── Unified Manual Disposition Setup ─────────────────────────────────────────────

    private void setupUnifiedTables() {
        // Value factories
        ulDateCol.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getValueDate().toString()));
        ulAmtCol .setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getAmount().toPlainString()));
        ulNarrCol.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getNarrative()));
        
        ubDateCol.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getValueDate().toString()));
        ubAmtCol .setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getAmount().toPlainString()));
        ubNarrCol.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getNarrative()));

        // Proportional column widths
        unmatchedLedgerTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        ulDateCol.prefWidthProperty().bind(unmatchedLedgerTable.widthProperty().subtract(5).multiply(0.20));
        ulAmtCol .prefWidthProperty().bind(unmatchedLedgerTable.widthProperty().subtract(5).multiply(0.25));
        ulNarrCol.prefWidthProperty().bind(unmatchedLedgerTable.widthProperty().subtract(5).multiply(0.55));

        unmatchedBankTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        ubDateCol.prefWidthProperty().bind(unmatchedBankTable.widthProperty().subtract(5).multiply(0.20));
        ubAmtCol .prefWidthProperty().bind(unmatchedBankTable.widthProperty().subtract(5).multiply(0.25));
        ubNarrCol.prefWidthProperty().bind(unmatchedBankTable.widthProperty().subtract(5).multiply(0.55));

        // Ledger and Bank are multi-select
        unmatchedLedgerTable.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        unmatchedBankTable.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        
        // Populate Unresolvable reasons
        unresolvableReasonCombo.setItems(FXCollections.observableArrayList(UnresolvableReason.values()));

        // Add selection listeners
        unmatchedLedgerTable.getSelectionModel().getSelectedItems().addListener((javafx.collections.ListChangeListener<StandardizedTransaction>) c -> updateActionState());
        unmatchedBankTable.getSelectionModel().getSelectedItems().addListener((javafx.collections.ListChangeListener<StandardizedTransaction>) c -> updateActionState());
        actionNoteField.textProperty().addListener((obs, oldV, newV) -> updateActionState());
        unresolvableReasonCombo.valueProperty().addListener((obs, oldV, newV) -> updateActionState());
        
        updateActionState();
    }

    private void updateActionState() {
        List<StandardizedTransaction> ledgers = unmatchedLedgerTable.getSelectionModel().getSelectedItems();
        List<StandardizedTransaction> bank = unmatchedBankTable.getSelectionModel().getSelectedItems();
        boolean hasNote = !actionNoteField.getText().trim().isEmpty();
        boolean hasReason = unresolvableReasonCombo.getValue() != null;
        
        int lCount = ledgers.size();
        int bCount = bank.size();
        
        // Hide all buttons and tolerance by default
        btnForceLink.setVisible(false); btnForceLink.setManaged(false); btnForceLink.setDisable(true);
        btnConsolidate.setVisible(false); btnConsolidate.setManaged(false); btnConsolidate.setDisable(true);
        btnUnresolvable.setVisible(false); btnUnresolvable.setManaged(false); btnUnresolvable.setDisable(true);
        toleranceLabel.setVisible(false); toleranceLabel.setManaged(false);
        toleranceField.setVisible(false); toleranceField.setManaged(false);
        selectionSumLabel.setVisible(false); selectionSumLabel.setManaged(false);
        
        if (lCount > 0 || bCount > 0) {
            selectionSumLabel.setVisible(true); selectionSumLabel.setManaged(true);
            
            if ((lCount >= 2 && bCount >= 1) || (lCount >= 1 && bCount >= 2)) {
                java.math.BigDecimal sum = ledgers.stream()
                    .map(tx -> tx.getAmount().abs())
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                java.math.BigDecimal bSum = bank.stream()
                    .map(tx -> tx.getAmount().abs())
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                selectionSumLabel.setText(String.format("Ledger sum: %s | Bank sum: %s", 
                    sum.toPlainString(), bSum.toPlainString()));
            } else {
                selectionSumLabel.setText(String.format("Selected: %d Ledger | %d Bank", lCount, bCount));
            }
        }
        
        if (lCount == 1 && bCount == 1) {
            btnForceLink.setVisible(true); btnForceLink.setManaged(true);
            btnForceLink.setDisable(!hasNote);
        } else if ((lCount >= 2 && bCount >= 1) || (lCount >= 1 && bCount >= 2)) {
            btnConsolidate.setVisible(true); btnConsolidate.setManaged(true);
            toleranceLabel.setVisible(true); toleranceLabel.setManaged(true);
            toleranceField.setVisible(true); toleranceField.setManaged(true);
            
            btnConsolidate.setDisable(false); 
        } else if ((lCount >= 1 && bCount == 0) || (lCount == 0 && bCount == 1)) {
            btnUnresolvable.setVisible(true); btnUnresolvable.setManaged(true);
            btnUnresolvable.setDisable(!(hasNote && hasReason));
        }
    }

    public void loadUnmatchedTransactions() {
        MainUIContext ctx = MainUIContext.getInstance();
        List<StandardizedTransaction> ledger = ctx.getUnmatchedLedger();
        List<StandardizedTransaction> bank   = ctx.getUnmatchedBank();

        ObservableList<StandardizedTransaction> ledgerItems =
            FXCollections.observableArrayList(ledger != null ? ledger : List.of());
        ObservableList<StandardizedTransaction> bankItems =
            FXCollections.observableArrayList(bank   != null ? bank   : List.of());

        // We must call setupUnifiedTables once if it hasn't been called. We can do it safely here or in initialize.
        // Actually, we'll do it in initialize. Let's just set items here.
        unmatchedLedgerTable.setItems(ledgerItems);
        unmatchedBankTable  .setItems(bankItems);

        boolean anyUnmatched = !ledgerItems.isEmpty() || !bankItems.isEmpty();
        manualActionPane.setVisible(anyUnmatched);
        manualActionPane.setManaged(anyUnmatched);
        checkIfComplete();
    }

    @FXML
    void handleForceLink() {
        StandardizedTransaction selectedLedger = unmatchedLedgerTable.getSelectionModel().getSelectedItem();
        StandardizedTransaction selectedBank   = unmatchedBankTable.getSelectionModel().getSelectedItem();
        String justification = actionNoteField.getText().trim();

        if (selectedLedger == null || selectedBank == null || justification.isBlank()) return;

        SystemUser user = getOrCreateCurrentUser();
        ReconciliationService svc = getReconciliationServiceOrShowError();
        if (svc == null) return;

        showActionFeedback("Saving forced reconciliation...");

        Task<ReconciliationRecord> task = new Task<>() {
            @Override
            protected ReconciliationRecord call() {
                return svc.forceReconcile(selectedLedger, selectedBank, user, justification);
            }
        };

        task.setOnSucceeded(e -> Platform.runLater(() -> {
            ReconciliationRecord record = task.getValue();
            MainUIContext ctx = MainUIContext.getInstance();
            ctx.addReconciledRecord(record);

            unmatchedLedgerTable.getItems().remove(selectedLedger);
            unmatchedBankTable  .getItems().remove(selectedBank);
            syncUnmatchedToContext();

            actionNoteField.clear();
            showActionFeedback("Force-linked: " + selectedLedger.getNarrative()
                + "  ↔  " + selectedBank.getNarrative());
            checkCompletionAndVisibility();
        }));

        task.setOnFailed(e -> Platform.runLater(() -> {
            showActionFeedback("Error: " + task.getException().getMessage());
        }));

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    @FXML
    void handleConsolidate() {
        List<StandardizedTransaction> selectedBank = new ArrayList<>(
            unmatchedBankTable.getSelectionModel().getSelectedItems());
        List<StandardizedTransaction> selectedLedger = new ArrayList<>(
            unmatchedLedgerTable.getSelectionModel().getSelectedItems());

        if (selectedBank.isEmpty() || selectedLedger.isEmpty()) return;

        double tolerancePct;
        try {
            tolerancePct = Double.parseDouble(toleranceField.getText().trim()) / 100.0;
        } catch (NumberFormatException ex) {
            showActionFeedback("Invalid tolerance value — enter a number like 2.0");
            return;
        }

        SystemUser user = getOrCreateCurrentUser();
        ReconciliationService svc = getReconciliationServiceOrShowError();
        if (svc == null) return;

        btnConsolidate.setDisable(true);

        Task<List<aval.domain.ai.ReconciliationRecord>> task = new Task<>() {
            @Override
            protected List<aval.domain.ai.ReconciliationRecord> call() {
                List<aval.domain.ai.Anomaly> newAnomalies = new ArrayList<>();
                List<aval.domain.ai.ReconciliationRecord> records = svc.consolidateMultiSource(
                    MainUIContext.getInstance().getActiveWorkspace(),
                    selectedLedger, selectedBank, tolerancePct, newAnomalies, user);

                if (!newAnomalies.isEmpty()) {
                    List<aval.domain.ai.Anomaly> existing =
                        MainUIContext.getInstance().getAnomalies();
                    if (existing == null) existing = new ArrayList<>();
                    else existing = new ArrayList<>(existing);
                    existing.addAll(newAnomalies);
                    MainUIContext.getInstance().setAnomalies(existing);
                }
                return records;
            }
        };

        task.setOnSucceeded(e -> Platform.runLater(() -> {
            List<aval.domain.ai.ReconciliationRecord> records = task.getValue();

            if (records.isEmpty()) {
                loadAnomalies();
                showActionFeedback("Variance detected — anomaly logged. Adjust selection or tolerance.");
            } else {
                records.forEach(r -> MainUIContext.getInstance().addReconciledRecord(r));
                
                selectedLedger.forEach(l -> unmatchedLedgerTable.getItems().remove(l));
                selectedBank.forEach(b -> unmatchedBankTable.getItems().remove(b));
                syncUnmatchedToContext();

                showActionFeedback(records.size() + " ledger/bank entries consolidated successfully");
                checkCompletionAndVisibility();
            }
            btnConsolidate.setDisable(false);
        }));

        task.setOnFailed(e -> Platform.runLater(() -> {
            showActionFeedback("Error: " + task.getException().getMessage());
            btnConsolidate.setDisable(false);
        }));

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    @FXML
    void handleUnresolvable() {
        List<StandardizedTransaction> ledgers = new ArrayList<>(unmatchedLedgerTable.getSelectionModel().getSelectedItems());
        List<StandardizedTransaction> banks = new ArrayList<>(unmatchedBankTable.getSelectionModel().getSelectedItems());
        UnresolvableReason reason = unresolvableReasonCombo.getValue();
        String note = actionNoteField.getText().trim();
        
        if (reason == null || note.isEmpty()) return;
        
        SystemUser user = getOrCreateCurrentUser();
        ReconciliationService svc = getReconciliationServiceOrShowError();
        if (svc == null) return;
        
        btnUnresolvable.setDisable(true);
        
        Task<List<UnresolvableRecord>> task = new Task<>() {
            @Override
            protected List<UnresolvableRecord> call() {
                List<UnresolvableRecord> records = new ArrayList<>();
                for (StandardizedTransaction bank : banks) {
                    records.add(svc.markAsUnresolvable(bank, TransactionSide.BANK, reason, note, user));
                }
                for (StandardizedTransaction ledger : ledgers) {
                    records.add(svc.markAsUnresolvable(ledger, TransactionSide.LEDGER, reason, note, user));
                }
                return records;
            }
        };
        
        task.setOnSucceeded(e -> Platform.runLater(() -> {
            List<UnresolvableRecord> records = task.getValue();
            records.forEach(r -> MainUIContext.getInstance().addUnresolvableRecord(r));
            
            banks.forEach(b -> unmatchedBankTable.getItems().remove(b));
            ledgers.forEach(l -> unmatchedLedgerTable.getItems().remove(l));
            syncUnmatchedToContext();
            
            unresolvableReasonCombo.getSelectionModel().clearSelection();
            actionNoteField.clear();
            showActionFeedback("Marked " + records.size() + " item(s) as unresolvable: " + reason.name());
            
            checkCompletionAndVisibility();
            btnUnresolvable.setDisable(false);
        }));
        
        task.setOnFailed(e -> Platform.runLater(() -> {
            showActionFeedback("Error: " + task.getException().getMessage());
            btnUnresolvable.setDisable(false);
        }));
        
        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    @FXML
    void handlePendLater() {
        pendedForLater = true;
        manualActionPane.setVisible(false);
        manualActionPane.setManaged(false);
        checkIfComplete();
        showActionFeedback("Remaining items pended. You can now proceed to the report.");
    }

    private void syncUnmatchedToContext() {
        MainUIContext.getInstance().setUnmatchedLedger(new ArrayList<>(unmatchedLedgerTable.getItems()));
        MainUIContext.getInstance().setUnmatchedBank(new ArrayList<>(unmatchedBankTable.getItems()));
    }

    private void checkCompletionAndVisibility() {
        if (unmatchedLedgerTable.getItems().isEmpty() && unmatchedBankTable.getItems().isEmpty()) {
            manualActionPane.setVisible(false);
            manualActionPane.setManaged(false);
        }
        checkIfComplete();
    }

    private void showActionFeedback(String msg) {
        actionFeedback.setText(msg);
        actionFeedback.setVisible(true);
        actionFeedback.setManaged(true);
    }
}

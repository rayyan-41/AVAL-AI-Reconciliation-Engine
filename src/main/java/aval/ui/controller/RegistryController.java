package aval.ui.controller;

import aval.domain.core.ClientOrganization;
import aval.domain.core.MatchingConfig;
import aval.domain.core.ReconciliationWorkspace;
import aval.persistence.DataStore;
import aval.ui.MainUIContext;
import aval.ui.util.UIAnimationUtil;
import java.util.List;
import java.util.UUID;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public class RegistryController {

    @FXML private TextField searchField;
    @FXML private Label userLabel;
    @FXML private TableView<ClientOrganization> clientTable;
    @FXML private TableColumn<ClientOrganization, String> nameCol;
    @FXML private TableColumn<ClientOrganization, String> contactCol;
    @FXML private Button openClientButton;

    //-------------- Attributes ----------------------//
    private ObservableList<ClientOrganization> allClients;
    private FilteredList<ClientOrganization> filtered;

    public void initialize() {
        // Set user label from current user
        var currentUser = MainUIContext.getInstance().getCurrentUser();
        if (currentUser != null && userLabel != null) {
            userLabel.setText("Signed in as " + currentUser.getFullName());
        }

        allClients = FXCollections.observableArrayList();
        filtered = new FilteredList<>(allClients, p -> true);

        searchField.textProperty().addListener((obs, old, nw) -> {
            filtered.setPredicate(c ->
                nw == null || nw.isBlank() ||
                c.getName().toLowerCase().contains(nw.toLowerCase()) ||
                c.getOrgId().toString().contains(nw.toLowerCase())
            );
        });

        nameCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow().getItem() == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                ClientOrganization c = getTableRow().getItem();
                VBox box = new VBox(2);
                Label n = new Label(c.getName());
                n.setStyle("-fx-font-weight: bold; -fx-text-fill: -fx-text-primary; -fx-font-size: 14px;");
                Label id = new Label(c.getOrgId().toString());
                id.setStyle("-fx-font-family: 'Consolas'; -fx-text-fill: -fx-text-muted; -fx-font-size: 11px;");
                box.getChildren().addAll(n, id);
                setGraphic(box);
                setText(null);
            }
        });

        contactCol.setCellValueFactory(cell -> {
            String contact = cell.getValue().getContactMetadata();
            return new SimpleStringProperty(contact == null || contact.isBlank() ? "—" : contact);
        });
        clientTable.setItems(filtered);
        clientTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        clientTable.setPlaceholder(new Label("No clients to show"));
        openClientButton.disableProperty().bind(
            clientTable.getSelectionModel().selectedItemProperty().isNull()
        );
        UIAnimationUtil.applyButtonPressFeedback(openClientButton);
        clientTable.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                handleOpenSelected();
                event.consume();
            }
        });

        DataStore ds = MainUIContext.getInstance().getDataStore();
        if (ds == null) {
            clientTable.setPlaceholder(new Label("Client storage is unavailable"));
            return;
        }

        clientTable.setPlaceholder(new Label("Loading clients…"));
        Task<List<ClientOrganization>> loadTask = new Task<>() {
            @Override
            protected List<ClientOrganization> call() {
                return ds.findAllClients();
            }
        };
        loadTask.setOnSucceeded(e -> {
            allClients.setAll(loadTask.getValue());
            clientTable.setPlaceholder(new Label("No clients to show"));
        });
        loadTask.setOnFailed(e -> clientTable.setPlaceholder(new Label("Could not load clients")));
        Thread loadThread = new Thread(loadTask);
        loadThread.setDaemon(true);
        loadThread.start();
    }

    @FXML
    private void handleRowClick(MouseEvent e) {
        if (e.getClickCount() == 2) {
            handleOpenSelected();
        }
    }

    @FXML
    private void handleOpenSelected() {
        ClientOrganization selected = clientTable.getSelectionModel().getSelectedItem();
        if (selected != null) {
            openWorkspace(selected);
        }
    }

    private void openWorkspace(ClientOrganization client) {
        DataStore ds = MainUIContext.getInstance().getDataStore();

        ReconciliationWorkspace workspace;
        if (ds != null) {
            java.util.Optional<ReconciliationWorkspace> existing = ds.findLatestWorkspaceForClient(client.getOrgId());
            if (existing.isPresent()) {
                workspace = existing.get();
            } else {
                workspace = new ReconciliationWorkspace(UUID.randomUUID(), client, new MatchingConfig());
                try {
                    ds.saveReconciliationWorkspace(workspace);
                } catch (RuntimeException e) {
                    System.err.println("[REGISTRY] Failed to persist workspace: " + e.getMessage());
                    Alert alert = new Alert(Alert.AlertType.ERROR);
                    alert.setTitle("Database Error");
                    alert.setHeaderText("Could not create workspace");
                    alert.setContentText(
                        "Failed to save workspace to the database. Please check your database " +
                        "connection and try again.\n\nDetail: " + e.getMessage());
                    alert.showAndWait();
                    return;  // CRITICAL: stop navigation — do not proceed without a persisted workspace
                }
            }
        } else {
            workspace = new ReconciliationWorkspace(UUID.randomUUID(), client, new MatchingConfig());
        }

        MainUIContext ctx = MainUIContext.getInstance();
        ctx.setActiveClient(client);
        ctx.setActiveWorkspace(workspace);
        navigateTo("Workspace.fxml");
    }

    @FXML
    private void handleSignOut() {
        navigateTo("Auth.fxml");
    }

    @FXML
    private void handleAddClient() {
        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle("Add New Client");
        dialog.setHeaderText("Enter the name of the new client organisation.");

        ButtonType addButton = new ButtonType("Add", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(addButton, ButtonType.CANCEL);

        TextField nameField = new TextField();
        nameField.setPromptText("Company name");
        dialog.getDialogPane().setContent(nameField);

        Node addNode = dialog.getDialogPane().lookupButton(addButton);
        addNode.setDisable(true);
        nameField.textProperty().addListener(
            (obs, old, nw) -> addNode.setDisable(nw == null || nw.trim().isBlank())
        );

        dialog.setResultConverter(btn -> {
            if (btn == addButton) return nameField.getText().trim();
            return null;
        });

        dialog.showAndWait().ifPresent(name -> {
            ClientOrganization newClient = new ClientOrganization(
                UUID.randomUUID(),
                name,
                ""
            );
            DataStore ds = MainUIContext.getInstance().getDataStore();
            Task<Void> saveTask = new Task<>() {
                @Override
                protected Void call() throws Exception {
                    ds.saveClientOrganization(newClient);
                    return null;
                }
            };
            saveTask.setOnSucceeded(e -> Platform.runLater(() -> allClients.add(newClient)));
            saveTask.setOnFailed(e ->
                System.err.println("Failed to save client: " + saveTask.getException().getMessage())
            );
            Thread saveThread = new Thread(saveTask);
            saveThread.setDaemon(true);
            saveThread.start();
        });
    }

    private void navigateTo(String fxml) {
        try {
            Stage stage = (Stage) searchField.getScene().getWindow();
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/aval/ui/views/" + fxml));
            Parent root = loader.load();
            Scene newScene = new Scene(root);
            newScene.getStylesheets().addAll(searchField.getScene().getStylesheets());
            stage.setScene(newScene);
        } catch (Exception e) {
            System.err.println("Could not navigate to " + fxml + " (it might not be created yet).");
            e.printStackTrace();
        }
    }
}

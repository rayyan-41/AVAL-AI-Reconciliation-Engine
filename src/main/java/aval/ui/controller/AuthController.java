package aval.ui.controller;

import aval.domain.SystemUser;
import aval.persistence.DataStore;
import aval.ui.MainUIContext;
import aval.ui.util.UIAnimationUtil;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import java.util.ArrayList;
import java.util.List;

public class AuthController {

    //-------------- Attributes ----------------------//
    @FXML
    private HBox rootNode;

    private double xOffset = 0;
    private double yOffset = 0;

    @FXML
    private void handleClose() {
        System.exit(0);
    }

    @FXML
    private TextField workspaceIdField;

    @FXML
    private PasswordField passkeyField;

    @FXML
    private VBox loginForm;

    @FXML
    private VBox createUserForm;

    @FXML
    private Button signInButton;

    @FXML
    private Label authFeedback;

    @FXML
    public void initialize() {
        UIAnimationUtil.applyButtonPressFeedback(signInButton);
        if (rootNode != null) {
            rootNode.setOnMousePressed(e -> {
                xOffset = e.getSceneX();
                yOffset = e.getSceneY();
            });
            rootNode.setOnMouseDragged(e -> {
                Stage stage = (Stage) rootNode.getScene().getWindow();
                stage.setX(e.getScreenX() - xOffset);
                stage.setY(e.getScreenY() - yOffset);
            });
        }
        DataStore ds = MainUIContext.getInstance().getDataStore();
        if (ds != null && !ds.isAnyUserRegistered()) {
            if (loginForm != null) {
                loginForm.setVisible(false);
                loginForm.setManaged(false);
            }
            if (createUserForm != null) {
                createUserForm.setVisible(true);
                createUserForm.setManaged(true);
            }
        }
    }

    @FXML
    private void handleRegister() {
        navigateTo("Register.fxml");
    }

    @FXML
    private void handleAuthenticate() {
        if (signInButton.isDisabled()) {
            return;
        }
        String username = workspaceIdField.getText().trim();
        String passkey = passkeyField.getText();

        if (username.isBlank() || passkey.isBlank()) {
            showFeedback("Enter your username and password.");
            (username.isBlank() ? workspaceIdField : passkeyField).requestFocus();
            return;
        }
        DataStore ds = MainUIContext.getInstance().getDataStore();
        if (ds == null) {
            showFeedback("Sign-in is unavailable. Check the database connection.");
            return;
        }

        signInButton.setDisable(true);
        signInButton.setText("Signing in…");
        authFeedback.setVisible(false);
        authFeedback.setManaged(false);
        Task<SystemUser> authTask = new Task<>() {
            @Override
            protected SystemUser call() {
                return ds.findSystemUserByCredentials(username, passkey);
            }
        };

        authTask.setOnSucceeded(e -> {
            resetSignInButton();
            SystemUser user = authTask.getValue();
            if (user != null) {
                MainUIContext.getInstance().setCurrentUser(user);
                navigateTo("Registry.fxml");
            } else {
                showFeedback("Sign-in failed. Check your username and password.");
                passkeyField.requestFocus();
            }
        });

        authTask.setOnFailed(e -> {
            resetSignInButton();
            showFeedback("Could not sign in. Try again.");
            System.err.println("Authentication failed: " + authTask.getException().getMessage());
        });

        Thread authThread = new Thread(authTask);
        authThread.setDaemon(true);
        authThread.start();
    }

    private void resetSignInButton() {
        signInButton.setDisable(false);
        signInButton.setText("Sign in");
    }

    private void showFeedback(String message) {
        authFeedback.setText(message);
        authFeedback.setVisible(true);
        authFeedback.setManaged(true);
        UIAnimationUtil.reveal(authFeedback);
    }

    private void navigateTo(String fxml) {
        try {
            Stage currentStage = (Stage) workspaceIdField
                .getScene()
                .getWindow();

            // Create fresh loader each time to avoid node reuse issues
            FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/aval/ui/views/" + fxml)
            );
            Parent root = loader.load();

            List<String> oldStyles = new ArrayList<>(workspaceIdField.getScene().getStylesheets());

            if (fxml.equals("Registry.fxml")) {
                Stage newStage = new Stage();
                newStage.setTitle("AVAL AIRE");
                newStage.initStyle(javafx.stage.StageStyle.DECORATED);
                Scene newScene = new Scene(root, 1200, 800);
                newScene.getStylesheets().addAll(oldStyles);
                newStage.setScene(newScene);
                newStage.centerOnScreen();
                newStage.show();
                currentStage.close();
            } else {
                Scene newScene = new Scene(root);
                newScene.getStylesheets().addAll(oldStyles);
                currentStage.setScene(newScene);
                currentStage.centerOnScreen();
            }
        } catch (Exception e) {
            System.err.println(
                "Could not navigate to " +
                    fxml +
                    " (it might not be created yet in this Phase)."
            );
            e.printStackTrace();
        }
    }
}

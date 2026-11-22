package aval.ui.controller;

import aval.ui.util.UIAnimationUtil;
import java.io.IOException;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.stage.Stage;

public class SplashController {

    @FXML private Label wordmark;
    @FXML private Button continueButton;

    public void initialize() {
        UIAnimationUtil.applyButtonPressFeedback(continueButton);
        Platform.runLater(() -> {
            UIAnimationUtil.reveal(wordmark);
            UIAnimationUtil.reveal(continueButton);
            continueButton.requestFocus();
        });
    }

    @FXML
    private void showSignIn() {
        Scene current = continueButton.getScene();
        if (current == null || !(current.getWindow() instanceof Stage stage)) {
            return;
        }
        try {
            Parent root = FXMLLoader.load(getClass().getResource("/aval/ui/views/Auth.fxml"));
            Scene signIn = new Scene(root);
            signIn.getStylesheets().addAll(current.getStylesheets());
            stage.setScene(signIn);
            stage.centerOnScreen();
        } catch (IOException failure) {
            Alert alert = new Alert(Alert.AlertType.ERROR, "Could not open sign-in. Try again.");
            alert.initOwner(stage);
            alert.showAndWait();
        }
    }
}

package aval.ui.controller;

import aval.ui.util.UIAnimationUtil;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

public class SplashController {

    @FXML
    private VBox splashContent;

    public void initialize() {
        splashContent.sceneProperty().addListener((observable, oldScene, scene) -> {
            if (scene != null) {
                Platform.runLater(this::showSignIn);
            }
        });
    }

    private void showSignIn() {
        Scene scene = splashContent.getScene();
        if (scene == null || !(scene.getWindow() instanceof Stage stage)
            || stage.getScene() != scene) {
            return;
        }
        if (UIAnimationUtil.isReducedMotion()) {
            navigateTo("Auth.fxml");
            return;
        }
        UIAnimationUtil.reveal(splashContent);
        PauseTransition hold = new PauseTransition(Duration.millis(240));
        hold.setOnFinished(event -> {
            if (stage.getScene() == scene && stage.isShowing()) {
                navigateTo("Auth.fxml");
            }
        });
        hold.play();
    }

    private void navigateTo(String fxml) {
        try {
            Stage stage = (Stage) splashContent.getScene().getWindow();
            FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/aval/ui/views/" + fxml)
            );
            Parent root = loader.load();
            Scene newScene = new Scene(root);

            // Reapply existing stylesheets from the old scene if any
            newScene
                .getStylesheets()
                .addAll(splashContent.getScene().getStylesheets());

            stage.setScene(newScene);
            stage.centerOnScreen();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}

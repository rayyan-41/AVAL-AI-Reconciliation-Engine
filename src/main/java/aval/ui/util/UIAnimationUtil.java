package aval.ui.util;

import java.util.List;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.util.Duration;

public final class UIAnimationUtil {

    private static final Object SCALE_ANIMATION = new Object();
    private static final Object REVEAL_ANIMATION = new Object();
    private static final Interpolator ENTRANCE_EASE = Interpolator.SPLINE(0.23, 1, 0.32, 1);
    private static boolean reducedMotion = Boolean.getBoolean("aval.reduceMotion");

    private UIAnimationUtil() {}

    public static boolean isReducedMotion() {
        return reducedMotion;
    }

    public static void setReducedMotion(boolean reduced) {
        reducedMotion = reduced;
    }

    public static Animation reveal(Node node) {
        return reveal(node, 0, 5);
    }

    public static Animation reveal(Node node, double offsetX, double offsetY) {
        if (node.getProperties().remove(REVEAL_ANIMATION) instanceof Animation previous) {
            previous.stop();
        }
        node.setOpacity(1);
        node.setTranslateX(0);
        node.setTranslateY(0);
        if (reducedMotion) {
            return null;
        }
        Duration duration = Duration.millis(170);
        FadeTransition fade = new FadeTransition(duration, node);
        fade.setFromValue(0.7);
        fade.setToValue(1);
        fade.setInterpolator(ENTRANCE_EASE);
        TranslateTransition slide = new TranslateTransition(duration, node);
        slide.setFromX(offsetX);
        slide.setToX(0);
        slide.setFromY(offsetY);
        slide.setToY(0);
        slide.setInterpolator(ENTRANCE_EASE);

        ParallelTransition transition = new ParallelTransition(fade, slide);
        node.getProperties().put(REVEAL_ANIMATION, transition);
        transition.setOnFinished(event -> node.getProperties().remove(REVEAL_ANIMATION, transition));
        transition.play();
        return transition;
    }

    public static void playStaggeredEntrance(
        List<? extends Node> nodes,
        Duration perItemDuration,
        Duration stagger
    ) {
        if (reducedMotion) {
            return;
        }
        for (int i = 0; i < nodes.size(); i++) {
            Node node = nodes.get(i);
            node.setOpacity(0);
            node.setTranslateY(10);

            FadeTransition fade = new FadeTransition(perItemDuration, node);
            fade.setFromValue(0);
            fade.setToValue(1);
            fade.setInterpolator(Interpolator.EASE_OUT);
            fade.setDelay(stagger.multiply(i));

            TranslateTransition slide = new TranslateTransition(perItemDuration, node);
            slide.setFromY(10);
            slide.setToY(0);
            slide.setInterpolator(Interpolator.EASE_OUT);
            slide.setDelay(stagger.multiply(i));

            new ParallelTransition(fade, slide).play();
        }
    }

    public static void rollNumber(
        Label targetLabel,
        double target,
        int decimals,
        String suffix
    ) {
        if (reducedMotion) {
            targetLabel.setText(formatNumber(target, decimals, suffix));
            return;
        }
        DoubleProperty value = new SimpleDoubleProperty(0);
        value.addListener((obs, oldVal, newVal) -> {
            targetLabel.setText(formatNumber(newVal.doubleValue(), decimals, suffix));
        });

        Timeline timeline = new Timeline(
            new KeyFrame(Duration.ZERO, new KeyValue(value, 0)),
            new KeyFrame(Duration.millis(290), new KeyValue(value, target, Interpolator.EASE_BOTH))
        );
        timeline.play();
    }

    public static void applyHoverLift(Node node) {
        node.setOnMouseEntered(e -> animateScale(node, 1.02, Duration.millis(200)));
        node.setOnMouseExited(e -> animateScale(node, 1.0, Duration.millis(200)));
    }

    public static void applyButtonPressFeedback(Node node) {
        node.setOnMousePressed(e -> animateScale(node, 0.97, Duration.millis(90)));
        node.setOnMouseReleased(e -> animateScale(node, 1.0, Duration.millis(110)));
        node.setOnMouseExited(e -> animateScale(node, 1.0, Duration.millis(110)));
    }

    public static void activateDropZone(Region dropZone) {
        animateScale(dropZone, 1.02, Duration.millis(200));
        dropZone.setStyle(
            "-fx-background-color: rgba(128, 0, 32, 0.10);" +
            "-fx-border-color: rgba(128, 0, 32, 0.45);"
        );
    }

    public static void resetDropZone(Region dropZone) {
        animateScale(dropZone, 1.0, Duration.millis(200));
        dropZone.setStyle("");
    }

    private static String formatNumber(double value, int decimals, String suffix) {
        return String.format("%." + decimals + "f", value) + (suffix == null ? "" : suffix);
    }

    private static void animateScale(Node node, double to, Duration duration) {
        if (node.getProperties().remove(SCALE_ANIMATION) instanceof Animation previous) {
            previous.stop();
        }
        if (reducedMotion || node.isDisabled()) {
            node.setScaleX(1);
            node.setScaleY(1);
            return;
        }
        ScaleTransition st = new ScaleTransition(duration, node);
        st.setToX(to);
        st.setToY(to);
        st.setInterpolator(Interpolator.EASE_BOTH);
        node.getProperties().put(SCALE_ANIMATION, st);
        st.setOnFinished(event -> node.getProperties().remove(SCALE_ANIMATION, st));
        st.play();
    }
}

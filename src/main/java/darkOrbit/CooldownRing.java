package darkOrbit;

import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.StrokeType;

public class CooldownRing extends Pane {

    private static final double RING_SIZE = 14;

    private final Circle background;
    private final Arc progress;
    private boolean pulsing;
    private double lastFraction = -1;

    public CooldownRing(double offsetX) {
        setManaged(false);
        setMouseTransparent(true);
        background = new Circle(RING_SIZE / 2);
        background.setRadius(RING_SIZE / 2);
        background.setFill(Color.rgb(20, 20, 30, 0.75));
        background.setStroke(Color.rgb(80, 80, 100));
        background.setStrokeWidth(1);

        progress = new Arc(RING_SIZE / 2, RING_SIZE / 2, RING_SIZE / 2 - 1, RING_SIZE / 2 - 1, 90, 0);
        progress.setType(ArcType.ROUND);
        progress.setFill(Color.rgb(60, 200, 80, 0.9));
        progress.setStrokeType(StrokeType.INSIDE);

        getChildren().addAll(background, progress);
        setTranslateX(offsetX);
        setPrefSize(RING_SIZE, RING_SIZE);
    }

    public void setProgress(double fraction) {
        double clamped = Math.max(0, Math.min(1, fraction));
        if (Math.abs(clamped - lastFraction) < 0.02 && !(clamped >= 1.0 && !pulsing)) {
            return;
        }
        lastFraction = clamped;
        progress.setLength(-360 * clamped);
        boolean ready = clamped >= 1.0;
        if (ready && !pulsing) {
            pulsing = true;
            background.setStroke(Color.LIME);
        } else if (!ready && pulsing) {
            pulsing = false;
            background.setStroke(Color.rgb(80, 80, 100));
        }
    }
}

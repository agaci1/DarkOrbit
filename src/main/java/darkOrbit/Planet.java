package darkOrbit;

import javafx.scene.CacheHint;
import javafx.scene.image.ImageView;

public class Planet {
    /**
     * Approximate opaque disk radius as a fraction of the sprite box ({@code size}). PNGs leave
     * transparent margins / glow, so matching only “half box” pushes the ship far outside the art.
     */
    private static final double COLLISION_RADIUS_FRAC = 0.32;

    private final ImageView view;
    private final double centerX;
    private final double centerY;
    private final double collisionRadius;

    public Planet(String imageFile, double x, double y, double size) {
        centerX = x;
        centerY = y;
        collisionRadius = size * COLLISION_RADIUS_FRAC;

        view = new ImageView(Assets.image(imageFile));
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setPreserveRatio(true);
        view.setSmooth(false);
        view.setPickOnBounds(false);
        view.setManaged(false);
        view.setCache(true);
        view.setCacheHint(CacheHint.SPEED);
        view.setTranslateX(x - size / 2);
        view.setTranslateY(y - size / 2);
    }

    public ImageView getView() {
        return view;
    }

    public double getCenterX() {
        return centerX;
    }

    public double getCenterY() {
        return centerY;
    }

    public double getCollisionRadius() {
        return collisionRadius;
    }
}

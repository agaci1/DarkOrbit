package darkOrbit;

/** Shared world bounds and visuals scale vs the original prototype (2200×1600-ish). */
public final class GameWorld {

    /** World size in gameplay units — large margins so edge spawns are not trapped by planets. */
    public static final double WIDTH = 4900;
    public static final double HEIGHT = 3520;

    /** Uniform scale for sprites (ship HP bar, projectile, effects) tied to proportions. */
    public static final double VISUAL_SCALE = 1.75;

    /** Old prototype width reference for repositioning authored content. */
    private static final double LEGACY_W = 2200;
    private static final double LEGACY_H = 1600;

    /**
     * After mapping legacy coordinates, pull toward world center so planets sit in the mid field,
     * keeping the outer rim mostly open for aliens that spawn on the border.
     */
    private static final double PLANET_CENTER_PULL = 0.68;

    private GameWorld() {
    }

    /** Map a legacy-authored X coordinate into the wider world. */
    public static double legacyX(double x) {
        return x * WIDTH / LEGACY_W;
    }

    /** Map a legacy-authored Y coordinate into the taller world. */
    public static double legacyY(double y) {
        return y * HEIGHT / LEGACY_H;
    }

    /** Scale a legacy-authored size value (planet diameters etc.). */
    public static double legacySize(double size) {
        return size * VISUAL_SCALE;
    }

    /** Planet X: legacy spot → world X, compressed toward world center. */
    public static double planetLayoutX(double legacyAuthorX) {
        double u = legacyX(legacyAuthorX);
        double cx = WIDTH * 0.5;
        return cx + (u - cx) * PLANET_CENTER_PULL;
    }

    /** Planet Y: legacy spot → world Y, compressed toward center. */
    public static double planetLayoutY(double legacyAuthorY) {
        double v = legacyY(legacyAuthorY);
        double cy = HEIGHT * 0.5;
        return cy + (v - cy) * PLANET_CENTER_PULL;
    }

    /** Star count scales ~linearly with world area (keeps similar density without huge slowdown). */
    public static int starCount() {
        double areaFrac = WIDTH * HEIGHT / (LEGACY_W * LEGACY_H);
        int n = (int) Math.round(105 * Math.sqrt(areaFrac));
        return Math.min(220, Math.max(55, n));
    }
}

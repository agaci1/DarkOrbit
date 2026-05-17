package darkOrbit;

import java.util.List;

/**
 * Circle-vs-circle collision so ships and aliens slide around planets instead of passing through.
 */
public final class PlanetCollision {

    private PlanetCollision() {
    }

    /** Default passes (player). */
    public static void resolve(double[] position, double entityRadius, List<Planet> planets) {
        resolve(position, entityRadius, planets, 2);
    }

    /** Extra passes reduce edge cases where fast movers get wedged between clamp + planet. */
    public static void resolve(double[] position, double entityRadius, List<Planet> planets, int passes) {
        if (planets.isEmpty()) {
            return;
        }
        passes = Math.max(1, Math.min(8, passes));
        double x = position[0];
        double y = position[1];

        for (int pass = 0; pass < passes; pass++) {
            for (Planet planet : planets) {
                double px = planet.getCenterX();
                double py = planet.getCenterY();
                double cr = planet.getCollisionRadius();
                double dx = x - px;
                double dy = y - py;
                double minDist = entityRadius + cr;
                double reachSq = minDist * minDist;
                double distSq = dx * dx + dy * dy;

                final double broadMargin = 40;
                double broadLimit = minDist + broadMargin;
                if (distSq > broadLimit * broadLimit) {
                    continue;
                }

                if (distSq >= reachSq) {
                    continue;
                }

                if (distSq < 1e-6) {
                    dx = 1;
                    dy = 0;
                    distSq = 1;
                }

                double dist = Math.sqrt(distSq);
                double push = minDist - dist;
                x += (dx / dist) * push;
                y += (dy / dist) * push;
            }
        }

        position[0] = x;
        position[1] = y;
    }

    /**
     * Cheap broad-phase: true if the entity lies within roughly {@code extraMargin} of any planet disk.
     * Used so open-space movers can skip heavy multi-pass separation.
     */
    public static boolean nearAnyPlanet(double x, double y, double entityRadius, List<Planet> planets,
            double extraMargin) {
        if (planets.isEmpty()) {
            return false;
        }
        double em = Math.max(0, extraMargin);
        for (Planet planet : planets) {
            double dx = x - planet.getCenterX();
            double dy = y - planet.getCenterY();
            double limit = entityRadius + planet.getCollisionRadius() + em;
            if (dx * dx + dy * dy <= limit * limit) {
                return true;
            }
        }
        return false;
    }

    /** One cheap pass far from planets; two passes near crowded fields (was 3 for every alien always). */
    public static void resolveAdaptive(double[] position, double entityRadius, List<Planet> planets) {
        if (planets.isEmpty()) {
            return;
        }
        boolean nearField = nearAnyPlanet(position[0], position[1], entityRadius, planets, 88);
        resolve(position, entityRadius, planets, nearField ? 2 : 1);
    }

    /**
     * {@code true} when the entity is farther than {@code maxStepTravel + slack} outside every planet’s
     * combined radius (entity + planet collision), so one movement step cannot tunnel into a disk.
     */
    public static boolean isFullySeparatedFromPlanets(double x, double y, double entityRadius,
            double maxStepTravel, List<Planet> planets, double slack) {
        if (planets.isEmpty()) {
            return true;
        }
        double margin = Math.max(0.5, maxStepTravel + Math.max(0, slack));
        for (Planet planet : planets) {
            double dx = x - planet.getCenterX();
            double dy = y - planet.getCenterY();
            double limit = entityRadius + planet.getCollisionRadius() + margin;
            double limSq = limit * limit;
            if (dx * dx + dy * dy <= limSq) {
                return false;
            }
        }
        return true;
    }

    public static boolean touchesAny(double x, double y, double entityRadius, List<Planet> planets) {
        for (Planet planet : planets) {
            double dx = x - planet.getCenterX();
            double dy = y - planet.getCenterY();
            double minDist = entityRadius + planet.getCollisionRadius();
            if (dx * dx + dy * dy < minDist * minDist) {
                return true;
            }
        }
        return false;
    }
}

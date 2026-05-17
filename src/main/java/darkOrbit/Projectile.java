package darkOrbit;

import javafx.scene.CacheHint;
import javafx.scene.Group;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Rotate;

/** Primary-fire bolt — one lightweight node (moving Group + single rounded rect). */
public class Projectile {

    private static final int DAMAGE = 100;
    private static final double SPEED = 880;

    /** If cursor is closer than this to hull/nose for aim/fire direction. */
    private static final double MIN_AIM_DISTANCE = 78 * GameWorld.VISUAL_SCALE;

    public static double minAimDistSq() {
        return MIN_AIM_DISTANCE * MIN_AIM_DISTANCE;
    }

    private static final double HIT_RADIUS = 11 * GameWorld.VISUAL_SCALE;

    private static final double BODY_LEN = 30 * GameWorld.VISUAL_SCALE;
    private static final double BODY_H = 5.2 * GameWorld.VISUAL_SCALE;

    private static final Color BAR_G = Color.rgb(120, 255, 175);
    private static final Color STROKE_G = Color.rgb(220, 255, 232, 0.78);
    private static final Color BAR_P = Color.rgb(210, 155, 255);
    private static final Color STROKE_P = Color.rgb(250, 228, 255, 0.78);

    private final Group beamRoot = new Group();
    private final Rectangle bolt = new Rectangle();
    private final Rotate orient = new Rotate(0, 0, 0);

    private double x;
    private double y;
    private double dx;
    private double dy;
    private boolean active;
    private double lastOrientDeg = Double.NaN;
    private double lastTranslateX = Double.NaN;
    private double lastTranslateY = Double.NaN;

    public Projectile() {
        bolt.setWidth(BODY_LEN);
        bolt.setHeight(BODY_H);
        bolt.setArcWidth(BODY_H);
        bolt.setArcHeight(BODY_H);
        bolt.setX(-BODY_LEN * 0.5);
        bolt.setY(-BODY_H * 0.5);
        bolt.setStrokeWidth(GameWorld.VISUAL_SCALE * 0.9);
        bolt.setMouseTransparent(true);
        bolt.setManaged(false);

        beamRoot.setMouseTransparent(true);
        beamRoot.setManaged(false);
        beamRoot.setCache(false);
        beamRoot.setCacheHint(CacheHint.SPEED);
        beamRoot.getChildren().add(bolt);
        beamRoot.getTransforms().setAll(orient);
        beamRoot.setLayoutX(0);
        beamRoot.setLayoutY(0);
        beamRoot.setVisible(false);
    }

    public void spawn(double startX, double startY, double dirX, double dirY, boolean purplePhase) {
        x = startX;
        y = startY;

        double lenSq = dirX * dirX + dirY * dirY;
        if (lenSq > 1e-10) {
            double invLen = 1.0 / Math.sqrt(lenSq);
            dx = dirX * invLen;
            dy = dirY * invLen;
        } else {
            dx = Math.cos(Math.toRadians(-90));
            dy = Math.sin(Math.toRadians(-90));
        }

        if (purplePhase) {
            bolt.setFill(BAR_P);
            bolt.setStroke(STROKE_P);
        } else {
            bolt.setFill(BAR_G);
            bolt.setStroke(STROKE_G);
        }

        active = true;
        beamRoot.setVisible(true);
        syncBody(true);
    }

    public void update(double dt) {
        if (!active) {
            return;
        }
        x += dx * SPEED * dt;
        y += dy * SPEED * dt;
        syncBody(false);
    }

    private void syncBody(boolean forceRotate) {
        if (x != lastTranslateX) {
            beamRoot.setTranslateX(x);
            lastTranslateX = x;
        }
        if (y != lastTranslateY) {
            beamRoot.setTranslateY(y);
            lastTranslateY = y;
        }
        double angleDeg = Math.toDegrees(Math.atan2(dy, dx));
        if (forceRotate || !Double.isFinite(lastOrientDeg) || Math.abs(angleDeg - lastOrientDeg) > 0.04) {
            orient.setAngle(angleDeg);
            lastOrientDeg = angleDeg;
        }
    }

    public void deactivate() {
        active = false;
        beamRoot.setVisible(false);
    }

    public boolean isActive() {
        return active;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public boolean hits(Alien alien) {
        double rdx = x - alien.getX();
        double rdy = y - alien.getY();
        double reach = HIT_RADIUS + alien.getHitRadius() + 3;
        return rdx * rdx + rdy * rdy < reach * reach;
    }

    public int damage() {
        return DAMAGE;
    }

    public boolean isFarFrom(double px, double py, double maxDistSq) {
        double ddx = x - px;
        double ddy = y - py;
        return ddx * ddx + ddy * ddy > maxDistSq;
    }

    public Group getBody() {
        return beamRoot;
    }
}

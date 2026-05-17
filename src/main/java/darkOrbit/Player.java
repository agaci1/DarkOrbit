package darkOrbit;

import javafx.geometry.Pos;
import javafx.scene.CacheHint;
import javafx.scene.Group;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.transform.Rotate;

import java.util.List;

public class Player {

    private static final double SHIP_SIZE_BASE = 92;
    static final double SHIP_SIZE = SHIP_SIZE_BASE * GameWorld.VISUAL_SCALE;
    /**
     * Player.PNG is taller below the hull (exhaust); shift art up so the gem sits on the world pivot.
     */
    private static final double HULL_ART_OFFSET_Y = -SHIP_SIZE * 0.17;
    /** Ship sprite forward from logical center toward nose (world units). */
    static final double NOSE_FORWARD_DIST = SHIP_SIZE * 0.42;

    private static final double MAX_SPEED = 650;
    private static final double ACCELERATION = 3600;
    private static final double DRAG = 10.0;
    private static final double TURN_SPEED = 14.0;

    /** World position (centre); never use layoutX/Y on a rotating Group. */
    private final Group shipNode;
    private final Group shipRot;
    private final Rotate hullYaw = new Rotate(0, 0, 0);
    private final StackPane hullCell;
    private final ImageView body;
    private final Pane abilityRings = new Pane();
    private final CooldownRing laserRing = new CooldownRing(-22);
    private final CooldownRing shockRing = new CooldownRing(10);

    private double x;
    private double y;
    private double velX;
    private double velY;
    private double facingAngle = -90;
    private double lastTranslateX = Double.NaN;
    private double lastTranslateY = Double.NaN;
    private double lastRotate = Double.NaN;

    public Player(double x, double y) {
        this.x = x;
        this.y = y;

        body = new ImageView(Assets.image("Player.PNG"));
        body.setFitWidth(SHIP_SIZE);
        body.setFitHeight(SHIP_SIZE);
        body.setPreserveRatio(true);
        body.setSmooth(false);
        body.setPickOnBounds(false);
        body.setCache(true);
        body.setCacheHint(CacheHint.SPEED);

        StackPane hullCell = new StackPane(body);
        this.hullCell = hullCell;
        hullCell.setPrefSize(SHIP_SIZE, SHIP_SIZE);
        hullCell.setMaxSize(SHIP_SIZE, SHIP_SIZE);
        hullCell.setPickOnBounds(false);
        hullCell.setManaged(false);
        StackPane.setAlignment(body, Pos.CENTER);
        hullCell.setTranslateX(-SHIP_SIZE / 2);
        hullCell.setTranslateY(-SHIP_SIZE / 2 + HULL_ART_OFFSET_Y);

        abilityRings.getChildren().addAll(laserRing, shockRing);
        abilityRings.setMouseTransparent(true);
        abilityRings.setPickOnBounds(false);
        abilityRings.setManaged(false);
        abilityRings.setTranslateX(-SHIP_SIZE / 2);
        abilityRings.setTranslateY(-SHIP_SIZE / 2 + HULL_ART_OFFSET_Y + SHIP_SIZE * 0.26);

        shipRot = new Group(hullCell, abilityRings);
        shipRot.setManaged(false);
        shipRot.setMouseTransparent(false);
        hullYaw.setAxis(Rotate.Z_AXIS);
        hullYaw.setPivotX(0);
        hullYaw.setPivotY(0);
        shipRot.getTransforms().setAll(hullYaw);

        shipNode = new Group(shipRot);
        shipNode.setManaged(false);
        shipNode.setLayoutX(0);
        shipNode.setLayoutY(0);

        applyTransform();
    }

    /**
     * When {@code faceTowardAim} is true (primary mouse held or laser active), hull tracks {@code aimAngleDeg}.
     * Otherwise, moving fast aligns the hull to velocity for a “flight” feel.
     */
    public void update(InputHandler input, double aimAngleDeg, boolean faceTowardAim,
                       List<Planet> planets, double dt, double[] scratch) {
        double inputX = 0;
        double inputY = 0;
        if (input.isUp()) inputY -= 1;
        if (input.isDown()) inputY += 1;
        if (input.isLeft()) inputX -= 1;
        if (input.isRight()) inputX += 1;

        double targetVx = 0;
        double targetVy = 0;
        if (inputX != 0 || inputY != 0) {
            double len = Math.sqrt(inputX * inputX + inputY * inputY);
            targetVx = (inputX / len) * MAX_SPEED;
            targetVy = (inputY / len) * MAX_SPEED;
        }

        double blend = Math.min(1.0, ACCELERATION * dt);
        velX += (targetVx - velX) * blend;
        velY += (targetVy - velY) * blend;

        if (inputX == 0 && inputY == 0) {
            double damp = Math.max(0, 1.0 - DRAG * dt);
            velX *= damp;
            velY *= damp;
        }

        x += velX * dt;
        y += velY * dt;

        double speedSq = velX * velX + velY * velY;
        if (faceTowardAim) {
            facingAngle = lerpAngle(facingAngle, aimAngleDeg, Math.min(1.0, TURN_SPEED * dt));
        } else if (speedSq > 120) {
            double moveAngle = Math.toDegrees(Math.atan2(velY, velX));
            facingAngle = lerpAngle(facingAngle, moveAngle, Math.min(1.0, TURN_SPEED * dt));
        } else {
            facingAngle = lerpAngle(facingAngle, aimAngleDeg, Math.min(1.0, TURN_SPEED * dt));
        }

        keepInsideWorld();
        resolvePlanetCollisions(planets, scratch);
        applyTransform();
    }

    private static double lerpAngle(double from, double to, double t) {
        double diff = to - from;
        while (diff > 180) diff -= 360;
        while (diff < -180) diff += 360;
        return from + diff * t;
    }

    private void resolvePlanetCollisions(List<Planet> planets, double[] scratch) {
        scratch[0] = x;
        scratch[1] = y;
        PlanetCollision.resolve(scratch, hitRadius(), planets);
        x = scratch[0];
        y = scratch[1];

        double speedSq = velX * velX + velY * velY;
        if (speedSq > 400 && PlanetCollision.touchesAny(x, y, hitRadius(), planets)) {
            velX *= 0.25;
            velY *= 0.25;
        }
        keepInsideWorld();
    }

    private void keepInsideWorld() {
        double margin = SHIP_SIZE / 2;
        x = Math.max(margin, Math.min(GameWorld.WIDTH - margin, x));
        y = Math.max(margin, Math.min(GameWorld.HEIGHT - margin, y));
    }

    private void applyTransform() {
        if (x != lastTranslateX) {
            shipNode.setTranslateX(x);
            lastTranslateX = x;
        }
        if (y != lastTranslateY) {
            shipNode.setTranslateY(y);
            lastTranslateY = y;
        }
        double yaw = facingAngle + 90;
        if (yaw != lastRotate) {
            hullYaw.setAngle(yaw);
            lastRotate = yaw;
        }
    }

    public double hullYawDeg() {
        return facingAngle + 90;
    }

    public double noseX() {
        double rad = Math.toRadians(facingAngle);
        return x + Math.cos(rad) * NOSE_FORWARD_DIST;
    }

    public double noseY() {
        double rad = Math.toRadians(facingAngle);
        return y + Math.sin(rad) * NOSE_FORWARD_DIST;
    }

    public double getFacingAngleDeg() {
        return facingAngle;
    }

    public double hitRadius() {
        return SHIP_SIZE * 0.38;
    }

    public Group getShipNode() {
        return shipNode;
    }

    public void attachShockEffect(javafx.scene.Node effect) {
        effect.setMouseTransparent(true);
        effect.setManaged(false);
        shipRot.getChildren().add(0, effect);
    }

    /** Laser uses {@code facingAngle}; hull uses {@code facingAngle + 90} — mount on {@link #shipNode}. */
    public void attachLaserEffect(javafx.scene.Node effect) {
        effect.setMouseTransparent(true);
        effect.setManaged(false);
        shipNode.getChildren().add(effect);
        effect.toFront();
    }

    public CooldownRing getLaserRing() {
        return laserRing;
    }

    public CooldownRing getShockRing() {
        return shockRing;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }
}

package darkOrbit;

import javafx.scene.image.ImageView;
import javafx.scene.CacheHint;

import java.util.List;

public class Alien {

    private final ImageView body;
    private final AlienType type;
    private int hp;

    private double x;
    private double y;
    private double speed;
    private final double hitRadius;
    private final double halfW;
    private final double halfH;

    private double orbitAngle;
    private final double orbitSpeed;
    private double time;
    private long lastContactDamageMs;
    /** Accumulates {@code dt} when chase AI is throttled (far from player). */
    private double aiCarryDt;
    private int lastDrawXi = Integer.MIN_VALUE;
    private int lastDrawYi = Integer.MIN_VALUE;
    private boolean culledVisible = true;
    private int scoutBlink;
    private double spinAngle;
    private double lastPaintedSpinDeg = Double.NaN;

    public Alien(double x, double y, AlienType type) {
        this.x = x;
        this.y = y;
        this.type = type;
        this.hp = type.maxHp();
        this.time = Math.random() * 100;

        body = new ImageView(Assets.image(type.imageFile()));
        double size = type.displaySize();
        body.setFitWidth(size);
        body.setFitHeight(size);
        body.setPreserveRatio(true);
        body.setSmooth(false);
        body.setPickOnBounds(false);
        body.setManaged(false);

        halfW = size / 2;
        halfH = size / 2;
        hitRadius = size * 0.45;

        if (type != AlienType.SPINNER) {
            body.setCache(true);
            body.setCacheHint(CacheHint.SPEED);
        }

        setupMovement();
        orbitAngle = Math.random() * Math.PI * 2;
        orbitSpeed = 0.010 + Math.random() * 0.018;
        if (type == AlienType.SCOUT) {
            scoutBlink = 0;
            body.setOpacity(1.0);
        }
        updateView();
    }

    private void setupMovement() {
        switch (type) {
            case SCOUT -> speed = 4.45 + Math.random() * 1.45;
            case TANK -> speed = 1.48 + Math.random() * 0.72;
            case SPINNER -> speed = 3.25 + Math.random() * 1.25;
            case ZIGZAG -> speed = 3.95 + Math.random() * 1.45;
            case PULSER -> speed = 2.55 + Math.random() * 1.1;
            default -> speed = 2.45;
        }
    }

    /**
     * Chase the player and try to touch the hull. Small sideways wobble fades out near the ship
     * so contacts land reliably instead of circling at range.
     */
    public void updateToward(double playerX, double playerY, List<Planet> planets, double[] scratch, double dt) {
        double step = dt * 60.0;
        time += 0.08 * step;
        orbitAngle += orbitSpeed * step;

        double rx = playerX - x;
        double ry = playerY - y;
        double distSq = rx * rx + ry * ry;
        double dist = distSq < 1e-12 ? 1e-4 : Math.sqrt(distSq);
        if (dist < 1e-4) {
            dist = 1e-4;
        }
        double dirX = rx / dist;
        double dirY = ry / dist;
        double perpX = -dirY;
        double perpY = dirX;

        // 1 when far → strafe flavor; →0 near ship → committed ram
        double closeFactor = Math.min(1.0, dist / 360.0);
        closeFactor = closeFactor * closeFactor;

        double wobbleAmp = switch (type) {
            case ZIGZAG -> 2.9;
            case PULSER -> 1.4 + Math.sin(time * 3.0) * 0.9;
            case SPINNER -> 1.1 + 0.4 * Math.sin(orbitAngle * 2);
            case SCOUT -> 0.5;
            case TANK -> 0.35;
            default -> 0;
        };
        double wobbleFreq = switch (type) {
            case ZIGZAG -> 5.2;
            case PULSER -> 3.8;
            default -> 3.6;
        };
        double wobble = Math.sin(time * wobbleFreq + orbitAngle) * wobbleAmp * closeFactor;

        x += dirX * speed * step + perpX * wobble * step;
        y += dirY * speed * step + perpY * wobble * step;

        if (type == AlienType.SPINNER) {
            spinAngle += 360.0 * dt * 1.15;
            if (spinAngle >= 360) {
                spinAngle -= 360;
            }
            double delta = Math.abs(spinAngle - lastPaintedSpinDeg);
            if (delta > 180) {
                delta = 360 - delta;
            }
            if (!Double.isFinite(lastPaintedSpinDeg) || delta >= 9.0) {
                body.setRotate(spinAngle);
                lastPaintedSpinDeg = spinAngle;
            }
        }

        clampToWorld();

        double wobbleStepMag = Math.abs(wobble) * step;
        double maxTravel = speed * step + wobbleStepMag + 20;
        scratch[0] = x;
        scratch[1] = y;
        if (!PlanetCollision.isFullySeparatedFromPlanets(x, y, hitRadius, maxTravel, planets, 8)) {
            PlanetCollision.resolveAdaptive(scratch, hitRadius, planets);
            x = scratch[0];
            y = scratch[1];
            clampToWorld();
        }
    }

    private void clampToWorld() {
        double margin = hitRadius + 28;
        x = Math.max(margin, Math.min(GameWorld.WIDTH - margin, x));
        y = Math.max(margin, Math.min(GameWorld.HEIGHT - margin, y));
    }

    public void setCulledVisible(boolean visible) {
        if (culledVisible != visible) {
            culledVisible = visible;
            body.setVisible(visible);
            if (!visible) {
                aiCarryDt = 0;
            }
        }
    }

    public void stashAiDt(double dt) {
        aiCarryDt += dt;
    }

    /** Pull accumulated {@code dt} before a movement step; resets the bank. */
    public double takeAiCarry() {
        double v = aiCarryDt;
        aiCarryDt = 0;
        return v;
    }

    public void syncView(int gameplayFrame) {
        if (type == AlienType.SCOUT && (gameplayFrame & 3) == 0) {
            int blink = ((int) (time * 2)) % 2;
            if (blink != scoutBlink) {
                scoutBlink = blink;
                body.setOpacity(blink == 0 ? 1.0 : 0.35);
            }
        }
        updateView();
    }

    private void updateView() {
        int tx = (int) Math.floor(x - halfW + 0.5);
        int ty = (int) Math.floor(y - halfH + 0.5);
        if (tx != lastDrawXi || ty != lastDrawYi) {
            body.setTranslateX(tx);
            body.setTranslateY(ty);
            lastDrawXi = tx;
            lastDrawYi = ty;
        }
    }

    public int applyDamage(int amount) {
        hp -= amount;
        if (hp <= 0) {
            hp = 0;
            return 0;
        }
        return hp;
    }

    public boolean isDead() {
        return hp <= 0;
    }

    public boolean tryContactDamage(double playerX, double playerY, double playerRadius, ParallelEngine engine,
            long nowMs) {
        double dx = x - playerX;
        double dy = y - playerY;
        double reach = hitRadius + playerRadius;
        if (dx * dx + dy * dy >= reach * reach) {
            return false;
        }
        if (nowMs - lastContactDamageMs < 450) {
            return false;
        }
        lastContactDamageMs = nowMs;
        return engine.playerHp().addAndGet(-type.contactDamage()) <= 0;
    }

    public boolean intersects(double px, double py, double radius) {
        double dx = x - px;
        double dy = y - py;
        double reach = hitRadius + radius;
        return dx * dx + dy * dy < reach * reach;
    }

    public boolean inBeam(double originX, double originY, double dirX, double dirY, double beamWidth) {
        double vx = x - originX;
        double vy = y - originY;
        double along = vx * dirX + vy * dirY;
        if (along < 0) {
            return false;
        }
        double perpX = vx - dirX * along;
        double perpY = vy - dirY * along;
        return perpX * perpX + perpY * perpY < (hitRadius + beamWidth) * (hitRadius + beamWidth);
    }

    public ImageView getBody() {
        return body;
    }

    public AlienType getType() {
        return type;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getHitRadius() {
        return hitRadius;
    }
}

package darkOrbit;

public enum AlienType {
    SCOUT("ScoutAlien.PNG", 150, 100, Math.round(102 * GameWorld.VISUAL_SCALE)),
    PULSER("PulserAlien.PNG", 600, 40, Math.round(142 * GameWorld.VISUAL_SCALE)),
    TANK("TankAlien.PNG", 1500, 60, Math.round(202 * GameWorld.VISUAL_SCALE)),
    ZIGZAG("ZigZagAlien.PNG", 600, 50, Math.round(132 * GameWorld.VISUAL_SCALE)),
    SPINNER("SpinnerAlien.PNG", 900, 40, Math.round(154 * GameWorld.VISUAL_SCALE));

    private final String imageFile;
    private final int maxHp;
    private final int contactDamage;
    private final double displaySize;

    AlienType(String imageFile, int maxHp, int contactDamage, double displaySize) {
        this.imageFile = imageFile;
        this.maxHp = maxHp;
        this.contactDamage = contactDamage;
        this.displaySize = displaySize;
    }

    public String imageFile() {
        return imageFile;
    }

    public int maxHp() {
        return maxHp;
    }

    public int contactDamage() {
        return contactDamage;
    }

    public double displaySize() {
        return displaySize;
    }
}

package darkOrbit;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Thread-safe score/HP and game flags (alien AI runs on the JavaFX thread for smooth rendering). */
public class ParallelEngine {

    private final AtomicInteger score = new AtomicInteger(0);
    private final AtomicInteger playerHp = new AtomicInteger(3000);
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean paused;

    public AtomicInteger score() {
        return score;
    }

    public AtomicInteger playerHp() {
        return playerHp;
    }

    public AtomicBoolean running() {
        return running;
    }

    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public void resetForNewGame() {
        score.set(0);
        playerHp.set(3000);
        paused = false;
        running.set(true);
    }

    public void shutdown() {
        running.set(false);
    }
}

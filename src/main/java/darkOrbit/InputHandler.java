package darkOrbit;

import javafx.scene.input.KeyCode;

import java.util.HashSet;
import java.util.Set;

public class InputHandler {

    private final Set<KeyCode> keys = new HashSet<>();

    public void pressKey(KeyCode key) {
        keys.add(key);
    }

    public void releaseKey(KeyCode key) {
        keys.remove(key);
    }

    public boolean isPressed(KeyCode key) {
        return keys.contains(key);
    }

    public boolean isUp() {
        return keys.contains(KeyCode.W);
    }

    public boolean isDown() {
        return keys.contains(KeyCode.S);
    }

    public boolean isLeft() {
        return keys.contains(KeyCode.A);
    }

    public boolean isRight() {
        return keys.contains(KeyCode.D);
    }

    public boolean laserPressed() {
        return keys.contains(KeyCode.E);
    }

    public boolean shockwavePressed() {
        return keys.contains(KeyCode.R);
    }

    /** Consume one-shot ability keys so they fire once per tap. */
    public boolean consumeLaser() {
        return keys.remove(KeyCode.E);
    }

    public boolean consumeShockwave() {
        return keys.remove(KeyCode.R);
    }

    public void releaseAll() {
        keys.clear();
    }
}

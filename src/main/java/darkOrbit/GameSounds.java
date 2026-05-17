package darkOrbit;

import javafx.scene.media.AudioClip;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.util.Duration;

import java.net.URL;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * UI clicks and session music (looping gameplay, loss on death).
 */
public final class GameSounds {

    public static final String BUTTON_CLICK = "buttonclick.mp3";
    public static final String GAMEPLAY_LOOP = "gamingsound.mp3";
    public static final String LOSING = "loosingSound.mp3";

    /**
     * Trims trailing encoder padding so manual seek-loops overlap less silence.
     * Override with {@code -Ddarkorbit.gameplay.trimEndMs=120}.
     */
    private static final String PROP_TRIM_END = "darkorbit.gameplay.trimEndMs";

    /**
     * Skip leading silence / priming (ms). Override with {@code -Ddarkorbit.gameplay.trimStartMs=45}.
     */
    private static final String PROP_TRIM_START = "darkorbit.gameplay.trimStartMs";

    private static final long BUTTON_DEBOUNCE_MS = 72;

    private static AudioClip buttonClip;
    private static AudioClip losingClip;
    private static MediaPlayer gameplayPlayer;
    private static long gameplayGeneration;
    private static long lastButtonSoundNanos;

    private GameSounds() {
    }

    private static long readTrimMs(String prop, long defaultMs) {
        try {
            String v = System.getProperty(prop);
            if (v == null || v.isBlank()) {
                return defaultMs;
            }
            return Long.parseLong(v.trim());
        } catch (NumberFormatException e) {
            return defaultMs;
        }
    }

    /** Warm caches after JavaFX is up; safe if files are missing. Call before gameplay UI mounts. */
    public static void tryPreload() {
        ensureButtonClip();
        ensureLosingClip();
        Assets.media(GAMEPLAY_LOOP);
    }

    private static String resolveUri(String fileName) {
        URL url = GameSounds.class.getResource("/assets/" + fileName);
        if (url == null) {
            url = GameSounds.class.getResource("/" + fileName);
        }
        if (url != null) {
            return url.toExternalForm();
        }
        return Path.of(System.getProperty("user.dir"), "Public", fileName).toUri().toString();
    }

    private static void ensureButtonClip() {
        if (buttonClip != null) {
            return;
        }
        try {
            buttonClip = new AudioClip(resolveUri(BUTTON_CLICK));
        } catch (Throwable ignored) {
        }
    }

    private static void ensureLosingClip() {
        if (losingClip != null) {
            return;
        }
        try {
            losingClip = new AudioClip(resolveUri(LOSING));
        } catch (Throwable ignored) {
        }
    }

    public static void playButtonClick() {
        ensureButtonClip();
        if (buttonClip == null) {
            return;
        }
        long now = System.nanoTime();
        synchronized (GameSounds.class) {
            if (lastButtonSoundNanos != 0
                    && TimeUnit.NANOSECONDS.toMillis(now - lastButtonSoundNanos) < BUTTON_DEBOUNCE_MS) {
                return;
            }
            lastButtonSoundNanos = now;
        }
        try {
            buttonClip.stop();
            buttonClip.play();
        } catch (Throwable ignored) {
        }
    }

    public static void playLosingSound() {
        ensureLosingClip();
        if (losingClip == null) {
            return;
        }
        try {
            losingClip.stop();
            losingClip.play();
        } catch (Throwable ignored) {
        }
    }

    public static void startGameplayMusicFresh() {
        stopGameplayMusicInternal();
        Media m = Assets.media(GAMEPLAY_LOOP);
        if (m == null) {
            return;
        }
        try {
            final long gen = gameplayGeneration;
            gameplayPlayer = new MediaPlayer(m);
            final long trimEndMs = readTrimMs(PROP_TRIM_END, 165);
            final long trimStartMs = readTrimMs(PROP_TRIM_START, 0);

            gameplayPlayer.setOnReady(() -> {
                if (gen != gameplayGeneration || gameplayPlayer == null) {
                    return;
                }
                MediaPlayer gp = gameplayPlayer;
                Duration total = gp.getTotalDuration();
                if (total == null || total.isUnknown()) {
                    gp.setCycleCount(MediaPlayer.INDEFINITE);
                    gp.setOnEndOfMedia(null);
                    gp.seek(Duration.ZERO);
                    gp.play();
                    return;
                }
                double totalMs = total.toMillis();
                if (!Double.isFinite(totalMs) || totalMs <= 0) {
                    gp.setCycleCount(MediaPlayer.INDEFINITE);
                    gp.setOnEndOfMedia(null);
                    gp.seek(Duration.ZERO);
                    gp.play();
                    return;
                }

                Duration start = Duration.millis(Math.max(0, trimStartMs));
                long endMs = Math.max(0L, Math.round(totalMs - Math.max(0, trimEndMs)));
                if (endMs <= start.toMillis() + 300) {
                    gp.setCycleCount(MediaPlayer.INDEFINITE);
                    gp.setOnEndOfMedia(null);
                    gp.seek(Duration.ZERO);
                    gp.play();
                    return;
                }
                Duration loopEnd = Duration.millis(endMs);

                gp.setStartTime(start);
                gp.setStopTime(loopEnd);
                gp.setCycleCount(1);
                gp.setOnEndOfMedia(() -> {
                    if (gen != gameplayGeneration || gameplayPlayer != gp) {
                        return;
                    }
                    try {
                        gp.seek(start);
                        gp.play();
                    } catch (Throwable ignored) {
                    }
                });
                gp.seek(start);
                gp.play();
            });
        } catch (Throwable ignored) {
            gameplayPlayer = null;
        }
    }

    public static void pauseGameplayMusic() {
        if (gameplayPlayer != null) {
            try {
                gameplayPlayer.pause();
            } catch (Throwable ignored) {
            }
        }
    }

    public static void resumeGameplayMusic() {
        if (gameplayPlayer != null) {
            try {
                gameplayPlayer.play();
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Stops looping BGM without disposing the singleton used by HUD (safe when leaving menus).
     */
    public static void stopGameplayMusic() {
        stopGameplayMusicInternal();
    }

    private static void stopGameplayMusicInternal() {
        gameplayGeneration++;
        if (gameplayPlayer != null) {
            try {
                gameplayPlayer.setOnEndOfMedia(null);
                gameplayPlayer.stop();
                gameplayPlayer.dispose();
            } catch (Throwable ignored) {
            }
            gameplayPlayer = null;
        }
    }
}

package darkOrbit;

import javafx.scene.image.Image;
import javafx.scene.media.Media;

import java.net.URL;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public final class Assets {

    /** H.264 MP4 — JavaFX Media does not play most .mov codecs on macOS. */
    public static final String LASER_VIDEO = "LaserBeam.mp4";
    /** Primary shockwave clip (game falls back through {@link #mediaFirst} if missing). */
    public static final String SHOCK_VIDEO = "Shockwave.mp4";

    private static final Map<String, Image> IMAGE_CACHE = new HashMap<>();
    private static final Map<String, Media> MEDIA_CACHE = new HashMap<>();
    private static final java.util.Set<String> MEDIA_FAILED = new java.util.HashSet<>();

    private Assets() {
    }

    public static Image image(String fileName) {
        return IMAGE_CACHE.computeIfAbsent(fileName, Assets::loadImage);
    }

    /** Returns null if video cannot load (e.g. missing JVM --add-opens). */
    public static Media media(String fileName) {
        if (MEDIA_FAILED.contains(fileName)) {
            return null;
        }
        Media cached = MEDIA_CACHE.get(fileName);
        if (cached != null) {
            return cached;
        }
        try {
            Media loaded = loadMedia(fileName);
            MEDIA_CACHE.put(fileName, loaded);
            return loaded;
        } catch (Throwable t) {
            MEDIA_FAILED.add(fileName);
            System.err.println("Cannot load media " + fileName + ": " + t.getMessage());
            return null;
        }
    }

    /** Preload images (safe on all run configurations). */
    public static void preloadImages() {
        for (AlienType type : AlienType.values()) {
            image(type.imageFile());
        }
        image("Player.PNG");
        for (int i = 1; i <= 9; i++) {
            image("Planet" + i + ".PNG");
        }
        image("StartWindow.jpg");
        image("EndVideo.PNG");
        try {
            image("howToPlayWindow.PNG");
        } catch (Exception ignored) {
        }
        try {
            image("PauseWindow.png");
        } catch (Exception ignored) {
        }
    }

    /** Preload videos after JavaFX is up; requires JVM --add-opens (see pom / run config). */
    public static void tryPreloadMedia() {
        mediaFirst(SHOCK_VIDEO, "shockwave2.MP4", "shockwave.mp4", "Shockwave.mov");
    }

    public static boolean isMediaDisabled() {
        return MEDIA_FAILED.contains(LASER_VIDEO);
    }

    /** Tries preferred file, then optional fallbacks (e.g. legacy .mov). */
    public static Media mediaFirst(String preferred, String... fallbacks) {
        Media m = media(preferred);
        if (m != null) {
            return m;
        }
        for (String alt : fallbacks) {
            m = media(alt);
            if (m != null) {
                return m;
            }
        }
        return null;
    }

    private static Image loadImage(String fileName) {
        URL url = resolveUrl(fileName);
        String uri = url != null
                ? url.toExternalForm()
                : Path.of(System.getProperty("user.dir"), "Public", fileName).toUri().toString();
        Image img = new Image(uri, false);
        if (img.isError()) {
            throw new IllegalStateException("Failed to load image: " + fileName);
        }
        return img;
    }

    private static Media loadMedia(String fileName) {
        URL url = resolveUrl(fileName);
        String uri = url != null
                ? url.toExternalForm()
                : Path.of(System.getProperty("user.dir"), "Public", fileName).toUri().toString();
        return new Media(uri);
    }

    private static URL resolveUrl(String fileName) {
        URL url = Assets.class.getResource("/assets/" + fileName);
        if (url == null) {
            url = Assets.class.getResource("/" + fileName);
        }
        return url;
    }
}

package darkOrbit;

import javafx.animation.AnimationTimer;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.input.KeyCode;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Circle;
import javafx.scene.layout.StackPane;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.SnapshotParameters;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Rotate;
import javafx.scene.transform.Scale;
import javafx.scene.text.Text;
import javafx.util.Duration;
import javafx.scene.CacheHint;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class GamePane extends StackPane {

    private static final double VIEW_W = 1000;
    private static final double VIEW_H = 700;

    /**
     * Cap UI scale so 4k fullscreen does not upscale the logical view past ~HD worth of magnification;
     * keeps frame cost down (small margins on huge monitors fill with scene background colour).
     */
    private static final double MAX_UI_STAGE_SCALE = 1.82;

    private static final int MAX_ALIENS = 22;
    /**
     * Must cover sustained hold-fire: lifetime ≈ despawnDistance / boltSpeed — pool too small causes
     * silent "dry fire" gaps and burst recovery (felt as stutter).
     */
    private static final int MAX_PROJECTILES = 26;
    /** Lower shots/sec than before; cadence is driven by {@link #primaryFireAccumSec} for even spacing. */
    private static final double SHOOT_INTERVAL_SEC = 0.148;
    private static final double PROJECTILE_DESPAWN_DIST_SQ = 5_200_000;
    private static final double LASER_COOLDOWN_SEC = 10;
    private static final double LASER_ACTIVE_SEC = 5;
    private static final double LASER_DPS = 1000;
    private static final double SHOCK_COOLDOWN_SEC = 12;
    private static final double SHOCK_ACTIVE_SEC = 4;
    private static final double SHOCK_RADIUS = 280 * GameWorld.VISUAL_SCALE * 0.9;
    private static final int SHOCK_DAMAGE_PER_HIT = 500;
    /** Visible shock ring radius (world units); ship sits at the circle centre. */
    private static final double SHOCK_CLIP_R = 126 * GameWorld.VISUAL_SCALE * 0.92;
    /** Typical alien hull radius used only for placement safety vs planets / overlap. */
    private static final double ALIEN_PLACEHOLDER_R = 58;
    private static final double LASER_BEAM_W = 640 * GameWorld.VISUAL_SCALE * 0.95;
    private static final double LASER_BEAM_H = 56 * GameWorld.VISUAL_SCALE * 0.95;
    private static final double LASER_NOSE_OFFSET = Player.NOSE_FORWARD_DIST;
    /** Target smoother frame pacing (~60 Hz). */
    private static final double MAX_FRAME_SEC = 1.0 / 60.0;
    private static final double MIN_FRAME_SEC = 1.0 / 1000.0;
    private static final double CAMERA_SMOOTH_RATE = 34.0;
    /** Game view zoom inside the clipped viewport (wheel + resets each run). */
    private static final double WORLD_TO_SCREEN_ZOOM_MIN = 0.62;
    private static final double WORLD_TO_SCREEN_ZOOM_MAX = 2.05;
    private static final double LASER_BEAM_HALF_WIDTH_WORLD = 32 * GameWorld.VISUAL_SCALE;
    /** Max beam reach for damage broad-phase (world units). */
    private static final double LASER_BEAM_LENGTH_WORLD = LASER_BEAM_W * 1.05;
    private static final double LASER_BEAM_LENGTH_SQ = LASER_BEAM_LENGTH_WORLD * LASER_BEAM_LENGTH_WORLD;
    /**
     * Uniform grid for projectile broad-phase (cell must exceed bolt–alien reach per frame).
     */
    private static final double PROJ_CELL = 448;
    private static final int PROJ_NX = 11;
    private static final int PROJ_NY = 8;
    /** Aliens farther than this (world units) can run AI at half rate with accumulated {@code dt}. */
    private static final double ALIEN_AI_THROTTLE_DIST_SQ = 520 * 520;
    /** Star texture max side in px — never allocate a megapixel-perfect world-sized image. */
    private static final double STARFIELD_BITMAP_MAX_SIDE = 960;

    @SuppressWarnings("unchecked")
    private ArrayList<Projectile>[] projBuckets;

    private final Pane viewport = new Pane();
    private Pane worldLayer;
    private final Group cameraRoot = new Group();
    private final Group staticWorld = new Group();
    private final Pane dynamicWorld = new Pane();
    private final Pane hudPane = new Pane();
    private final Pane overlayPane = new Pane();

    /** Fixed logical coordinate stack; stretched to fill the scene (fullscreen uses whole monitor). */
    private final StackPane gameplayLayer = new StackPane();

    /** Stretches gameplayLayer to scene width × height independently (fills without side bars). */
    private final Scale uiStageFit = new Scale(1.0, 1.0, VIEW_W * 0.5, VIEW_H * 0.5);
    /** Reused world zoom transform (avoid allocating Scale on scroll / HUD tick). */
    private final Scale worldZoomScale = new Scale(1.0, 1.0, VIEW_W * 0.5, VIEW_H * 0.5);

    /** One scene→world sample per gameplay frame (fewer allocations + transforms). */
    private double aimWorldX;
    private double aimWorldY;
    /** Unit firing vector from nose; reused on shoot. */
    private final double[] fireDirScratch = new double[2];

    private final ParallelEngine engine = new ParallelEngine();
    private final InputHandler inputHandler = new InputHandler();
    private Player player;

    private final List<Alien> aliens = new ArrayList<>();
    private final List<Planet> planets = new ArrayList<>();
    private final List<Projectile> projectiles = new ArrayList<>();
    private final Pane projectileLayer = new Pane();
    private final Pane shockFxLayer = new Pane();
    private final Pane laserFxLayer = new Pane();
    private final Pane alienLayer = new Pane();

    private GameState state = GameState.MENU;
    private AnimationTimer gameTimer;

    private boolean mousePressed;
    private double mouseX = VIEW_W / 2;
    private double mouseY = VIEW_H / 2;
    /** Accumulates time while holding primary; spawns at fixed intervals (smooth even if frame dt wobbles). */
    private double primaryFireAccumSec;
    /** Alternates primary-fire bolt colors (green ↔ purple). */
    private int primaryShotSeq;

    private double laserCooldownRemaining;
    private double shockCooldownRemaining;
    private double laserActiveRemaining;
    private Group laserFxMount;
    private Group shockFxMount;

    private MediaView shockView;
    private double shockActiveRemaining;
    private final Set<Alien> shockHitThisWave = new HashSet<>();

    private long lastFrameNanos;
    /** Monotonic per gameplay tick (throttles alien visual micro-updates). */
    private int gameplayFrame;
    /** One sample per tick for alien contact damage (avoids per-alien clock calls). */
    private long gameplayContactMs;
    private Text scoreText;
    private Text hpText;
    private int lastDisplayedScore = -1;
    private int lastDisplayedHp = -1;

    private final double[] collisionScratch = new double[2];

    private MediaPlayer shockPlayer;
    private boolean shockMediaReady;

    private Rotate laserMountRotate;
    private double lastLaserYaw = Double.NaN;
    private double lastLaserLayX = Double.NaN;
    private double lastLaserLayY = Double.NaN;
    private double lastShockLayX = Double.NaN;
    private double lastShockLayY = Double.NaN;
    private double cameraX = Double.NaN;
    private double cameraY = Double.NaN;

    private double mouseSceneX = VIEW_W / 2;
    private double mouseSceneY = VIEW_H / 2;
    private double lastAimMouseSceneX = Double.NaN;
    private double lastAimMouseSceneY = Double.NaN;
    private double lastAimCameraX = Double.NaN;
    private double lastAimCameraY = Double.NaN;
    private double lastAimZoom = Double.NaN;

    /** Target window for fullscreen toggle (wired from Main). */
    private Stage hostStage;

    /** Zoom scaling for the clipped world pane (inverse of pinch feel). */
    private double cameraZoom = 1.0;

    /** HUD fullscreen toggle (label switches with fullscreen state). */
    private Button fullscreenButton;

    /** Coalesce scene resize callbacks (fullscreen transitions fire many bounds updates). */
    private boolean uiFitScheduled;
    private Scene boundsScene;

    /** After pause → Continue, resume loop instead of restarting from the beginning. */
    private boolean resumeGameplayMusicNextEnter;

    public void setHostStage(Stage stage) {
        this.hostStage = stage;
        if (stage != null) {
            stage.fullScreenProperty().addListener((o, a, b) -> Platform.runLater(() -> {
                updateFullscreenButtonText();
                scheduleUiStageFit();
            }));
            Platform.runLater(() -> {
                updateFullscreenButtonText();
                scheduleUiStageFit();
            });
        }
    }

    public GamePane() {
        setStyle("-fx-background-color: #050510;");
        setFocusTraversable(true);

        gameplayLayer.setPrefSize(VIEW_W, VIEW_H);
        gameplayLayer.setMinSize(VIEW_W, VIEW_H);
        gameplayLayer.setMaxSize(VIEW_W, VIEW_H);
        gameplayLayer.getTransforms().setAll(uiStageFit);

        viewport.setPrefSize(VIEW_W, VIEW_H);
        viewport.setMinSize(VIEW_W, VIEW_H);
        viewport.setMaxSize(VIEW_W, VIEW_H);
        viewport.setClip(new Rectangle(VIEW_W, VIEW_H));

        dynamicWorld.setPickOnBounds(false);
        projectileLayer.setMouseTransparent(true);
        shockFxLayer.setMouseTransparent(true);
        shockFxLayer.setPickOnBounds(false);
        laserFxLayer.setMouseTransparent(true);
        laserFxLayer.setPickOnBounds(false);
        alienLayer.setPickOnBounds(false);
        alienLayer.setMouseTransparent(true);

        staticWorld.setCache(true);
        staticWorld.setCacheHint(CacheHint.SPEED);
        dynamicWorld.setCache(false);

        cameraRoot.getChildren().addAll(staticWorld, dynamicWorld);

        worldLayer = new Pane(cameraRoot);
        worldLayer.setPickOnBounds(false);
        worldLayer.setPrefSize(VIEW_W, VIEW_H);
        worldLayer.setMinSize(VIEW_W, VIEW_H);
        worldLayer.setMaxSize(VIEW_W, VIEW_H);

        viewport.getChildren().setAll(worldLayer);
        worldLayer.getTransforms().setAll(worldZoomScale);
        applyWorldLayerZoom();

        overlayPane.setMouseTransparent(true);
        overlayPane.setPickOnBounds(false);

        hudPane.setPickOnBounds(false);

        gameplayLayer.getChildren().addAll(viewport, hudPane, overlayPane);
        getChildren().setAll(gameplayLayer);
        StackPane.setAlignment(gameplayLayer, Pos.CENTER);

        setupMouseInput();
        showStartMenu();
    }

    public void bindInput(Scene scene) {
        prefWidthProperty().bind(scene.widthProperty());
        prefHeightProperty().bind(scene.heightProperty());
        maxWidthProperty().bind(scene.widthProperty());
        maxHeightProperty().bind(scene.heightProperty());
        boundsScene = scene;
        javafx.beans.value.ChangeListener<Number> onFit = (obs, prev, cur) -> scheduleUiStageFit();
        scene.widthProperty().addListener(onFit);
        scene.heightProperty().addListener(onFit);
        Platform.runLater(() -> updateUiStageFit(scene.getWidth(), scene.getHeight()));

        scene.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.F11) {
                toggleFullscreen();
                return;
            }
            if (e.getCode() == KeyCode.ESCAPE && state == GameState.PLAYING) {
                pauseGame();
                return;
            }
            if (e.getCode() == KeyCode.P && state == GameState.PLAYING) {
                pauseGame();
                return;
            }
            inputHandler.pressKey(e.getCode());
        });
        scene.setOnKeyReleased(e -> inputHandler.releaseKey(e.getCode()));

        scene.setOnMousePressed(e -> {
            mouseSceneX = e.getSceneX();
            mouseSceneY = e.getSceneY();
            mouseX = mouseSceneX;
            mouseY = mouseSceneY;
            if (isUiClick(e)) {
                return;
            }
            requestFocus();
            if (state == GameState.PLAYING) {
                mousePressed = true;
            }
        });
        scene.setOnMouseReleased(e -> {
            mouseSceneX = e.getSceneX();
            mouseSceneY = e.getSceneY();
            mouseX = mouseSceneX;
            mouseY = mouseSceneY;
            if (!isUiClick(e)) {
                mousePressed = false;
            }
        });
        scene.setOnMouseDragged(e -> {
            mouseSceneX = e.getSceneX();
            mouseSceneY = e.getSceneY();
            mouseX = mouseSceneX;
            mouseY = mouseSceneY;
        });
        scene.setOnMouseMoved(e -> {
            mouseSceneX = e.getSceneX();
            mouseSceneY = e.getSceneY();
            mouseX = mouseSceneX;
            mouseY = mouseSceneY;
        });

        scene.setOnScroll(e -> {
            if (state != GameState.PLAYING) {
                return;
            }
            if (worldLayer == null) {
                return;
            }
            double dy = e.getDeltaY();
            if (dy == 0) {
                return;
            }
            double factor = dy > 0 ? 1.065 : 1 / 1.065;
            cameraZoom *= factor;
            applyWorldLayerZoom();
            e.consume();
        });
    }

    private boolean isUiClick(javafx.scene.input.MouseEvent e) {
        return e.getTarget() instanceof Button
                || (e.getTarget() != null && e.getTarget().getClass().getName().contains("Button"));
    }

    private void setupMouseInput() {
        setOnMouseClicked(e -> {
            if (!isUiClick(e)) {
                requestFocus();
            }
        });
    }

    private void applyWorldLayerZoom() {
        if (worldLayer == null) {
            return;
        }
        cameraZoom = Math.clamp(cameraZoom, WORLD_TO_SCREEN_ZOOM_MIN, WORLD_TO_SCREEN_ZOOM_MAX);
        worldZoomScale.setX(cameraZoom);
        worldZoomScale.setY(cameraZoom);
        worldZoomScale.setPivotX(VIEW_W * 0.5);
        worldZoomScale.setPivotY(VIEW_H * 0.5);
    }

    private void scheduleUiStageFit() {
        if (uiFitScheduled || boundsScene == null) {
            return;
        }
        uiFitScheduled = true;
        Platform.runLater(() -> {
            uiFitScheduled = false;
            Scene s = boundsScene;
            if (s != null) {
                updateUiStageFit(s.getWidth(), s.getHeight());
            }
        });
    }

    /**
     * Stretch the logical 1000×700 stack to the scene; scale is capped on huge monitors so
     * fullscreen stays cheaper to composite (uniform background fills any outer margin).
     */
    private void updateUiStageFit(double sceneW, double sceneH) {
        if (sceneW < 16 || sceneH < 16) {
            return;
        }
        double sx = Math.min(sceneW / VIEW_W, MAX_UI_STAGE_SCALE);
        double sy = Math.min(sceneH / VIEW_H, MAX_UI_STAGE_SCALE);
        uiStageFit.setX(sx);
        uiStageFit.setY(sy);
        uiStageFit.setPivotX(VIEW_W * 0.5);
        uiStageFit.setPivotY(VIEW_H * 0.5);
    }

    private void updateFullscreenButtonText() {
        if (fullscreenButton == null || hostStage == null) {
            return;
        }
        fullscreenButton.setText(hostStage.isFullScreen() ? "Minimize" : "Fullscreen");
        fullscreenButton.setPrefWidth(hostStage.isFullScreen() ? 94 : 102);
    }

    private void toggleFullscreen() {
        if (hostStage == null) {
            return;
        }
        hostStage.setFullScreen(!hostStage.isFullScreen());
    }

    private void showOverlay(javafx.scene.Node content) {
        overlayPane.setMouseTransparent(false);
        overlayPane.setPickOnBounds(true);
        overlayPane.getChildren().setAll(content);
    }

    private void hideOverlay() {
        overlayPane.getChildren().clear();
        overlayPane.setMouseTransparent(true);
        overlayPane.setPickOnBounds(false);
    }

    private void showStartMenu() {
        stopGameLoop();
        GameSounds.stopGameplayMusic();
        resumeGameplayMusicNextEnter = false;
        state = GameState.MENU;
        mousePressed = false;
        inputHandler.releaseAll();
        StackPane menu = GameScreens.startScreen(
                this::beginCountdownFromMenu,
                this::showHowToPlay,
                () -> Platform.exit());
        showOverlay(menu);
        viewport.setVisible(false);
        hudPane.setVisible(false);
    }

    private void showHowToPlay() {
        StackPane pane = GameScreens.howToPlayScreen(this::showStartMenu);
        showOverlay(pane);
    }

    private void beginCountdownFromMenu() {
        resumeGameplayMusicNextEnter = false;
        hideOverlay();
        prepareWorld();
        viewport.setVisible(true);
        hudPane.setVisible(true);
        runCountdown(() -> enterPlaying());
    }

    private void prepareWorld() {
        staticWorld.getChildren().clear();
        dynamicWorld.getChildren().clear();
        aliens.clear();
        planets.clear();
        projectiles.clear();
        cameraX = Double.NaN;
        cameraY = Double.NaN;

        cameraZoom = 1.0;
        applyWorldLayerZoom();

        createStars();
        placePlanets();

        initProjectilePool();

        stopLaserVisual();
        stopShockVisual();

        shockFxLayer.getChildren().clear();
        laserFxLayer.getChildren().clear();
        alienLayer.getChildren().clear();

        player = new Player(GameWorld.WIDTH / 2, GameWorld.HEIGHT / 2);
        ensureLaserFxInit();
        player.attachLaserEffect(laserFxMount);
        dynamicWorld.getChildren().addAll(
                projectileLayer,
                alienLayer,
                shockFxLayer,
                player.getShipNode());
        spawnInitialAliens();
        setupHud();

        engine.resetForNewGame();
        lastDisplayedScore = -1;
        lastDisplayedHp = -1;
        laserCooldownRemaining = 0;
        shockCooldownRemaining = 0;
        laserActiveRemaining = 0;
        shockActiveRemaining = 0;
        primaryFireAccumSec = 0;
        primaryShotSeq = 0;
        lastLaserYaw = Double.NaN;
        lastLaserLayX = Double.NaN;
        lastLaserLayY = Double.NaN;
        lastShockLayX = Double.NaN;
        lastShockLayY = Double.NaN;
        lastAimMouseSceneX = Double.NaN;
        lastAimMouseSceneY = Double.NaN;
        lastAimCameraX = Double.NaN;
        lastAimCameraY = Double.NaN;
        lastAimZoom = Double.NaN;
        ensureShockFxInit();
    }

    /** Vector laser only — parented to ship so it stays on the nose. */
    private void ensureLaserFxInit() {
        if (laserFxMount == null) {
            laserFxMount = createLaserFxMount(buildProceduralLaserBeamNode());
        }
        laserFxMount.setVisible(false);
    }

    private void ensureShockFxInit() {
        if (shockFxMount == null) {
            tryInitShockVideoFx();
        } else {
            shockFxMount.setVisible(false);
            shockFxMount.setOpacity(1);
            if (!shockFxLayer.getChildren().contains(shockFxMount)) {
                shockFxLayer.getChildren().add(shockFxMount);
            }
        }
    }

    /** Circular clip centred on ship; square video corners are masked out. */
    private Group createShockVideoMount(MediaView view) {
        double diameter = SHOCK_CLIP_R * 2;
        view.setFitWidth(diameter);
        view.setFitHeight(diameter);
        view.setPreserveRatio(true);
        view.setSmooth(false);
        StackPane holder = new StackPane(view);
        holder.setPrefSize(diameter, diameter);
        holder.setMinSize(diameter, diameter);
        holder.setMaxSize(diameter, diameter);
        holder.setMouseTransparent(true);
        holder.setPickOnBounds(false);
        holder.setManaged(false);
        StackPane.setAlignment(view, Pos.CENTER);
        holder.setClip(new Circle(diameter * 0.5, diameter * 0.5, SHOCK_CLIP_R));
        holder.setTranslateX(-diameter / 2);
        holder.setTranslateY(-diameter / 2);
        Group g = new Group(holder);
        g.setMouseTransparent(true);
        g.setManaged(false);
        return g;
    }

    private Group createMinimalShockFallbackMount() {
        Circle core = new Circle(0, 0, SHOCK_CLIP_R * 1.05, Color.color(0.45, 0.22, 0.85, 0.38));
        core.setStroke(Color.color(0.35, 1, 0.55, 0.65));
        core.setStrokeWidth(Math.max(2, GameWorld.VISUAL_SCALE * 4));
        Group g = new Group(core);
        g.setMouseTransparent(true);
        g.setManaged(false);
        return g;
    }

    /** Lightweight circular shock (no video decode — keeps frame rate stable). */
    private void tryInitShockVideoFx() {
        if (shockFxMount != null) {
            return;
        }
        shockMediaReady = false;
        shockPlayer = null;
        shockView = null;
        shockFxMount = createMinimalShockFallbackMount();
        shockFxMount.setVisible(false);
        shockFxLayer.getChildren().add(shockFxMount);
    }

    /** Green vector beam (stable on all platforms). */
    private static Node buildProceduralLaserBeamNode() {
        double w = LASER_BEAM_W;
        double h = LASER_BEAM_H;
        LinearGradient glowGradient = new LinearGradient(0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.rgb(28, 205, 92, 0.2)),
                new Stop(0.1, Color.rgb(65, 255, 130, 0.58)),
                new Stop(0.5, Color.rgb(155, 255, 200, 0.52)),
                new Stop(1, Color.rgb(210, 255, 235, 0.07)));
        LinearGradient coreGradient = new LinearGradient(0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.rgb(240, 255, 250, 1.0)),
                new Stop(0.42, Color.rgb(160, 255, 195, 0.9)),
                new Stop(1, Color.rgb(85, 230, 140, 0.22)));
        Rectangle glow = new Rectangle(0, 0, w, h);
        glow.setArcWidth(h);
        glow.setArcHeight(h);
        glow.setFill(glowGradient);
        glow.setStroke(null);
        Rectangle mid = new Rectangle(0, h * 0.16, w, h * 0.68);
        mid.setArcWidth(h * 0.7);
        mid.setArcHeight(h * 0.7);
        mid.setFill(Color.rgb(110, 255, 165, 0.38));
        mid.setStroke(null);
        Rectangle core = new Rectangle(0, h * 0.26, w, h * 0.48);
        core.setArcWidth(h * 0.42);
        core.setArcHeight(h * 0.42);
        core.setFill(coreGradient);
        core.setStroke(Color.rgb(210, 255, 225, 0.55));
        core.setStrokeWidth(Math.max(1.0, GameWorld.VISUAL_SCALE * 0.55));
        Group g = new Group(glow, mid, core);
        g.setMouseTransparent(true);
        return g;
    }

    private void setupHud() {
        hudPane.getChildren().clear();
        scoreText = GameScreens.scoreLabel();
        scoreText.setTranslateX(16);
        scoreText.setTranslateY(10);

        hpText = GameScreens.hpLabel();
        hpText.setTranslateX(16);
        hpText.setTranslateY(36);

        Button pauseBtn = GameScreens.pauseButton(this::pauseGame);
        pauseBtn.setLayoutX(VIEW_W - 82);
        pauseBtn.setLayoutY(8);
        pauseBtn.setOnMouseClicked(e -> e.consume());

        fullscreenButton = new Button("Fullscreen");
        fullscreenButton.setPrefSize(102, 36);
        fullscreenButton.setLayoutX(VIEW_W - 82 - 106);
        fullscreenButton.setLayoutY(8);
        fullscreenButton.setFocusTraversable(false);
        fullscreenButton.setStyle(
                "-fx-background-color: linear-gradient(#073507, #021802);" +
                        "-fx-text-fill: #98ff98;" +
                        "-fx-font-size: 12px;" +
                        "-fx-font-weight: bold;" +
                        "-fx-border-color: #38d638;" +
                        "-fx-border-width: 2;" +
                        "-fx-background-radius: 7;" +
                        "-fx-border-radius: 7;" +
                        "-fx-cursor: hand;"
        );
        fullscreenButton.setOnAction(e -> {
            GameSounds.playButtonClick();
            Platform.runLater(this::toggleFullscreen);
        });
        fullscreenButton.setOnMouseClicked(e -> e.consume());
        updateFullscreenButtonText();

        hudPane.getChildren().addAll(scoreText, hpText, fullscreenButton, pauseBtn);
        hudPane.toFront();
    }

    private void runCountdown(Runnable onDone) {
        state = GameState.COUNTDOWN;
        Text countdownText = GameScreens.countdownLabel();
        StackPane box = new StackPane(countdownText);
        box.setPrefSize(VIEW_W, VIEW_H);
        box.setStyle("-fx-background-color: rgba(0,0,0,0.45);");
        showOverlay(box);
        StackPane.setAlignment(countdownText, Pos.CENTER);

        final int[] n = {3};
        countdownText.setText("3");

        Timeline timeline = new Timeline(
                new KeyFrame(Duration.seconds(1), e -> {
                    n[0]--;
                    if (n[0] > 0) {
                        countdownText.setText(String.valueOf(n[0]));
                    } else {
                        hideOverlay();
                        onDone.run();
                    }
                })
        );
        timeline.setCycleCount(3);
        timeline.play();
    }

    private void enterPlaying() {
        if (resumeGameplayMusicNextEnter) {
            GameSounds.resumeGameplayMusic();
        } else {
            GameSounds.startGameplayMusicFresh();
        }
        resumeGameplayMusicNextEnter = false;

        state = GameState.PLAYING;
        engine.running().set(true);
        engine.setPaused(false);
        hideOverlay();
        hudPane.toFront();
        lastFrameNanos = System.nanoTime();
        lastAimMouseSceneX = Double.NaN;
        lastAimMouseSceneY = Double.NaN;
        startGameLoop();
        requestFocus();
    }

    private void startGameLoop() {
        stopGameLoop();
        gameTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (state != GameState.PLAYING || engine.isPaused()) {
                    return;
                }
                double dt = (now - lastFrameNanos) / 1_000_000_000.0;
                lastFrameNanos = now;
                if (dt < MIN_FRAME_SEC) {
                    return;
                }
                if (dt > MAX_FRAME_SEC) {
                    dt = MAX_FRAME_SEC;
                }
                tick(dt);
            }
        };
        gameTimer.start();
    }

    private void stopGameLoop() {
        if (gameTimer != null) {
            gameTimer.stop();
            gameTimer = null;
        }
    }

    private void pauseGame() {
        if (state != GameState.PLAYING) {
            return;
        }
        state = GameState.PAUSED;
        engine.setPaused(true);
        mousePressed = false;
        inputHandler.releaseAll();
        stopGameLoop();
        GameSounds.pauseGameplayMusic();
        resumeGameplayMusicNextEnter = true;

        StackPane pause = GameScreens.pauseScreen(
                () -> runCountdown(() -> enterPlaying()),
                this::finishFromPause
        );
        showOverlay(pause);
        pause.toFront();
    }

    private void tick(double dt) {
        gameplayFrame++;
        gameplayContactMs = System.currentTimeMillis();
        refreshAimWorldFromMouse();

        tryCommitAbilityPresses();

        double aimAngle = aimAngleFromAimWorld();
        boolean faceTowardAim = mousePressed || laserActiveRemaining > 0;
        player.update(inputHandler, aimAngle, faceTowardAim, planets, dt, collisionScratch);
        updateAliens(dt);
        handleAbilities(dt);
        shootIfNeeded(dt);
        updateProjectiles(dt);
        checkPlayerDeath();
        updateHud();
        syncAbilityFxPositions();
        updateCamera(dt);
    }

    /** Apply ability keys before movement/facing so firing sets {@link #laserActiveRemaining} for this frame. */
    private void tryCommitAbilityPresses() {
        if (inputHandler.consumeLaser() && laserCooldownRemaining <= 0 && laserActiveRemaining <= 0) {
            fireLaser();
        }
        if (inputHandler.consumeShockwave() && shockCooldownRemaining <= 0 && shockActiveRemaining <= 0) {
            fireShockwave();
        }
    }

    /** World-space layers; use translate (not layout) so rotation stays centred on the ship. */
    private void syncAbilityFxPositions() {
        double sx = player.getX();
        double sy = player.getY();
        if (shockFxMount != null) {
            if (sx != lastShockLayX || sy != lastShockLayY) {
                placeAtWorld(shockFxMount, sx, sy);
                lastShockLayX = sx;
                lastShockLayY = sy;
            }
        }
        if (laserFxMount != null && laserMountRotate != null) {
            double yaw = player.getFacingAngleDeg();
            if (!Double.isFinite(lastLaserYaw) || Math.abs(yaw - lastLaserYaw) > 1e-4) {
                laserMountRotate.setAngle(yaw);
                lastLaserYaw = yaw;
            }
        }
    }

    private static void placeAtWorld(Node node, double worldX, double worldY) {
        node.setLayoutX(0);
        node.setLayoutY(0);
        node.setTranslateX(worldX);
        node.setTranslateY(worldY);
    }

    /** Pointer → world XY; skip scene pick when mouse, camera, and zoom are unchanged. */
    private void refreshAimWorldFromMouse() {
        double camTx = cameraRoot.getTranslateX();
        double camTy = cameraRoot.getTranslateY();
        if (mouseSceneX == lastAimMouseSceneX && mouseSceneY == lastAimMouseSceneY
                && camTx == lastAimCameraX && camTy == lastAimCameraY && cameraZoom == lastAimZoom) {
            return;
        }
        lastAimMouseSceneX = mouseSceneX;
        lastAimMouseSceneY = mouseSceneY;
        lastAimCameraX = camTx;
        lastAimCameraY = camTy;
        lastAimZoom = cameraZoom;
        try {
            Point2D p = cameraRoot.sceneToLocal(mouseSceneX, mouseSceneY);
            if (p != null) {
                aimWorldX = p.getX();
                aimWorldY = p.getY();
                return;
            }
        } catch (Exception ignored) {
        }
        aimWorldX = mouseSceneX - camTx;
        aimWorldY = mouseSceneY - camTy;
    }

    private static void disposeMediaPlayerQuietly(MediaPlayer player) {
        if (player == null) {
            return;
        }
        try {
            player.stop();
            player.dispose();
        } catch (Throwable ignored) {
        }
    }

    private double aimAngleFromAimWorld() {
        double cx = player.getX();
        double cy = player.getY();
        double vx = aimWorldX - cx;
        double vy = aimWorldY - cy;
        if (vx * vx + vy * vy < Projectile.minAimDistSq()) {
            return player.getFacingAngleDeg();
        }
        return Math.toDegrees(Math.atan2(vy, vx));
    }

    /** Writes a unit vector into {@link #fireDirScratch} toward {@link #aimWorldX}/{@link #aimWorldY} from nose. */
    private void primaryFireIntoScratch() {
        double nx = player.noseX();
        double ny = player.noseY();
        double vx = aimWorldX - nx;
        double vy = aimWorldY - ny;
        double minSq = Projectile.minAimDistSq();
        if (vx * vx + vy * vy < minSq) {
            double rad = Math.toRadians(player.getFacingAngleDeg());
            fireDirScratch[0] = Math.cos(rad);
            fireDirScratch[1] = Math.sin(rad);
            return;
        }
        double inv = 1.0 / Math.sqrt(vx * vx + vy * vy);
        fireDirScratch[0] = vx * inv;
        fireDirScratch[1] = vy * inv;
    }

    private void updateAliens(double dt) {
        double px = player.getX();
        double py = player.getY();
        double cullDistSq = 1350 * 1350;
        int frame = gameplayFrame;
        for (int i = 0, n = aliens.size(); i < n; i++) {
            Alien alien = aliens.get(i);
            double dx = alien.getX() - px;
            double dy = alien.getY() - py;
            double distSq = dx * dx + dy * dy;
            boolean near = distSq < cullDistSq;
            alien.setCulledVisible(near);
            if (!near) {
                continue;
            }
            boolean throttleAi = distSq > ALIEN_AI_THROTTLE_DIST_SQ;
            if (throttleAi && ((frame + i) & 1) != 0) {
                alien.stashAiDt(dt);
                alien.syncView(frame);
                if (alien.tryContactDamage(px, py, player.hitRadius(), engine, gameplayContactMs)) {
                    triggerGameOver();
                    return;
                }
                continue;
            }
            double moveDt = dt + alien.takeAiCarry();
            alien.updateToward(px, py, planets, collisionScratch, moveDt);
            alien.syncView(frame);
            if (alien.tryContactDamage(px, py, player.hitRadius(), engine, gameplayContactMs)) {
                triggerGameOver();
                return;
            }
        }
    }

    private void handleAbilities(double dt) {
        if (laserCooldownRemaining > 0) {
            laserCooldownRemaining = Math.max(0, laserCooldownRemaining - dt);
        }
        if (shockCooldownRemaining > 0) {
            shockCooldownRemaining = Math.max(0, shockCooldownRemaining - dt);
        }

        if (laserActiveRemaining > 0) {
            laserActiveRemaining -= dt;
            applyLaserDamage(dt);
            if (laserActiveRemaining <= 0) {
                stopLaserVisual();
                laserCooldownRemaining = LASER_COOLDOWN_SEC;
            }
        }

        if (shockActiveRemaining > 0) {
            shockActiveRemaining -= dt;
            if (shockActiveRemaining <= 0) {
                stopShockVisual();
                shockCooldownRemaining = SHOCK_COOLDOWN_SEC;
            }
        }

        if (laserActiveRemaining > 0) {
            player.getLaserRing().setProgress(laserActiveRemaining / LASER_ACTIVE_SEC);
        } else if (laserCooldownRemaining > 0) {
            player.getLaserRing().setProgress(1 - laserCooldownRemaining / LASER_COOLDOWN_SEC);
        } else {
            player.getLaserRing().setProgress(1);
        }
        if (shockActiveRemaining > 0) {
            player.getShockRing().setProgress(shockActiveRemaining / SHOCK_ACTIVE_SEC);
        } else if (shockCooldownRemaining > 0) {
            player.getShockRing().setProgress(1 - shockCooldownRemaining / SHOCK_COOLDOWN_SEC);
        } else {
            player.getShockRing().setProgress(1);
        }
    }

    /** Beam along +X from ship centre; mount at hull layout, rotated to facing. */
    private Group createLaserFxMount(Node beam) {
        beam.setTranslateX(LASER_NOSE_OFFSET);
        beam.setTranslateY(-LASER_BEAM_H / 2);
        Group mount = new Group(beam);
        mount.setMouseTransparent(true);
        mount.setManaged(false);
        mount.setLayoutX(0);
        mount.setLayoutY(0);
        laserMountRotate = new Rotate(0, 0, 0);
        laserMountRotate.setAxis(Rotate.Z_AXIS);
        laserMountRotate.setPivotX(0);
        laserMountRotate.setPivotY(0);
        mount.getTransforms().setAll(laserMountRotate);
        lastLaserYaw = Double.NaN;
        return mount;
    }

    /** Safe restart: mute + defer seek/play so FX thread/native decode don't deadlock. */
    private void shockPlaybackRestart() {
        Platform.runLater(() -> {
            if (!shockMediaReady || shockPlayer == null) {
                return;
            }
            try {
                shockPlayer.setMute(true);
                shockPlayer.setCycleCount(MediaPlayer.INDEFINITE);
                MediaPlayer.Status st = shockPlayer.getStatus();
                if (st == MediaPlayer.Status.PLAYING) {
                    shockPlayer.pause();
                }
                shockPlayer.seek(Duration.millis(3));
                shockPlayer.play();
            } catch (Throwable ignored) {
            }
        });
    }

    private void shockPlaybackStopQuiet() {
        Platform.runLater(() -> {
            if (!shockMediaReady || shockPlayer == null) {
                return;
            }
            try {
                shockPlayer.pause();
            } catch (Throwable ignored) {
            }
        });
    }

    private void fireLaser() {
        laserActiveRemaining = LASER_ACTIVE_SEC;
        if (laserFxMount != null) {
            laserFxMount.setVisible(true);
        }
    }

    private void stopLaserVisual() {
        laserActiveRemaining = 0;
        if (laserFxMount != null) {
            laserFxMount.setVisible(false);
        }
    }

    private void applyLaserDamage(double dt) {
        double angle = Math.toRadians(player.getFacingAngleDeg());
        double dirX = Math.cos(angle);
        double dirY = Math.sin(angle);
        double originX = player.noseX();
        double originY = player.noseY();
        int damage = Math.max(1, (int) Math.ceil(LASER_DPS * dt));

        for (int i = 0, n = aliens.size(); i < n; i++) {
            Alien alien = aliens.get(i);
            double vx = alien.getX() - originX;
            double vy = alien.getY() - originY;
            if (vx * vx + vy * vy > LASER_BEAM_LENGTH_SQ) {
                continue;
            }
            if (alien.inBeam(originX, originY, dirX, dirY, LASER_BEAM_HALF_WIDTH_WORLD)) {
                damageAlien(alien, damage);
            }
        }
    }

    private void fireShockwave() {
        shockActiveRemaining = SHOCK_ACTIVE_SEC;
        shockHitThisWave.clear();

        if (shockFxMount != null) {
            shockFxMount.setOpacity(1);
            shockFxMount.setVisible(true);
        }
        if (shockMediaReady) {
            shockPlaybackRestart();
        }

        for (int i = 0, n = aliens.size(); i < n; i++) {
            Alien alien = aliens.get(i);
            double dx = alien.getX() - player.getX();
            double dy = alien.getY() - player.getY();
            if (dx * dx + dy * dy <= SHOCK_RADIUS * SHOCK_RADIUS && shockHitThisWave.add(alien)) {
                damageAlien(alien, SHOCK_DAMAGE_PER_HIT);
            }
        }
    }

    private void stopShockVisual() {
        shockPlaybackStopQuiet();
        if (shockFxMount != null) {
            shockFxMount.setVisible(false);
            shockFxMount.setOpacity(1);
        }
    }

    private void initProjectilePool() {
        projectileLayer.getChildren().clear();
        projectiles.clear();
        for (int i = 0; i < MAX_PROJECTILES; i++) {
            Projectile p = new Projectile();
            projectiles.add(p);
            projectileLayer.getChildren().add(p.getBody());
        }
    }

    private void shootIfNeeded(double dt) {
        if (laserActiveRemaining > 0) {
            primaryFireAccumSec = 0;
            return;
        }
        if (!mousePressed) {
            primaryFireAccumSec = 0;
            return;
        }
        primaryFireAccumSec += dt;
        if (primaryFireAccumSec > SHOOT_INTERVAL_SEC * 2) {
            primaryFireAccumSec = SHOOT_INTERVAL_SEC * 2;
        }
        while (primaryFireAccumSec >= SHOOT_INTERVAL_SEC) {
            primaryFireAccumSec -= SHOOT_INTERVAL_SEC;
            if (!trySpawnOnePrimaryShot()) {
                primaryFireAccumSec += SHOOT_INTERVAL_SEC;
                break;
            }
        }
    }

    private boolean trySpawnOnePrimaryShot() {
        primaryFireIntoScratch();
        for (int i = 0, n = projectiles.size(); i < n; i++) {
            Projectile p = projectiles.get(i);
            if (!p.isActive()) {
                p.spawn(player.noseX(), player.noseY(), fireDirScratch[0], fireDirScratch[1],
                        (primaryShotSeq++ & 1) == 1);
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private void ensureProjBuckets() {
        if (projBuckets != null) {
            return;
        }
        int n = PROJ_NX * PROJ_NY;
        projBuckets = new ArrayList[n];
        for (int i = 0; i < n; i++) {
            projBuckets[i] = new ArrayList<>(6);
        }
    }

    private void clearProjBuckets() {
        for (ArrayList<Projectile> bucket : projBuckets) {
            bucket.clear();
        }
    }

    private static int projBucketIndex(double x, double y) {
        int cx = (int) (x / PROJ_CELL);
        if (cx < 0) {
            cx = 0;
        } else if (cx >= PROJ_NX) {
            cx = PROJ_NX - 1;
        }
        int cy = (int) (y / PROJ_CELL);
        if (cy < 0) {
            cy = 0;
        } else if (cy >= PROJ_NY) {
            cy = PROJ_NY - 1;
        }
        return cx + cy * PROJ_NX;
    }

    private void updateProjectiles(double dt) {
        ensureProjBuckets();
        clearProjBuckets();
        double px = player.getX();
        double py = player.getY();
        int nProj = projectiles.size();
        for (int pi = 0; pi < nProj; pi++) {
            Projectile p = projectiles.get(pi);
            if (!p.isActive()) {
                continue;
            }
            p.update(dt);
            projBuckets[projBucketIndex(p.getX(), p.getY())].add(p);
        }

        int nAlien = aliens.size();
        for (int ai = 0; ai < nAlien; ai++) {
            Alien alien = aliens.get(ai);
            double ax = alien.getX();
            double ay = alien.getY();
            int bx = Math.min(PROJ_NX - 1, Math.max(0, (int) (ax / PROJ_CELL)));
            int by = Math.min(PROJ_NY - 1, Math.max(0, (int) (ay / PROJ_CELL)));
            for (int oy = -1; oy <= 1; oy++) {
                int cy = by + oy;
                if (cy < 0 || cy >= PROJ_NY) {
                    continue;
                }
                for (int ox = -1; ox <= 1; ox++) {
                    int cx = bx + ox;
                    if (cx < 0 || cx >= PROJ_NX) {
                        continue;
                    }
                    ArrayList<Projectile> cell = projBuckets[cx + cy * PROJ_NX];
                    int cs = cell.size();
                    for (int k = 0; k < cs; k++) {
                        Projectile p = cell.get(k);
                        if (!p.isActive()) {
                            continue;
                        }
                        double adx = ax - p.getX();
                        if (adx > 360 || adx < -360) {
                            continue;
                        }
                        double ady = ay - p.getY();
                        if (ady > 360 || ady < -360) {
                            continue;
                        }
                        if (p.hits(alien)) {
                            damageAlien(alien, p.damage());
                            p.deactivate();
                        }
                    }
                }
            }
        }

        for (int pi = 0; pi < nProj; pi++) {
            Projectile p = projectiles.get(pi);
            if (p.isActive() && p.isFarFrom(px, py, PROJECTILE_DESPAWN_DIST_SQ)) {
                p.deactivate();
            }
        }
    }

    private void damageAlien(Alien alien, int amount) {
        if (alien.isDead()) {
            return;
        }
        alien.applyDamage(amount);
        if (alien.isDead()) {
            killAlien(alien);
        }
    }

    private void killAlien(Alien alien) {
        aliens.remove(alien);
        alienLayer.getChildren().remove(alien.getBody());
        engine.score().addAndGet(10);
        spawnRandomAlien();
    }

    private void checkPlayerDeath() {
        if (engine.playerHp().get() <= 0) {
            triggerGameOver();
        }
    }

    private void finishFromPause() {
        showGameOverScreen(false);
    }

    private void triggerGameOver() {
        stopGameLoop();
        showGameOverScreen(true);
    }

    private void showGameOverScreen(boolean playDeathSound) {
        GameSounds.stopGameplayMusic();
        resumeGameplayMusicNextEnter = false;
        if (playDeathSound) {
            GameSounds.playLosingSound();
        }

        state = GameState.GAME_OVER;
        engine.running().set(false);
        engine.setPaused(true);
        mousePressed = false;
        inputHandler.releaseAll();
        stopGameLoop();
        stopLaserVisual();
        stopShockVisual();

        int score = engine.score().get();
        StackPane over = GameScreens.gameOverScreen(score,
                () -> {
                    hideOverlay();
                    prepareWorld();
                    viewport.setVisible(true);
                    hudPane.setVisible(true);
                    runCountdown(this::enterPlaying);
                },
                this::showStartMenu);
        showOverlay(over);
        hudPane.setVisible(false);
    }

    private void updateHud() {
        int score = engine.score().get();
        int hp = Math.max(0, engine.playerHp().get());
        if (scoreText != null && score != lastDisplayedScore) {
            lastDisplayedScore = score;
            scoreText.setText("Score: " + score);
        }
        if (hpText != null && hp != lastDisplayedHp) {
            lastDisplayedHp = hp;
            hpText.setText("HP: " + hp);
        }
    }

    private void updateCamera(double dt) {
        double targetX = VIEW_W / 2 - player.getX();
        double targetY = VIEW_H / 2 - player.getY();
        double minX = VIEW_W - GameWorld.WIDTH;
        double minY = VIEW_H - GameWorld.HEIGHT;
        targetX = Math.min(0, Math.max(minX, targetX));
        targetY = Math.min(0, Math.max(minY, targetY));

        if (!Double.isFinite(cameraX) || !Double.isFinite(cameraY)) {
            cameraX = targetX;
            cameraY = targetY;
        } else {
            double a = 1.0 - Math.exp(-CAMERA_SMOOTH_RATE * dt);
            cameraX += (targetX - cameraX) * a;
            cameraY += (targetY - cameraY) * a;
        }
        cameraRoot.setTranslateX(cameraX);
        cameraRoot.setTranslateY(cameraY);
    }

    private boolean conflictsAlienSpawn(double x, double y,
            double avoidCenterX, double avoidCenterY, double avoidPlayerR,
            double minSeparation, boolean checkAlienOverlap) {
        double margin = Math.max(GameWorld.legacyX(100), GameWorld.WIDTH * 0.055);
        if (x < margin || y < margin || x > GameWorld.WIDTH - margin || y > GameWorld.HEIGHT - margin) {
            return true;
        }
        double gx = x - avoidCenterX;
        double gy = y - avoidCenterY;
        double ar = Math.max(0, avoidPlayerR);
        if (gx * gx + gy * gy < ar * ar) {
            return true;
        }
        if (PlanetCollision.touchesAny(x, y, ALIEN_PLACEHOLDER_R + 40, planets)) {
            return true;
        }
        if (checkAlienOverlap && minSeparation > 1e-6) {
            double msq = minSeparation * minSeparation;
            for (Alien a : aliens) {
                double dx = a.getX() - x;
                double dy = a.getY() - y;
                if (dx * dx + dy * dy < msq) {
                    return true;
                }
            }
        }
        return false;
    }

    private void spawnInitialAliens() {
        double px = GameWorld.WIDTH * 0.5;
        double py = GameWorld.HEIGHT * 0.5;
        double avoidR = 520;
        double minSep = 112;
        double mx = Math.max(GameWorld.legacyX(108), GameWorld.WIDTH * 0.058);

        outer:
        for (int i = 0; i < MAX_ALIENS; i++) {
            AlienType type = AlienType.values()[(int) (Math.random() * AlienType.values().length)];
            for (int attempt = 0; attempt < 80; attempt++) {
                double x = mx + Math.random() * (GameWorld.WIDTH - 2 * mx);
                double y = mx + Math.random() * (GameWorld.HEIGHT - 2 * mx);
                if (!conflictsAlienSpawn(x, y, px, py, avoidR, minSep, true)) {
                    addAlien(new Alien(x, y, type));
                    continue outer;
                }
            }
            for (int attempt = 0; attempt < 40; attempt++) {
                double x = mx + Math.random() * (GameWorld.WIDTH - 2 * mx);
                double y = mx + Math.random() * (GameWorld.HEIGHT - 2 * mx);
                if (!conflictsAlienSpawn(x, y, px, py, avoidR * 0.38, minSep * 0.72, true)) {
                    addAlien(new Alien(x, y, type));
                    continue outer;
                }
            }
            addAlien(new Alien(mx + Math.random() * (GameWorld.WIDTH - 2 * mx),
                    mx + Math.random() * (GameWorld.HEIGHT - 2 * mx), type));
        }
    }

    private void spawnRandomAlien() {
        if (aliens.size() >= MAX_ALIENS) {
            return;
        }
        AlienType type = AlienType.values()[(int) (Math.random() * AlienType.values().length)];
        double px = player.getX();
        double py = player.getY();
        double avoidR = 310;
        double minSep = 96;
        double mx = Math.max(GameWorld.legacyX(100), GameWorld.WIDTH * 0.052);
        double edge = Math.max(GameWorld.legacyX(88), GameWorld.WIDTH * 0.045);

        for (int attempt = 0; attempt < 56; attempt++) {
            double x;
            double y;
            if (Math.random() < 0.34) {
                if (Math.random() < 0.5) {
                    x = Math.random() < 0.5 ? edge : GameWorld.WIDTH - edge;
                    y = edge + Math.random() * (GameWorld.HEIGHT - 2 * edge);
                } else {
                    x = edge + Math.random() * (GameWorld.WIDTH - 2 * edge);
                    y = Math.random() < 0.5 ? edge : GameWorld.HEIGHT - edge;
                }
            } else {
                x = mx + Math.random() * (GameWorld.WIDTH - 2 * mx);
                y = mx + Math.random() * (GameWorld.HEIGHT - 2 * mx);
            }
            if (!conflictsAlienSpawn(x, y, px, py, avoidR, minSep, true)) {
                addAlien(new Alien(x, y, type));
                return;
            }
        }
        if (!conflictsAlienSpawn(px + 420, py, px, py, avoidR * 0.5, minSep * 0.5, true)) {
            addAlien(new Alien(px + 420, py, type));
        } else if (!conflictsAlienSpawn(px - 420, py, px, py, avoidR * 0.5, minSep * 0.5, true)) {
            addAlien(new Alien(px - 420, py, type));
        } else {
            double jitterX = (Math.random() - 0.5) * 720;
            double jitterY = (Math.random() - 0.5) * 520;
            double ax = px + jitterX;
            double ay = py + jitterY;
            double gm = mx + ALIEN_PLACEHOLDER_R;
            ax = Math.max(gm, Math.min(GameWorld.WIDTH - gm, ax));
            ay = Math.max(gm, Math.min(GameWorld.HEIGHT - gm, ay));
            addAlien(new Alien(ax, ay, type));
        }
    }

    private void addAlien(Alien alien) {
        aliens.add(alien);
        alienLayer.getChildren().add(alien.getBody());
    }

    private void placePlanets() {
        String[] files = {
                "Planet1.PNG", "Planet2.PNG", "Planet3.PNG", "Planet4.PNG", "Planet5.PNG",
                "Planet6.PNG", "Planet7.PNG", "Planet8.PNG", "Planet9.PNG"
        };
        double[][] spots = {
                {300, 260, 400}, {850, 200, 325}, {1700, 380, 485},
                {380, 1120, 430}, {1150, 920, 540}, {1880, 1240, 375},
                {880, 1380, 350}, {220, 680, 310}, {1980, 780, 455}
        };
        for (int i = 0; i < files.length; i++) {
            Planet planet = new Planet(
                    files[i],
                    GameWorld.planetLayoutX(spots[i][0]),
                    GameWorld.planetLayoutY(spots[i][1]),
                    GameWorld.legacySize(spots[i][2]));
            planets.add(planet);
            staticWorld.getChildren().add(planet.getView());
        }
    }

    private void createStars() {
        double w = GameWorld.WIDTH;
        double h = GameWorld.HEIGHT;
        double maxSide = STARFIELD_BITMAP_MAX_SIDE;
        double texScale = Math.min(1.0, maxSide / Math.max(w, h));
        double bw = w * texScale;
        double bh = h * texScale;
        Canvas canvas = new Canvas(bw, bh);
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.setFill(Color.web("#050510"));
        gc.fillRect(0, 0, bw, bh);
        double areaFrac = texScale * texScale;
        int n = Math.min(240, Math.max(45, (int) Math.round(GameWorld.starCount() * areaFrac)));
        for (int i = 0; i < n; i++) {
            double alpha = 0.35 + Math.random() * 0.65;
            gc.setFill(Color.rgb(200, 200, 255, alpha));
            gc.fillOval(
                    Math.random() * bw,
                    Math.random() * bh,
                    Math.random() * 2.4 + 0.45,
                    Math.random() * 2.4 + 0.45
            );
        }
        SnapshotParameters sp = new SnapshotParameters();
        sp.setFill(Color.web("#050510"));
        int iw = Math.max(1, (int) Math.ceil(bw));
        int ih = Math.max(1, (int) Math.ceil(bh));
        WritableImage snap = new WritableImage(iw, ih);
        canvas.snapshot(sp, snap);
        ImageView iv = new ImageView(snap);
        iv.setFitWidth(w);
        iv.setFitHeight(h);
        iv.setPreserveRatio(false);
        iv.setCache(true);
        iv.setCacheHint(CacheHint.SPEED);
        iv.setSmooth(false);
        iv.setPickOnBounds(false);
        iv.setManaged(false);
        staticWorld.getChildren().add(iv);
    }
}

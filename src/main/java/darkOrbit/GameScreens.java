package darkOrbit;

import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;

/**
 * Menu / pause / game-over overlays matching provided artwork where possible.
 */
public class GameScreens {

    private GameScreens() {
    }

    public static StackPane startScreen(Runnable onStart, Runnable onHowToPlay, Runnable onClose) {
        ImageView bg = background("StartWindow.jpg");
        StackPane root = new StackPane(bg);
        root.setPrefSize(1000, 700);

        VBox buttons = new VBox(14);
        buttons.setAlignment(Pos.CENTER);
        buttons.setTranslateY(210);

        Button start = styledButton("Start");
        attachButtonSound(start, onStart);

        Button how = styledButton("How to Play");
        attachButtonSound(how, onHowToPlay);

        Button close = styledButton("Close");
        attachButtonSound(close, onClose);

        buttons.getChildren().addAll(start, how, close);
        root.getChildren().add(buttons);
        StackPane.setAlignment(buttons, Pos.CENTER);
        return root;
    }

    public static StackPane howToPlayScreen(Runnable onGotIt) {
        ImageView bg = background("howToPlayWindow.PNG");
        StackPane root = new StackPane(bg);
        root.setPrefSize(1000, 700);

        Button gotIt = styledButton("Got it");
        attachButtonSound(gotIt, onGotIt);
        gotIt.setTranslateY(280);

        StackPane.setAlignment(gotIt, Pos.CENTER);
        root.getChildren().add(gotIt);
        return root;
    }

    public static StackPane pauseScreen(Runnable onContinue, Runnable onFinish) {
        StackPane root = new StackPane();
        root.setPrefSize(1000, 700);

        ImageView bg = tryBackground("PauseWindow.png");
        if (bg == null) {
            bg = tryBackground("PauseWindow.PNG");
        }
        if (bg == null) {
            bg = tryBackground("PauseWindow.heic");
        }
        if (bg != null) {
            root.getChildren().add(bg);
            root.setStyle("-fx-background-color: #050510;");
        } else {
            root.setStyle("-fx-background-color: rgba(5, 5, 20, 0.92);");
            Text title = new Text("PAUSED");
            title.setFont(Font.font("System", FontWeight.BOLD, 48));
            title.setFill(Color.LIME);
            root.getChildren().add(title);
        }

        VBox buttons = new VBox(14);
        buttons.setAlignment(Pos.CENTER);
        buttons.setTranslateY(200);

        Button cont = styledButton("Continue");
        attachButtonSound(cont, onContinue);
        Button finish = styledButton("Finish");
        attachButtonSound(finish, onFinish);
        buttons.getChildren().addAll(cont, finish);
        root.getChildren().add(buttons);
        StackPane.setAlignment(buttons, Pos.CENTER);
        return root;
    }

    public static StackPane gameOverScreen(int score, Runnable onNewGame, Runnable onClose) {
        StackPane root = new StackPane();
        root.setPrefSize(1000, 700);

        ImageView bg = background("EndVideo.PNG");
        root.getChildren().add(bg);

        Pane overlay = new Pane();
        overlay.setPrefSize(1000, 700);
        overlay.setMouseTransparent(false);

        // Score number only — sits below the "HIGHSCORE" label baked into EndVideo.PNG
        Text scoreValue = new Text(String.valueOf(score));
        scoreValue.setFont(Font.font("System", FontWeight.BOLD, 46));
        scoreValue.setFill(Color.rgb(130, 255, 170));
        scoreValue.setTextAlignment(TextAlignment.CENTER);
        centerInPane(scoreValue, overlay, 432);

        Button again = gameOverButton("Start New Game");
        attachButtonSound(again, onNewGame);
        Button close = gameOverButton("Close");
        attachButtonSound(close, onClose);

        HBox buttons = new HBox(22, again, close);
        buttons.setAlignment(Pos.CENTER);
        buttons.setLayoutX(295);
        buttons.setLayoutY(518);

        overlay.getChildren().addAll(scoreValue, buttons);
        root.getChildren().add(overlay);
        return root;
    }

    private static void centerInPane(Text text, Pane pane, double y) {
        double w = text.getLayoutBounds().getWidth();
        if (w <= 0) {
            w = text.getText().length() * 28;
        }
        text.setLayoutX((pane.getPrefWidth() - w) / 2);
        text.setLayoutY(y);
    }

    private static Button gameOverButton(String label) {
        Button b = new Button(label);
        b.setPrefWidth(185);
        b.setPrefHeight(38);
        b.setStyle(
                "-fx-background-color: rgba(8, 22, 10, 0.88);" +
                        "-fx-text-fill: #b0ffb0;" +
                        "-fx-font-size: 15px;" +
                        "-fx-font-weight: bold;" +
                        "-fx-border-color: #5c5;" +
                        "-fx-border-width: 2;" +
                        "-fx-background-radius: 8;" +
                        "-fx-border-radius: 8;" +
                        "-fx-cursor: hand;"
        );
        return b;
    }

    public static Text countdownLabel() {
        Text t = new Text("");
        t.setFont(Font.font("System", FontWeight.BOLD, 96));
        t.setFill(Color.LIME);
        return t;
    }

    public static Button pauseButton(Runnable onPause) {
        Button b = new Button("PAUSE");
        b.setPrefSize(72, 36);
        b.setStyle(
                "-fx-background-color: rgba(30,30,50,0.92);" +
                        "-fx-text-fill: #7fff7f;" +
                        "-fx-font-size: 13px;" +
                        "-fx-font-weight: bold;" +
                        "-fx-background-radius: 6;" +
                        "-fx-border-color: #3f3;" +
                        "-fx-border-radius: 6;" +
                        "-fx-cursor: hand;"
        );
        attachButtonSound(b, onPause);
        b.setFocusTraversable(false);
        return b;
    }

    public static Text scoreLabel() {
        Text t = new Text("Score: 0");
        t.setFont(Font.font("System", FontWeight.BOLD, 22));
        t.setFill(Color.WHITE);
        return t;
    }

    public static Text hpLabel() {
        Text t = new Text("HP: 3000");
        t.setFont(Font.font("System", FontWeight.BOLD, 18));
        t.setFill(Color.rgb(120, 255, 160));
        t.setTranslateY(28);
        return t;
    }

    private static ImageView background(String file) {
        ImageView iv = new ImageView(Assets.image(file));
        iv.setFitWidth(1000);
        iv.setFitHeight(700);
        iv.setPreserveRatio(false);
        return iv;
    }

    private static ImageView tryBackground(String file) {
        try {
            return background(file);
        } catch (Exception e) {
            return null;
        }
    }

    private static void attachButtonSound(Button b, Runnable action) {
        b.setOnAction(e -> {
            GameSounds.playButtonClick();
            Platform.runLater(action);
        });
    }

    private static Button styledButton(String label) {
        Button b = new Button(label);
        b.setPrefWidth(200);
        b.setPrefHeight(40);
        b.setStyle(
                "-fx-background-color: linear-gradient(#1a3a1a, #0a1a0a);" +
                        "-fx-text-fill: #b8ffb8;" +
                        "-fx-font-size: 16px;" +
                        "-fx-font-weight: bold;" +
                        "-fx-border-color: #4f4;" +
                        "-fx-border-width: 2;" +
                        "-fx-background-radius: 8;" +
                        "-fx-border-radius: 8;" +
                        "-fx-cursor: hand;"
        );
        return b;
    }
}

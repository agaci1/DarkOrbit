package darkOrbit;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class Main extends Application {

    @Override
    public void start(Stage stage) {
        Assets.preloadImages();
        GameSounds.tryPreload();
        GamePane gamePane = new GamePane();
        Scene scene = new Scene(gamePane, 1000, 700);
        scene.setFill(javafx.scene.paint.Color.web("#050510"));

        gamePane.bindInput(scene);

        stage.setTitle("Dark Orbit - Parallel Programming Game Simulation");
        stage.setMinWidth(800);
        stage.setMinHeight(560);
        stage.setScene(scene);
        stage.setResizable(true);
        gamePane.setHostStage(stage);
        stage.show();
        Platform.runLater(Assets::tryPreloadMedia);

        gamePane.requestFocus();
    }

    public static void main(String[] args) {
        launch(args);
    }
}

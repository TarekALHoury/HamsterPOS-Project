package edu.csc320.pos;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.database.Database;

import javafx.application.Application;
import javafx.stage.Stage;

/** Where the program starts. */
public class Main extends Application {
    private Database database;
    private AppState app;

    /**
     * Opens the database, creates the window and shows the sign-in screen. Also turns unexpected
     * errors into a popup.
     */
    @Override
    public void start(Stage stage) {
        Thread.currentThread()
                .setUncaughtExceptionHandler(
                        (thread, error) -> {
                            error.printStackTrace();
                            ScreenUtil.error("Unexpected error", error.getMessage());
                        });
        database = new Database();
        database.initialize();
        app = new AppState(stage, database);
        app.showLogin();
    }

    /** Closes the clock and the database when the window closes. */
    @Override
    public void stop() {
        if (app != null) app.stop();
        if (database != null) database.close();
    }

    /** The entry point; launches JavaFX. */
    public static void main(String[] args) {
        launch(args);
    }
}

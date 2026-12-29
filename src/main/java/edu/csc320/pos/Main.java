package edu.csc320.pos;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.database.Database;

import javafx.application.Application;
import javafx.stage.Stage;

public class Main extends Application {
    private Database database;
    private AppState app;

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

    @Override
    public void stop() {
        if (app != null) app.stop();
        if (database != null) database.close();
    }

    public static void main(String[] args) {
        launch(args);
    }
}

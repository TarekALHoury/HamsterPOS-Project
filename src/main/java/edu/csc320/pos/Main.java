package edu.csc320.pos;

import javafx.application.Application;
import javafx.stage.Stage;

public class Main extends Application {
    private Database database;
    @Override public void start(Stage stage) {
        database = new Database(); database.initialize(); new AppState(stage, database).showLogin();
    }
    @Override public void stop() { if (database != null) database.close(); }
    public static void main(String[] args) { launch(args); }
}

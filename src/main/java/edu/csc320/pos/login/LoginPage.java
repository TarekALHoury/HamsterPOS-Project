package edu.csc320.pos.login;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;

import javafx.geometry.*;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;

/** The first screen: the user types a PIN on a keypad or the keyboard. */
public class LoginPage {
    private static final int MAX_PIN_LENGTH = 8;
    private final AppState app;
    private final StringBuilder pin = new StringBuilder();
    private final Label indicator = new Label();

    /** Keeps the app state. */
    public LoginPage(AppState app) {
        this.app = app;
    }

    /** Builds the keypad screen. */
    public Parent view() {
        Label title = new Label("Enter PIN");
        title.getStyleClass().add("login-title");
        Label subtitle = new Label("Enter your PIN, then press confirm");
        subtitle.getStyleClass().add("login-subtitle");
        indicator.getStyleClass().add("pin-indicator");
        updateIndicator();
        GridPane keypad = new GridPane();
        keypad.setHgap(10);
        keypad.setVgap(10);
        keypad.setAlignment(Pos.CENTER);
        int n = 1;
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 3; col++) keypad.add(digit(String.valueOf(n++)), col, row);
        Button del = new Button("⌫");
        del.getStyleClass().add("delete-key");
        del.setOnAction(e -> deleteDigit());
        keypad.add(del, 0, 3);
        keypad.add(digit("0"), 1, 3);
        Button enter = new Button("✓");
        enter.getStyleClass().add("confirm-key");
        enter.setOnAction(e -> login());
        keypad.add(enter, 2, 3);
        for (var node : keypad.getChildren()) {
            if (node instanceof Button b) {
                b.getStyleClass().add("key-circle");
                ScreenUtil.addSubtleHover(b);
            }
        }
        Label hint = new Label("Demo PIN: 1234");
        hint.getStyleClass().add("hint");
        VBox center = new VBox(14, title, subtitle, indicator, keypad, hint);
        center.setAlignment(Pos.CENTER);
        center.setPadding(new Insets(24, 35, 30, 35));
        BorderPane root = new BorderPane();
        HBox header = ScreenUtil.header(app, "Login");
        root.setTop(header);
        root.setCenter(center);
        root.getStyleClass().add("login-background");
        root.addEventFilter(KeyEvent.KEY_PRESSED, this::handleKeyboard);
        return root;
    }

    /** One number button. */
    private Button digit(String value) {
        Button b = new Button(value);
        b.setOnAction(e -> appendDigit(value));
        return b;
    }

    /** Adds a digit, up to the maximum PIN length. */
    private void appendDigit(String value) {
        if (pin.length() >= MAX_PIN_LENGTH) return;
        pin.append(value);
        updateIndicator();
    }

    /** Removes the last digit. */
    private void deleteDigit() {
        if (pin.length() == 0) return;
        pin.deleteCharAt(pin.length() - 1);
        updateIndicator();
    }

    /** Shows one dot per typed digit, never the PIN itself. */
    private void updateIndicator() {
        indicator.setText(pin.length() == 0 ? "" : "● ".repeat(pin.length()).trim());
    }

    /** Lets the physical keyboard type, delete and confirm. */
    private void handleKeyboard(KeyEvent event) {
        String value = event.getText();
        if (value != null && value.matches("[0-9]")) {
            appendDigit(value);
            event.consume();
        } else if (event.getCode() == KeyCode.BACK_SPACE || event.getCode() == KeyCode.DELETE) {
            deleteDigit();
            event.consume();
        } else if (event.getCode() == KeyCode.ENTER) {
            login();
            event.consume();
        }
    }

    /** Checks the PIN and opens the tables screen, or shows an error. */
    private void login() {
        if (pin.length() < 4) {
            ScreenUtil.error("PIN too short", "Enter at least four digits.");
            return;
        }
        User user = app.db().userData().authenticate(pin.toString());
        if (user == null) {
            pin.setLength(0);
            updateIndicator();
            ScreenUtil.error("Incorrect PIN", "Please try again.");
        } else {
            app.setUser(user);
            app.showTables();
        }
    }
}

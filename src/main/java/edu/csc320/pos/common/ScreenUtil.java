package edu.csc320.pos.common;

import java.util.ArrayList;
import java.util.List;
import javafx.animation.Interpolator;
import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.util.Optional;

/**
 * Shared building blocks used by many screens: the header, cards, buttons, switches, popups and
 * input checks.
 */
public final class ScreenUtil {
    /** Not meant to be created. */
    private ScreenUtil() {}

    /** A screen with the standard header on top. */
    public static BorderPane shell(AppState app, String title, Node content) {
        BorderPane root = new BorderPane();
        root.getStyleClass().add("app-root");
        HBox header = header(app, title);
        root.setTop(header);
        root.setCenter(content);
        return root;
    }

    /** The dark top bar: menu, name, clock, page title and user. */
    public static HBox header(AppState app, String title) {
        return header(app, title, null);
    }

    /** Same, with something in the middle such as a search box. */
    public static HBox header(AppState app, String title, Node center) {
        Label brand = new Label("HAMSTER");
        brand.getStyleClass().add("brand");
        Label clock = new Label();
        clock.textProperty().bind(app.currentDateTimeProperty());
        clock.getStyleClass().add("header-clock");
        Label page = new Label(title);
        page.getStyleClass().add("page-title");
        VBox context = new VBox(1, clock, page);
        context.setAlignment(Pos.CENTER_LEFT);
        Region leftGap = new Region(), rightGap = new Region();
        HBox.setHgrow(leftGap, Priority.ALWAYS);
        HBox.setHgrow(rightGap, Priority.ALWAYS);
        HBox h = new HBox(18, brand, context, leftGap);
        h.setAlignment(Pos.CENTER_LEFT);
        h.getStyleClass().add("header");
        if (center != null) h.getChildren().addAll(center, rightGap);
        Label user = new Label(app.user() == null ? "" : app.user().name());
        user.getStyleClass().add("cashier-name");
        if (app.user() != null) {
            h.getChildren().add(0, mainMenu(app, title));
            // The role sits under the name, in a darker shade of the same color.
            Label role = new Label(app.user().role());
            role.getStyleClass().add("cashier-role");
            VBox signedIn = new VBox(1, user, role);
            signedIn.setAlignment(Pos.CENTER_RIGHT);
            h.getChildren().add(signedIn);
        }
        return h;
    }

    /** The menu button. */
    public static Button mainMenu(AppState app) {
        return mainMenu(app, "");
    }

    /** The menu button, knowing which screen it is on. */
    public static Button mainMenu(AppState app, String currentPage) {
        VBox bars = new VBox(4);
        bars.setAlignment(Pos.CENTER);
        for (int i = 0; i < 3; i++) {
            javafx.scene.shape.Rectangle bar =
                    new javafx.scene.shape.Rectangle(22, 2, javafx.scene.paint.Color.WHITE);
            bar.setArcWidth(2);
            bar.setArcHeight(2);
            bars.getChildren().add(bar);
        }
        bars.setMouseTransparent(true);
        Button menu = new Button();
        menu.setGraphic(bars);
        menu.setAccessibleText("Navigation menu");
        menu.getStyleClass().add("menu-button");
        addSubtleHover(menu);
        menu.setOnAction(e -> AppSidebar.open(menu, app, currentPage));
        return menu;
    }

    /** A white rounded box. */
    public static VBox card(Node... nodes) {
        VBox box = new VBox(12, nodes);
        box.setPadding(new Insets(18));
        box.getStyleClass().add("card");
        return box;
    }

    /** A section title. */
    public static Label heading(String value) {
        Label l = new Label(value);
        l.getStyleClass().add("section-title");
        return l;
    }

    /** An on/off switch. */
    public static ToggleButton toggle(String accessibleText) {
        ToggleButton toggle = new ToggleButton();
        toggle.getStyleClass().add("switch");
        toggle.setAccessibleText(accessibleText);
        javafx.scene.shape.Circle knob = new javafx.scene.shape.Circle(8);
        knob.getStyleClass().add("switch-knob");
        StackPane track = new StackPane(knob);
        track.getStyleClass().add("switch-track");
        toggle.setGraphic(track);
        StackPane.setAlignment(knob, Pos.CENTER_LEFT);
        toggle.selectedProperty()
                .addListener(
                        (o, a, on) ->
                                StackPane.setAlignment(
                                        knob, on ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT));
        return toggle;
    }

    /** A purple main button. */
    public static Button primary(String text) {
        Button b = new Button(text);
        b.getStyleClass().add("primary-button");
        addSubtleHover(b);
        return b;
    }

    /** Rounds the corners of tables, which CSS alone cannot do. */
    public static void clipTables(Parent root) {
        for (Node node : root.lookupAll(".table-view"))
            if (node instanceof TableView<?> table
                    && table.getProperties().putIfAbsent("rounded-table-clip", Boolean.TRUE)
                            == null) {
                Rectangle clip = new Rectangle();
                clip.setArcWidth(24);
                clip.setArcHeight(24);
                clip.widthProperty().bind(table.widthProperty());
                clip.heightProperty().bind(table.heightProperty());
                table.setClip(clip);
            }
    }

    /** A small grow and press animation for buttons. */
    public static void addSubtleHover(Node node) {
        if (node.getProperties().putIfAbsent("subtle-hover-installed", Boolean.TRUE) != null)
            return;
        node.setCursor(Cursor.HAND);
        ScaleTransition enter = new ScaleTransition(Duration.millis(140), node);
        enter.setToX(1.018);
        enter.setToY(1.018);
        enter.setInterpolator(Interpolator.EASE_BOTH);
        ScaleTransition exit = new ScaleTransition(Duration.millis(140), node);
        exit.setToX(1);
        exit.setToY(1);
        exit.setInterpolator(Interpolator.EASE_BOTH);
        ScaleTransition press = new ScaleTransition(Duration.millis(70), node);
        press.setToX(.985);
        press.setToY(.985);
        press.setInterpolator(Interpolator.EASE_BOTH);
        ScaleTransition release = new ScaleTransition(Duration.millis(70), node);
        release.setInterpolator(Interpolator.EASE_BOTH);
        node.addEventHandler(
                MouseEvent.MOUSE_ENTERED,
                e -> {
                    if (node.isDisabled()) return;
                    exit.stop();
                    press.stop();
                    enter.playFromStart();
                });
        node.addEventHandler(
                MouseEvent.MOUSE_EXITED,
                e -> {
                    enter.stop();
                    press.stop();
                    exit.playFromStart();
                });
        node.addEventHandler(
                MouseEvent.MOUSE_PRESSED,
                e -> {
                    if (node.isDisabled()) return;
                    enter.stop();
                    exit.stop();
                    press.playFromStart();
                });
        node.addEventHandler(
                MouseEvent.MOUSE_RELEASED,
                e -> {
                    if (node.isDisabled()) return;
                    press.stop();
                    release.setToX(node.isHover() ? 1.018 : 1);
                    release.setToY(node.isHover() ? 1.018 : 1);
                    release.playFromStart();
                });
    }

    /** An error popup. */
    public static void error(String heading, String text) {
        message(heading, text, null);
    }

    /** An error popup that runs something after OK. */
    public static void error(String heading, String text, Runnable closed) {
        message(heading, text, closed);
    }

    /** A message popup. */
    public static void info(String heading, String text) {
        message(heading, text, null);
    }

    /** Builds the one-button popup; the same message is not shown twice. */
    private static void message(String heading, String text, Runnable closed) {
        StackPane host = popupHost();
        String body = text == null || text.isBlank() ? "An unexpected error occurred." : text;
        if (host == null) {
            System.err.println(heading + ": " + body);
            return;
        }
        String key = heading + "\n" + body;
        if (host.getChildren().stream().anyMatch(n -> key.equals(n.getUserData()))) return;
        javafx.scene.Node previous = host.getScene().getFocusOwner();
        Button ok = new Button("OK");
        ok.getStyleClass().add("popup-primary");
        StackPane overlay = popup(heading, body, ok);
        overlay.getStyleClass().add("message-popup");
        overlay.setUserData(key);
        ok.setOnAction(
                e -> {
                    if (!host.getChildren().remove(overlay)) return;
                    if (previous != null) previous.requestFocus();
                    if (closed != null) closed.run();
                });
        overlay.addEventFilter(
                javafx.scene.input.KeyEvent.KEY_PRESSED,
                e -> {
                    if (e.getCode() == javafx.scene.input.KeyCode.ENTER
                            || e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                        e.consume();
                        ok.fire();
                    }
                });
        host.getChildren().add(overlay);
        ok.requestFocus();
    }

    /** The window layer popups are added to. */
    private static StackPane popupHost() {
        for (javafx.stage.Window w : javafx.stage.Window.getWindows())
            if (w.isShowing()
                    && w.getScene() != null
                    && w.getScene().getRoot() instanceof StackPane s) return s;
        return null;
    }

    /** The card shared by all popups. */
    private static StackPane popup(String heading, String text, Button... buttons) {
        Label brand = new Label("HAMSTER"), title = new Label(heading), message = new Label(text);
        brand.getStyleClass().add("popup-brand");
        title.getStyleClass().add("popup-title");
        title.setWrapText(true);
        title.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        message.setWrapText(true);
        message.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        message.setAlignment(Pos.CENTER);
        message.setMaxWidth(Double.MAX_VALUE);
        message.getStyleClass().add("popup-message");
        for (Button button : buttons) {
            button.setPrefSize(240, 68);
            button.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(button, Priority.ALWAYS);
            addSubtleHover(button);
        }
        HBox actions = new HBox(16, buttons);
        actions.setAlignment(Pos.CENTER);
        VBox.setMargin(actions, new Insets(20, 0, 4, 0));
        VBox card = new VBox(20, brand, title, message, actions);
        card.setAlignment(Pos.CENTER);
        card.setPadding(new Insets(30, 40, 30, 40));
        card.setMaxSize(600, Region.USE_PREF_SIZE);
        card.getStyleClass().add("popup-card");
        card.setMinWidth(0);
        StackPane overlay = new StackPane(card);
        overlay.getStyleClass().add("modal-overlay");
        overlay.setPadding(new Insets(16));
        return overlay;
    }

    /** "Are you sure?" popup for clearing the cart. */
    public static void confirmInApp(String text, Runnable confirmed) {
        confirmInApp(
                "Clear cart?",
                "This removes every item from the cart. This can't be undone.",
                "Clear cart",
                confirmed);
    }

    /** "Are you sure?" popup with your own title and button. */
    public static void confirmInApp(
            String heading, String text, String action, Runnable confirmed) {
        StackPane host = popupHost();
        if (host == null) return;
        Button cancel = new Button("Cancel"), ok = new Button(action);
        cancel.getStyleClass().add("popup-secondary");
        ok.getStyleClass()
                .add(destructive(action + " " + heading) ? "popup-danger" : "popup-primary");
        StackPane overlay = popup(heading, text, cancel, ok);
        boolean[] dismissed = {false};
        cancel.setOnAction(
                e -> {
                    if (dismissed[0]) return;
                    dismissed[0] = true;
                    host.getChildren().remove(overlay);
                });
        ok.setOnAction(
                e -> {
                    if (dismissed[0]) return;
                    dismissed[0] = true;
                    ok.setDisable(true);
                    host.getChildren().remove(overlay);
                    confirmed.run();
                });
        host.getChildren().add(overlay);
    }

    /** Whether the question deletes something, so the button is red. */
    private static boolean destructive(String text) {
        return text.toLowerCase(java.util.Locale.ROOT)
                .matches(".*\\b(clear|delete|remove|void|refund|irreversible)\\b.*");
    }

    /**
     * The stylesheets in the order they load. A later file wins over an earlier one, so common.css
     * stays first and dark.css stays last.
     */
    static List<String> stylesheets(boolean dark) {
        List<String> names =
                new ArrayList<>(
                        List.of(
                                "common", "login", "sales", "register", "history", "stock",
                                "reports", "maintenance"));
        if (dark) names.add("dark");
        return names.stream()
                .map(n -> ScreenUtil.class.getResource("/css/" + n + ".css").toExternalForm())
                .toList();
    }

    /** Gives a standard dialog the app's style. */
    public static void styleDialog(Dialog<?> dialog) {
        DialogPane pane = dialog.getDialogPane();
        pane.getStyleClass().add("hamster-dialog");
        dialog.setTitle("");
        boolean dark = false;
        for (javafx.stage.Window window : javafx.stage.Window.getWindows())
            if (window.isShowing() && window.getScene() != null) {
                dark =
                        window.getScene().getStylesheets().stream()
                                .anyMatch(url -> url.endsWith("dark.css"));
                break;
            }
        pane.getStylesheets().addAll(stylesheets(dark));
        dialog.addEventHandler(
                DialogEvent.DIALOG_SHOWING,
                event -> {
                    if (pane.getScene() != null
                            && pane.getScene().getWindow() instanceof javafx.stage.Stage stage) {
                        stage.initStyle(javafx.stage.StageStyle.UNDECORATED);
                    }
                    if (pane.getProperties().putIfAbsent("hamster-header", true) == null) {
                        Label brand = new Label("HAMSTER");
                        brand.getStyleClass().add("popup-brand");
                        String heading = pane.getHeaderText();
                        VBox header = new VBox(14, brand);
                        header.setAlignment(Pos.CENTER);
                        if (heading != null && !heading.isBlank()) {
                            Label title = new Label(heading);
                            title.getStyleClass().add("popup-title");
                            title.setWrapText(true);
                            title.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
                            header.getChildren().add(title);
                        }
                        pane.setHeader(header);
                    }
                    for (ButtonType type : pane.getButtonTypes()) {
                        Node button = pane.lookupButton(type);
                        if (button instanceof Button b) {
                            b.setMinWidth(220);
                            b.setPrefWidth(220);
                        }
                        boolean secondary = type.getButtonData().isCancelButton();
                        button.getStyleClass()
                                .add(
                                        secondary
                                                ? "popup-secondary"
                                                : destructive(
                                                                type.getText()
                                                                        + " "
                                                                        + dialog.getTitle())
                                                        ? "popup-danger"
                                                        : "popup-primary");
                    }
                });
    }

    /** A new styled dialog. */
    public static <T> Dialog<T> styledDialog() {
        Dialog<T> dialog = new Dialog<>();
        styleDialog(dialog);
        return dialog;
    }

    /** Asks for one line of text. */
    public static Optional<String> prompt(String title, String label, String initial) {
        TextInputDialog d = new TextInputDialog(initial);
        styleDialog(d);
        d.setTitle(title);
        d.setHeaderText(null);
        d.setContentText(label);
        return d.showAndWait();
    }

    /** Text to decimal number, with a readable error. */
    public static double number(String value, String label) {
        try {
            return Double.parseDouble(value.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException(label + " must be a valid number.");
        }
    }

    /** Text to whole number, with a readable error. */
    public static int whole(String value, String label) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException(label + " must be a whole number.");
        }
    }
}

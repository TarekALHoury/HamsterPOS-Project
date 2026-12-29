package edu.csc320.pos.common;

import edu.csc320.pos.history.EditSalesPage;
import edu.csc320.pos.maintenance.MaintenancePage;
import edu.csc320.pos.register.CloseCashPage;
import edu.csc320.pos.reports.ReportsPage;
import edu.csc320.pos.stock.StockPage;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.TranslateTransition;
import javafx.event.EventHandler;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

/** The side menu that slides in from the left. It only lists screens the user's role may open. */
public final class AppSidebar {
    private static final double WIDTH = 272;
    private final AppState app;
    private final String currentPage;
    private final Scene scene;
    private final StackPane host;
    private final StackPane overlay = new StackPane();
    private final Region scrim = new Region();
    private final VBox drawer = new VBox(8);
    private boolean closing;
    private ParallelTransition activeAnimation;
    private final EventHandler<KeyEvent> escapeHandler =
            event -> {
                if (event.getCode() == KeyCode.ESCAPE) {
                    event.consume();
                    close();
                }
            };

    /** Keeps what the menu needs. */
    private AppSidebar(AppState app, String currentPage, Scene scene, StackPane host) {
        this.app = app;
        this.currentPage = currentPage;
        this.scene = scene;
        this.host = host;
    }

    /** Opens the menu unless it is already open. */
    public static void open(Button owner, AppState app, String currentPage) {
        if (owner.getScene() == null || !(owner.getScene().getRoot() instanceof StackPane host))
            return;
        if (host.lookup(".drawer-overlay") != null) return;
        new AppSidebar(app, currentPage, owner.getScene(), host).show();
    }

    /** Builds the menu items and slides it in. */
    private void show() {
        overlay.getStyleClass().add("drawer-overlay");
        scrim.getStyleClass().add("drawer-scrim");
        scrim.setOnMouseClicked(event -> close());
        drawer.getStyleClass().addAll("app-sidebar", "nav-drawer");
        drawer.setMinWidth(WIDTH);
        drawer.setPrefWidth(WIDTH);
        drawer.setMaxWidth(WIDTH);
        StackPane.setAlignment(drawer, Pos.CENTER_LEFT);

        Label brand = new Label("HAMSTER");
        brand.getStyleClass().add("sidebar-brand");
        VBox identity = new VBox(brand);
        Button close = new Button();
        close.setGraphic(icon("M5 5 L19 19 M19 5 L5 19", "sidebar-close-icon"));
        close.setAccessibleText("Close navigation");
        close.getStyleClass().add("sidebar-close");
        close.setOnAction(event -> close());
        HBox header = new HBox(identity, new Region(), close);
        HBox.setHgrow(header.getChildren().get(1), Priority.ALWAYS);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("sidebar-header");

        drawer.getChildren().addAll(header);
        drawer.getChildren().add(section("REGISTER"));
        drawer.getChildren()
                .add(
                        item(
                                "Sales",
                                "M2 3 H5 L8 16 H19 M6 6 H22 L20 12 H7 M10 20 A1.5 1.5 0 1 0 7 20"
                                    + " A1.5 1.5 0 1 0 10 20 M21 20 A1.5 1.5 0 1 0 18 20 A1.5 1.5 0"
                                    + " 1 0 21 20",
                                app::showTables));
        if (allowed("Order History"))
            drawer.getChildren()
                    .add(
                            item(
                                    "Order History",
                                    "M3 5 H21 V9 C17 9 17 15 21 15 V19 H3 V15 C7 15 7 9 3 9 Z M15 7"
                                            + " V9 M15 11 V13 M15 15 V17",
                                    () ->
                                            app.show(
                                                    new EditSalesPage(app).view(),
                                                    "Order History")));
        if (allowed("Close Cash"))
            drawer.getChildren()
                    .add(
                            item(
                                    "Close Cash",
                                    "M3 7 H21 V21 H3 Z M7 7 V3 H17 V7 M3 15 H21 M8 11 H16 M9 18"
                                            + " H15",
                                    () -> app.show(new CloseCashPage(app).view(), "Close Cash")));
        if (allowed("Stock") || allowed("Reports"))
            drawer.getChildren().add(section("ADMINISTRATION"));
        if (allowed("Stock"))
            drawer.getChildren()
                    .add(
                            item(
                                    "Stock",
                                    "M7 4 L12 1 L17 4 V10 L12 13 L7 10 Z M7 4 L12 7 L17 4 M12 7 V13"
                                        + " M2 13 L7 10 L12 13 V19 L7 22 L2 19 Z M2 13 L7 16 L12 13"
                                        + " M7 16 V22 M12 13 L17 10 L22 13 V19 L17 22 L12 19 M12 13"
                                        + " L17 16 L22 13 M17 16 V22",
                                    () -> app.show(new StockPage(app).view(), "Stock")));
        if (allowed("Reports"))
            drawer.getChildren()
                    .add(
                            item(
                                    "Reports",
                                    "M3 2 V22 H23 M7 18 V12 H10 V18 Z M13 18 V8 H16 V18 Z M19 18 V4"
                                            + " H22 V18 Z",
                                    () -> app.show(new ReportsPage(app).view(), "Reports")));
        if (allowed("Maintenance")) drawer.getChildren().add(section("SYSTEM"));
        if (allowed("Maintenance"))
            drawer.getChildren()
                    .add(
                            item(
                                    "Maintenance / Configuration",
                                    "M3 6 H21 M3 12 H21 M3 18 H21 M8 3 V9 M16 9 V15 M10 15 V21",
                                    () ->
                                            app.show(
                                                    new MaintenancePage(app).view(),
                                                    "Maintenance")));
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        Button logout =
                item(
                        "Logout",
                        "M10 3 H3 V21 H10 M8 12 H22 M17 7 L22 12 L17 17",
                        () -> {
                            app.clearOrder();
                            app.setUser(null);
                            app.showLogin();
                        });
        logout.getStyleClass().add("sidebar-logout");
        Separator divider = new Separator();
        divider.getStyleClass().add("sidebar-divider");
        drawer.getChildren().addAll(spacer, divider, logout);

        overlay.getChildren().addAll(scrim, drawer);
        host.getChildren().add(overlay);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, escapeHandler);
        drawer.setTranslateX(-WIDTH);
        scrim.setOpacity(0);
        animate(0, 1, 210, null);
    }

    /** Whether this user may open a screen. */
    private boolean allowed(String area) {
        return app.db().userData().canOpen(app.user(), area);
    }

    /** A group heading such as REGISTER. */
    private Label section(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("sidebar-section");
        label.setMaxWidth(Double.MAX_VALUE);
        return label;
    }

    /** One menu entry. */
    private Button item(String text, String path, Runnable destination) {
        Button button = new Button(text, icon(path, "sidebar-icon"));
        button.getStyleClass().addAll("sidebar-item", "drawer-item");
        button.setGraphicTextGap(14);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setWrapText(true);
        if (activeSection().equals(text)) button.getStyleClass().add("sidebar-active");
        button.setOnAction(event -> navigate(destination));
        ScreenUtil.addSubtleHover(button);
        return button;
    }

    /** Which entry to highlight for the current screen. */
    private String activeSection() {
        return switch (currentPage) {
            case "Tables", "Sales", "Receipt" -> "Sales";
            case "Products", "Categories", "Add-ons", "Inventory", "Stock" -> "Stock";
            case "Maintenance", "Maintenance / Configuration" -> "Maintenance / Configuration";
            default -> currentPage.startsWith("Customize ") ? "Sales" : currentPage;
        };
    }

    /** Draws an outline icon. */
    private Node icon(String path, String styleClass) {
        SVGPath drawing = new SVGPath();
        drawing.setContent(path);
        drawing.getStyleClass().add(styleClass);
        StackPane box = new StackPane(drawing);
        box.setMinSize(24, 24);
        box.setPrefSize(24, 24);
        box.setMaxSize(24, 24);
        box.setMouseTransparent(true);
        return box;
    }

    /** Closes the menu and opens the chosen screen. */
    private void navigate(Runnable destination) {
        if (closing) return;
        closing = true;
        scene.removeEventFilter(KeyEvent.KEY_PRESSED, escapeHandler);
        host.getChildren().remove(overlay);
        destination.run();
    }

    /** Slides the menu out. */
    private void close() {
        if (closing) return;
        closing = true;
        scene.removeEventFilter(KeyEvent.KEY_PRESSED, escapeHandler);
        animate(-WIDTH, 0, 180, () -> host.getChildren().remove(overlay));
    }

    /** The slide and fade animation. */
    private void animate(double x, double opacity, int millis, Runnable finished) {
        if (activeAnimation != null) activeAnimation.stop();
        TranslateTransition slide = new TranslateTransition(Duration.millis(millis), drawer);
        slide.setToX(x);
        slide.setInterpolator(Interpolator.EASE_BOTH);
        FadeTransition fade = new FadeTransition(Duration.millis(millis), scrim);
        fade.setToValue(opacity);
        activeAnimation = new ParallelTransition(slide, fade);
        if (finished != null) activeAnimation.setOnFinished(event -> finished.run());
        activeAnimation.play();
    }
}

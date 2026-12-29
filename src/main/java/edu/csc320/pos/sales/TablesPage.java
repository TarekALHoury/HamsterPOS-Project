package edu.csc320.pos.sales;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.maintenance.MaintenanceStore;

import javafx.animation.*;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.*;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

/**
 * The screen after sign in: floor buttons, the tables of the chosen floor and the Fast Sales
 * button. Tapping a table opens its order.
 */
public class TablesPage {
    private final AppState app;
    private final Pane plan = new Pane();
    private final HBox floorButtons = new HBox(10);
    private String selectedFloor;

    /** Keeps the app state. */
    public TablesPage(AppState app) {
        this.app = app;
    }

    /** Builds the screen. */
    public Parent view() {
        buildFloorButtons();
        Button floors = nav("FLOORS", true);
        floors.setGraphic(
                icon(
                        "M3 3 H10 V10 H3 Z M14 3 H21 V10 H14 Z M3 14 H10 V21 H3 Z M14 14 H21 V21"
                                + " H14 Z",
                        Color.WHITE));
        Button fast = nav("FAST SALES", false);
        fast.setGraphic(icon("M14 2 L4 14 H11 L10 22 L20 10 H13 Z", Color.web("#333333")));
        fast.setOnAction(
                e -> {
                    app.startOrder(null);
                    app.showSales();
                });
        HBox topNav = new HBox(12, floors, fast);
        topNav.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));
        HBox controls = new HBox(floorButtons);
        controls.setAlignment(Pos.CENTER_LEFT);
        StackPane holder = new StackPane(plan);
        holder.setAlignment(Pos.TOP_LEFT);
        ScrollPane scroll = new ScrollPane(holder);
        scroll.setFitToWidth(true);
        VBox body = new VBox(18, topNav, controls, scroll);
        body.setPadding(new Insets(18));
        VBox.setVgrow(scroll, Priority.ALWAYS);
        loadTables();
        return ScreenUtil.shell(app, "Tables", body);
    }

    /** One button per floor; the first is selected. */
    private void buildFloorButtons() {
        ToggleGroup group = new ToggleGroup();
        for (String floor : app.db().tableData().floors()) {
            ToggleButton button = new ToggleButton(floor);
            button.setToggleGroup(group);
            button.getStyleClass().add("floor-button");
            ScreenUtil.addSubtleHover(button);
            button.setOnAction(
                    e -> {
                        selectedFloor = floor;
                        loadTables();
                    });
            floorButtons.getChildren().add(button);
            if (selectedFloor == null) {
                selectedFloor = floor;
                button.setSelected(true);
            }
        }
    }

    /** One of the two large buttons at the top (Floors, Fast Sales). */
    private Button nav(String text, boolean selected) {
        Button button = new Button(text);
        button.getStyleClass().add(selected ? "top-nav-selected" : "top-nav-button");
        button.setGraphicTextGap(10);
        button.setMaxWidth(Double.MAX_VALUE);
        ScreenUtil.addSubtleHover(button);
        return button;
    }

    /** Draws an outline icon from an SVG path. */
    private static Node icon(String path, Color color) {
        SVGPath shape = new SVGPath();
        shape.setContent(path);
        shape.setFill(Color.TRANSPARENT);
        shape.setStroke(color);
        shape.setStrokeWidth(2);
        shape.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        StackPane frame = new StackPane(shape);
        frame.setMinSize(24, 24);
        frame.setPrefSize(24, 24);
        frame.setMaxSize(24, 24);
        return frame;
    }

    /** Places the floor's tables where they were arranged in Maintenance. */
    private void loadTables() {
        plan.getChildren().clear();
        if (selectedFloor == null) return;
        var layout =
                new MaintenanceStore(app.db())
                        .tables().stream().filter(t -> t.floor().equals(selectedFloor)).toList();
        var spots = FloorLayout.arrange(layout, java.util.Map.of());
        java.util.Map<Integer, DiningTable> current = new java.util.HashMap<>();
        app.db().tableData().tables(selectedFloor).forEach(t -> current.put(t.id(), t));
        double right = 0, bottom = 0;
        var sent = app.db().orderData().sentTableIds();
        for (var placed : layout) {
            var spot = spots.get(placed.id());
            VBox card = card(current.get(placed.id()), sent.contains(placed.id()));
            card.relocate(spot.x(), spot.y());
            addTableHoverAnimation(card);
            plan.getChildren().add(card);
            right = Math.max(right, spot.x() + FloorLayout.WIDTH);
            bottom = Math.max(bottom, spot.y() + FloorLayout.HEIGHT);
        }
        plan.setMinSize(right + FloorLayout.PADDING, bottom + FloorLayout.PADDING);
        plan.setMaxSize(right + FloorLayout.PADDING, bottom + FloorLayout.PADDING);
    }

    /**
     * Builds one table card: white when free, green when it has unsent items, red once sent. Also
     * used by the floor plan editor.
     */
    public static VBox card(DiningTable table, boolean sent) {
        Label name = new Label(table.name());
        name.getStyleClass().add("table-name");
        Label seats = new Label(table.seats() + " seats");
        seats.setGraphic(
                icon(
                        "M16 7 A4 4 0 1 0 8 7 A4 4 0 1 0 16 7 M4 22 V20 C4 12 20 12 20 20 V22",
                        table.occupied() ? Color.WHITE : Color.web("#333333")));
        seats.setGraphicTextGap(7);
        Label state =
                new Label(table.occupied() ? "Open order #" + table.openOrderId() : "Available");
        VBox card = new VBox(9, name, seats, state);
        card.setAlignment(Pos.CENTER);
        card.setUserData(table);
        card.setMinSize(FloorLayout.WIDTH, FloorLayout.HEIGHT);
        card.setPrefSize(FloorLayout.WIDTH, FloorLayout.HEIGHT);
        card.setMaxSize(FloorLayout.WIDTH, FloorLayout.HEIGHT);
        card.resize(FloorLayout.WIDTH, FloorLayout.HEIGHT);
        card.getStyleClass()
                .addAll(
                        "table-card",
                        table.occupied() ? "table-card-occupied" : "table-card-available");
        if (sent) card.getStyleClass().add("table-card-sent");
        return card;
    }

    /** Grows the card under the mouse, presses it on click, then opens the table. */
    public void addTableHoverAnimation(Node card) {
        boolean occupied = card.getStyleClass().contains("table-card-occupied");
        Color normalShadow = Color.rgb(20, 15, 24, .28);
        DropShadow shadow = new DropShadow(BlurType.GAUSSIAN, normalShadow, 10, .08, 0, 4);
        card.setEffect(shadow);
        card.setCursor(Cursor.HAND);
        Timeline hoverIn =
                new Timeline(
                        new KeyFrame(
                                Duration.millis(175),
                                new KeyValue(card.scaleXProperty(), 1.04, Interpolator.EASE_BOTH),
                                new KeyValue(card.scaleYProperty(), 1.04, Interpolator.EASE_BOTH),
                                new KeyValue(shadow.radiusProperty(), 20, Interpolator.EASE_BOTH),
                                new KeyValue(shadow.spreadProperty(), .13, Interpolator.EASE_BOTH),
                                new KeyValue(shadow.offsetYProperty(), 6, Interpolator.EASE_BOTH)));
        Timeline hoverOut =
                new Timeline(
                        new KeyFrame(
                                Duration.millis(175),
                                new KeyValue(card.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                                new KeyValue(card.scaleYProperty(), 1, Interpolator.EASE_BOTH),
                                new KeyValue(shadow.radiusProperty(), 10, Interpolator.EASE_BOTH),
                                new KeyValue(shadow.spreadProperty(), .08, Interpolator.EASE_BOTH),
                                new KeyValue(shadow.offsetYProperty(), 4, Interpolator.EASE_BOTH)));
        BooleanProperty opening = new SimpleBooleanProperty(false);
        Timeline press =
                new Timeline(
                        new KeyFrame(
                                Duration.millis(55),
                                new KeyValue(card.scaleXProperty(), .97, Interpolator.EASE_BOTH),
                                new KeyValue(card.scaleYProperty(), .97, Interpolator.EASE_BOTH)));
        Timeline release =
                new Timeline(
                        new KeyFrame(
                                Duration.millis(55),
                                new KeyValue(card.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                                new KeyValue(card.scaleYProperty(), 1, Interpolator.EASE_BOTH)));
        release.setOnFinished(
                done -> {
                    DiningTable table = (DiningTable) card.getUserData();
                    app.startOrder(table);
                    app.showSales();
                });
        card.setOnMouseEntered(
                e -> {
                    if (opening.get()) return;
                    hoverOut.stop();
                    hoverIn.playFromStart();
                    card.setStyle(
                            "-fx-border-color:"
                                    + (card.getStyleClass().contains("table-card-sent")
                                            ? "#f08a8a"
                                            : occupied ? "#86e495" : "#9b24f5")
                                    + ";-fx-border-width:2;");
                });
        card.setOnMouseExited(
                e -> {
                    if (opening.get()) return;
                    hoverIn.stop();
                    hoverOut.playFromStart();
                    card.setStyle("");
                });
        card.setOnMousePressed(
                e -> {
                    if (e.getButton() != MouseButton.PRIMARY || opening.get()) return;
                    opening.set(true);
                    hoverIn.stop();
                    hoverOut.stop();
                    card.getStyleClass().add("table-card-selected");
                    card.setStyle("-fx-border-color:#6f0fb4;-fx-border-width:2;");
                    press.playFromStart();
                });
        card.setOnMouseReleased(
                e -> {
                    if (e.getButton() != MouseButton.PRIMARY || !opening.get()) return;
                    press.stop();
                    release.playFromStart();
                });
    }
}

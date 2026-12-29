package edu.csc320.pos.maintenance;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.Models;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.sales.FloorLayout;
import edu.csc320.pos.sales.TablesPage;

import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;

import java.util.*;

/**
 * Floors and tables: drag table cards into place, add, edit and delete them, then save the layout.
 */
public final class FloorPlanPage {
    private final AppState app;
    private final MaintenanceStore store;
    private final MaintenancePage owner;
    private final Map<Integer, FloorLayout.Spot> moved = new HashMap<>();
    private final Map<Integer, Integer> openOrders = new HashMap<>();
    private Set<Integer> sent = Set.of();
    private final FlowPane floorBar = new FlowPane(8, 8);
    private final Pane canvas = new Pane();
    private final Button save = ScreenUtil.primary("Save layout"),
            cancel = new Button("Cancel"),
            edit = new Button("Edit table"),
            rename = new Button("Rename floor"),
            remove = new Button("Delete floor"),
            addOne = new Button("+ Add table"),
            addMany = new Button("+ Add multiple");
    private List<MaintenanceStore.Table> tables = List.of();
    private Map<Integer, FloorLayout.Spot> spots = Map.of();
    private String floor;
    private MaintenanceStore.Table selected;

    /** Keeps the app state. */
    public FloorPlanPage(AppState app, MaintenancePage owner) {
        this.app = app;
        this.owner = owner;
        store = new MaintenanceStore(app.db());
    }

    /** Whether tables were moved without saving. */
    public boolean dirty() {
        return !moved.isEmpty();
    }

    /** Builds the toolbar and the floor area. */
    public Parent view() {
        save.setId("layout-save");
        cancel.setId("layout-cancel");
        addOne.setId("maintenance-add");
        save.setOnAction(
                e -> {
                    try {
                        moved.forEach(
                                (id, spot) -> store.setPosition(id, spot.column(), spot.row()));
                        moved.clear();
                        load();
                    } catch (Exception ex) {
                        ScreenUtil.error("Could not save layout", ex.getMessage());
                    }
                });
        cancel.setOnAction(
                e -> {
                    moved.clear();
                    load();
                });
        edit.setOnAction(
                e -> {
                    if (selected != null) tableForm(selected);
                });
        rename.setOnAction(e -> floorForm(floor));
        remove.setOnAction(
                e -> {
                    String name = floor;
                    owner.confirmDelete(
                            "Delete floor?",
                            "Delete " + name + "?",
                            () -> store.deleteFloor(name),
                            () -> {
                                floor = null;
                                load();
                            });
                });
        addOne.setOnAction(e -> tableForm(null));
        addMany.setOnAction(e -> multipleForm());
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox tools = new HBox(8, rename, remove, gap, edit, addMany, addOne, cancel, save);
        tools.setAlignment(Pos.CENTER_LEFT);
        canvas.getStyleClass().add("floor-canvas");
        canvas.setId("floor-canvas");
        canvas.setOnMousePressed(
                e -> {
                    if (e.getTarget() == canvas && selected != null) {
                        selected = null;
                        render();
                    }
                });
        StackPane holder = new StackPane(canvas);
        holder.setAlignment(Pos.TOP_LEFT);
        ScrollPane scroll = new ScrollPane(holder);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("history-scroll");
        VBox body = new VBox(10, floorBar, tools, scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        load();
        return body;
    }

    /** Reads the floors and tables again. */
    private void load() {
        List<String> floors = app.db().tableData().floors();
        if (floor == null || !floors.contains(floor))
            floor = floors.isEmpty() ? null : floors.getFirst();
        ToggleGroup group = new ToggleGroup();
        floorBar.getChildren().clear();
        for (String name : floors) {
            ToggleButton tab = new ToggleButton(name);
            tab.setToggleGroup(group);
            tab.getStyleClass().add("floor-button");
            tab.setSelected(name.equals(floor));
            tab.setOnAction(
                    e -> {
                        floor = name;
                        selected = null;
                        load();
                    });
            floorBar.getChildren().add(tab);
        }
        Button addFloor = new Button("+ Add floor");
        addFloor.setId("floor-add");
        addFloor.getStyleClass().add("floor-button");
        addFloor.setOnAction(e -> floorForm(null));
        floorBar.getChildren().add(addFloor);
        sent = app.db().orderData().sentTableIds();
        openOrders.clear();
        app.db().tableData().tables("").forEach(t -> openOrders.put(t.id(), t.openOrderId()));
        tables = store.tables().stream().filter(t -> t.floor().equals(floor)).toList();
        spots = FloorLayout.arrange(tables, moved);
        // Give new tables a lasting position so they do not shift when others are moved.
        for (var table : tables)
            if (table.x() == null && !moved.containsKey(table.id()))
                store.setPosition(
                        table.id(), spots.get(table.id()).column(), spots.get(table.id()).row());
        tables = store.tables().stream().filter(t -> t.floor().equals(floor)).toList();
        selected =
                selected == null
                        ? null
                        : tables.stream()
                                .filter(t -> t.id() == selected.id())
                                .findFirst()
                                .orElse(null);
        render();
    }

    /** Redraws the cards. */
    private void render() {
        spots = FloorLayout.arrange(tables, moved);
        // One spare row below the last table gives somewhere to drag to.
        int rows = 2;
        for (var table : tables) rows = Math.max(rows, spots.get(table.id()).row() + 2);
        double width = new FloorLayout.Spot(FloorLayout.COLUMNS, 0).x(),
                height = new FloorLayout.Spot(0, rows).y();
        canvas.setMinSize(width, height);
        canvas.setPrefSize(width, height);
        canvas.setMaxSize(width, height);
        canvas.getChildren().clear();
        VBox chosen = null;
        for (var table : tables) {
            VBox card = card(table);
            canvas.getChildren().add(card);
            if (selected != null && selected.id() == table.id()) {
                card.getStyleClass().add("floor-table-selected");
                chosen = card;
            }
        }
        if (tables.isEmpty()) {
            Label empty =
                    new Label(
                            floor == null
                                    ? "Add a floor to start."
                                    : "No tables on this floor yet.");
            empty.getStyleClass().add("history-empty");
            empty.relocate(FloorLayout.PADDING, FloorLayout.PADDING);
            canvas.getChildren().add(empty);
        }
        if (chosen != null) canvas.getChildren().add(trash(selected, chosen));
        edit.setDisable(selected == null);
        save.setDisable(!dirty());
        cancel.setDisable(!dirty());
        rename.setDisable(floor == null);
        remove.setDisable(floor == null);
        addOne.setDisable(floor == null);
        addMany.setDisable(floor == null);
    }

    /** A table card that can be dragged. */
    private VBox card(MaintenanceStore.Table table) {
        VBox card =
                TablesPage.card(
                        new Models.DiningTable(
                                table.id(),
                                table.floor(),
                                table.name(),
                                table.seats(),
                                table.occupied(),
                                openOrders.get(table.id())),
                        sent.contains(table.id()));
        card.getStyleClass().add("floor-table");
        card.setId("floor-table-" + table.id());
        double w = FloorLayout.WIDTH, h = FloorLayout.HEIGHT;
        var spot = spots.get(table.id());
        card.relocate(spot.x(), spot.y());
        double[] grab = new double[2];
        boolean[] dragging = {false};
        card.setOnMousePressed(
                e -> {
                    grab[0] = e.getSceneX() - card.getLayoutX();
                    grab[1] = e.getSceneY() - card.getLayoutY();
                    dragging[0] = false;
                    selected = table;
                    canvas.getChildren().removeIf(n -> n.getStyleClass().contains("floor-trash"));
                    canvas.getChildren()
                            .forEach(n -> n.getStyleClass().remove("floor-table-selected"));
                    card.getStyleClass().add("floor-table-selected");
                    card.toFront();
                    edit.setDisable(false);
                    e.consume();
                });
        card.setOnMouseDragged(
                e -> {
                    dragging[0] = true;
                    card.setLayoutX(
                            Math.max(0, Math.min(canvas.getWidth() - w, e.getSceneX() - grab[0])));
                    card.setLayoutY(
                            Math.max(0, Math.min(canvas.getHeight() - h, e.getSceneY() - grab[1])));
                    e.consume();
                });
        card.setOnMouseReleased(
                e -> {
                    if (dragging[0])
                        move(table, FloorLayout.nearest(card.getLayoutX(), card.getLayoutY()));
                    render();
                    if (e.getClickCount() == 2 && !dragging[0]) tableForm(table);
                    e.consume();
                });
        return card;
    }

    /** Drops a table into a slot, swapping with any table there. */
    private void move(MaintenanceStore.Table table, FloorLayout.Spot target) {
        var from = spots.get(table.id());
        for (var other : tables)
            if (other.id() != table.id() && spots.get(other.id()).equals(target))
                place(other, from);
        place(table, target);
    }

    /** Remembers an unsaved new position. */
    private void place(MaintenanceStore.Table table, FloorLayout.Spot spot) {
        if (table.x() != null && spot.column() == table.x() && spot.row() == table.y())
            moved.remove(table.id());
        else moved.put(table.id(), spot);
    }

    /** The red delete button on the selected table. */
    private Button trash(MaintenanceStore.Table table, VBox card) {
        SVGPath bin = new SVGPath();
        bin.setContent("M3 5 H19 M7 5 V2 H15 V5 M5 5 L6 20 H16 L17 5 M9 8 V17 M13 8 V17");
        bin.getStyleClass().add("floor-trash-icon");
        Button button = new Button(null, bin);
        button.getStyleClass().add("floor-trash");
        button.setAccessibleText("Delete " + table.name());
        button.relocate(
                card.getLayoutX() + card.getPrefWidth() - 24, Math.max(0, card.getLayoutY() - 6));
        button.setOnAction(
                e ->
                        owner.confirmDelete(
                                "Delete table?",
                                "Delete " + table.name() + " from " + table.floor() + "?",
                                () -> store.deleteTable(table.id()),
                                () -> {
                                    moved.remove(table.id());
                                    selected = null;
                                    load();
                                }));
        return button;
    }

    /** Add or rename a floor. */
    private void floorForm(String existing) {
        TextField name = new TextField(existing == null ? "" : existing);
        owner.form(
                existing == null ? "Add floor" : "Rename floor",
                () -> {
                    if (existing == null) store.addFloor(name.getText());
                    else store.renameFloor(existing, name.getText());
                    floor = name.getText().trim();
                    selected = null;
                    load();
                },
                new Label("Floor name"),
                name);
    }

    /** The next free table number. */
    private int nextNumber() {
        return store.tables().stream()
                        .map(t -> t.name().replaceAll("\\D", ""))
                        .filter(d -> !d.isEmpty() && d.length() < 7)
                        .mapToInt(Integer::parseInt)
                        .max()
                        .orElse(0)
                + 1;
    }

    /** Add or edit a table. */
    private void tableForm(MaintenanceStore.Table table) {
        TextField name = new TextField(table == null ? "Table " + nextNumber() : table.name()),
                seats = new TextField(table == null ? "4" : String.valueOf(table.seats()));
        ComboBox<String> where = new ComboBox<>();
        where.getItems().setAll(app.db().tableData().floors());
        where.setValue(table == null ? floor : table.floor());
        owner.form(
                table == null ? "Add table" : "Edit table",
                () -> {
                    store.saveTable(
                            table == null ? 0 : table.id(),
                            where.getValue(),
                            name.getText(),
                            ScreenUtil.whole(seats.getText(), "Seats"));
                    if (table != null && !table.floor().equals(where.getValue()))
                        moved.remove(table.id());
                    load();
                },
                new Label("Table name"),
                name,
                new Label("Seats"),
                seats,
                new Label("Floor"),
                where);
    }

    /** Add several tables at once. */
    private void multipleForm() {
        TextField count = new TextField("4"), seats = new TextField("4");
        owner.form(
                "Add multiple tables",
                () -> {
                    store.addTables(
                            floor,
                            ScreenUtil.whole(count.getText(), "Number of tables"),
                            ScreenUtil.whole(seats.getText(), "Seats"),
                            nextNumber());
                    load();
                },
                new Label("Number of tables"),
                count,
                new Label("Seats at each"),
                seats);
    }
}

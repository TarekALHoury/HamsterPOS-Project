package edu.csc320.pos.reports;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;

import javafx.beans.property.SimpleStringProperty;
import javafx.css.PseudoClass;
import javafx.geometry.*;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;

import java.util.*;

/** Reports > Current stock: an editable table of quantity, minimum, maximum and oversell rule. */
public final class CurrentStockPage {
    private static final double[] WIDTHS = {25, 9, 11, 10, 10, 13, 22};
    private static final PseudoClass EDITED = PseudoClass.getPseudoClass("edited");
    private final AppState app;
    private final CurrentStockStore store;
    private final VBox rows = new VBox();
    private final TextField search = new TextField();
    private final Button saveAll = ScreenUtil.primary("Save all");
    private final List<Line> lines = new ArrayList<>();
    private final StackPane host = new StackPane();

    /** Keeps the app state and stock data. */
    public CurrentStockPage(AppState app) {
        this.app = app;
        store = new CurrentStockStore(app.db());
    }

    /** Builds the search, switch, Save all button and table. */
    public Parent view() {
        search.setId("stock-search");
        search.setPromptText("Search items…");
        search.setPrefWidth(280);
        search.textProperty().addListener((o, a, b) -> filter());
        ToggleButton oversellAll = ScreenUtil.toggle("Oversell all");
        oversellAll.setId("oversell-all");
        oversellAll.setSelected("true".equals(app.db().settings().setting("oversell_all")));
        oversellAll.setOnAction(
                e ->
                        app.db()
                                .settings()
                                .saveSetting(
                                        "oversell_all", String.valueOf(oversellAll.isSelected())));
        Label oversellLabel = new Label("Oversell all");
        oversellLabel.setTooltip(
                new Tooltip(
                        "When on, items set to Default can be sold with no stock. Items set to"
                                + " Block never can."));
        saveAll.setId("stock-save-all");
        saveAll.setOnAction(e -> save(lines.stream().filter(Line::dirty).toList()));
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox toolbar = new HBox(12, search, gap, oversellLabel, oversellAll, saveAll);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        GridPane header = grid();
        header.getStyleClass().add("stock-header");
        String[] titles = {"Name", "Price", "Quantity", "Min", "Max", "Oversell", "Actions"};
        for (int i = 0; i < titles.length; i++) header.add(new Label(titles[i]), i, 0);
        GridPane.setHalignment(header.getChildren().get(6), HPos.RIGHT);
        ScrollPane scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("history-scroll");
        VBox table = new VBox(header, scroll);
        table.getStyleClass().add("stock-table");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        VBox body = new VBox(12, toolbar, table);
        body.setPadding(new Insets(10, 18, 18, 18));
        VBox.setVgrow(table, Priority.ALWAYS);
        load();
        host.getChildren().setAll(body);
        return host;
    }

    /** A row layout with the same column widths as the titles. */
    private GridPane grid() {
        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setAlignment(Pos.CENTER_LEFT);
        for (double width : WIDTHS) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(width);
            grid.getColumnConstraints().add(column);
        }
        return grid;
    }

    /** Creates one line per product. */
    private void load() {
        lines.clear();
        try {
            for (var row : store.rows()) lines.add(new Line(row));
        } catch (Exception ex) {
            ScreenUtil.error("Could not load stock", ex.getMessage());
        }
        filter();
        refreshSaveAll();
    }

    /** Shows the lines that match the search. */
    private void filter() {
        String query = search.getText().trim().toLowerCase(Locale.ROOT);
        rows.getChildren()
                .setAll(
                        lines.stream()
                                .filter(
                                        l ->
                                                l.saved
                                                        .name()
                                                        .toLowerCase(Locale.ROOT)
                                                        .contains(query))
                                .map(l -> l.view)
                                .toList());
        if (rows.getChildren().isEmpty()) {
            Label empty = new Label("No items match your search.");
            empty.getStyleClass().add("history-empty");
            rows.getChildren().add(empty);
        }
    }

    /** Shows how many lines have unsaved changes. */
    private void refreshSaveAll() {
        long count = lines.stream().filter(Line::dirty).count();
        saveAll.setText(count == 0 ? "Save all" : "Save all (" + count + ")");
        saveAll.setDisable(count == 0);
    }

    /** Saves the given lines. */
    private void save(List<Line> edited) {
        try {
            List<CurrentStockStore.Row> values = new ArrayList<>();
            for (Line line : edited) values.add(line.value());
            store.save(values);
            Map<Integer, CurrentStockStore.Row> fresh = new HashMap<>();
            store.rows().forEach(r -> fresh.put(r.id(), r));
            // Only the saved rows are reset, so other unsaved edits are kept.
            for (Line line : edited) line.reset(fresh.get(line.saved.id()));
            refreshSaveAll();
        } catch (Exception ex) {
            ScreenUtil.error("Could not save stock", ex.getMessage());
        }
    }

    /** Popup with a product's stock changes. */
    private void history(CurrentStockStore.Row row) {
        TableView<CurrentStockStore.Movement> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("No stock changes recorded yet."));
        TableColumn<CurrentStockStore.Movement, String> when = new TableColumn<>("Date / time"),
                change = new TableColumn<>("Change"),
                reason = new TableColumn<>("Reason");
        when.setCellValueFactory(v -> new SimpleStringProperty(v.getValue().when()));
        change.setCellValueFactory(
                v ->
                        new SimpleStringProperty(
                                (v.getValue().change() > 0 ? "+" : "") + v.getValue().change()));
        reason.setCellValueFactory(v -> new SimpleStringProperty(v.getValue().reason()));
        when.setPrefWidth(170);
        change.setPrefWidth(90);
        reason.setPrefWidth(300);
        table.getColumns().add(when);
        table.getColumns().add(change);
        table.getColumns().add(reason);
        try {
            table.getItems().setAll(store.history(row.id()));
        } catch (Exception ex) {
            ScreenUtil.error("Stock history unavailable", ex.getMessage());
            return;
        }
        StackPane overlay = new StackPane();
        overlay.getStyleClass().add("modal-overlay");
        Button close = new Button("Close");
        close.setOnAction(e -> host.getChildren().remove(overlay));
        VBox card =
                ScreenUtil.card(ScreenUtil.heading("Stock history · " + row.name()), table, close);
        card.getStyleClass().add("inventory-dialog");
        card.setMaxSize(720, 480);
        VBox.setVgrow(table, Priority.ALWAYS);
        overlay.getChildren().add(card);
        host.getChildren().add(overlay);
    }

    /** One editable row of the table. */
    private final class Line {
        CurrentStockStore.Row saved;
        final GridPane view = grid();
        private final Label price = new Label(),
                low = new Label("Low stock"),
                over = new Label("Over max");
        private final TextField quantity = field(), min = field(), max = field();
        private final ComboBox<String> oversell = new ComboBox<>();
        private final Button save = ScreenUtil.primary("Save"), cancel = new Button("Cancel");
        private boolean resetting;

        Line(CurrentStockStore.Row row) {
            saved = row;
            view.getStyleClass().add("stock-row");
            view.setId("stock-row-" + row.id());
            low.getStyleClass().add("stock-low");
            over.getStyleClass().add("stock-over");
            Label name = new Label(row.name());
            name.setMinWidth(0);
            for (Label badge : List.of(low, over)) {
                badge.setMinWidth(Region.USE_PREF_SIZE);
                badge.managedProperty().bind(badge.visibleProperty());
            }
            HBox title = new HBox(8, name, low, over);
            title.setAlignment(Pos.CENTER_LEFT);
            quantity.getStyleClass().add("stock-quantity");
            min.getStyleClass().add("stock-min");
            max.getStyleClass().add("stock-max");
            max.setPromptText("–");
            oversell.getItems().setAll("Default", "Allow", "Block");
            oversell.setMaxWidth(120);
            MenuItem history = new MenuItem("Stock history");
            history.setOnAction(e -> history(saved));
            MenuButton more = new MenuButton("···", null, history);
            more.getStyleClass().add("stock-more");
            more.setAccessibleText("Actions for " + row.name());
            save.setOnAction(e -> CurrentStockPage.this.save(List.of(this)));
            cancel.setOnAction(
                    e -> {
                        reset(saved);
                        refreshSaveAll();
                    });
            for (Button button : List.of(save, cancel)) {
                button.managedProperty().bind(button.visibleProperty());
                button.getStyleClass().add("stock-action");
                button.setMinWidth(Region.USE_PREF_SIZE);
            }
            more.setMinWidth(Region.USE_PREF_SIZE);
            HBox actions = new HBox(4, save, cancel, more);
            actions.setAlignment(Pos.CENTER_RIGHT);
            view.addRow(0, title, price, quantity, min, max, oversell, actions);
            reset(row);
            for (TextField field : List.of(quantity, min, max))
                field.textProperty().addListener((o, a, b) -> changed());
            oversell.valueProperty().addListener((o, a, b) -> changed());
            view.addEventFilter(
                    KeyEvent.KEY_PRESSED,
                    e -> {
                        if (e.getCode() == KeyCode.ENTER
                                && e.getTarget() instanceof TextField
                                && dirty()) {
                            e.consume();
                            CurrentStockPage.this.save(List.of(this));
                        } else if (e.getCode() == KeyCode.ESCAPE && dirty()) {
                            e.consume();
                            reset(saved);
                            refreshSaveAll();
                        }
                    });
        }

        /** A number box. */
        private TextField field() {
            TextField field = new TextField();
            field.setMaxWidth(100);
            field.setTextFormatter(
                    new TextFormatter<String>(
                            c -> c.getControlNewText().matches("-?[0-9]{0,7}") ? c : null));
            return field;
        }

        /** Fills the row with saved values. */
        void reset(CurrentStockStore.Row row) {
            resetting = true;
            saved = row;
            price.setText(app.primaryMoney(row.price()));
            quantity.setText(row.tracked() ? Integer.toString(row.quantity()) : "");
            quantity.setDisable(!row.tracked());
            quantity.setPromptText(row.tracked() ? "" : "Not tracked");
            min.setText(Integer.toString(row.min()));
            max.setText(row.max() == null ? "" : row.max().toString());
            oversell.setValue(
                    switch (row.oversell()) {
                        case "ALLOW" -> "Allow";
                        case "BLOCK" -> "Block";
                        default -> "Default";
                    });
            low.setVisible(row.low());
            over.setVisible(row.over());
            resetting = false;
            mark();
        }

        /** Whether anything was changed. */
        boolean dirty() {
            return !quantity.getText()
                            .equals(saved.tracked() ? Integer.toString(saved.quantity()) : "")
                    || !min.getText().equals(Integer.toString(saved.min()))
                    || !max.getText().equals(saved.max() == null ? "" : saved.max().toString())
                    || !oversell.getValue().toUpperCase(Locale.ROOT).equals(saved.oversell());
        }

        /** Runs when the user edits a value. */
        private void changed() {
            if (resetting) return;
            mark();
            refreshSaveAll();
        }

        /** Highlights a changed row and shows Save and Cancel. */
        private void mark() {
            boolean dirty = dirty();
            view.pseudoClassStateChanged(EDITED, dirty);
            save.setVisible(dirty);
            cancel.setVisible(dirty);
        }

        /** The row as typed, checked and ready to save. */
        CurrentStockStore.Row value() {
            return new CurrentStockStore.Row(
                    saved.id(),
                    saved.name(),
                    saved.price(),
                    saved.tracked() ? number(quantity, "Quantity") : saved.quantity(),
                    number(min, "Min"),
                    max.getText().isBlank() ? null : number(max, "Max"),
                    oversell.getValue().toUpperCase(Locale.ROOT),
                    saved.tracked());
        }

        /** Reads a whole number with a readable error. */
        private int number(TextField field, String label) {
            return ScreenUtil.whole(field.getText(), saved.name() + ": " + label);
        }
    }
}

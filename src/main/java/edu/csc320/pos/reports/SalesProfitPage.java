package edu.csc320.pos.reports;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ReportDateFilter;
import edu.csc320.pos.common.ScreenUtil;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;

/** Reports > Sales profit: summary boxes and a table per product. */
public final class SalesProfitPage {
    private final AppState app;
    private final SalesProfitStore store;
    private final TableView<SalesProfitStore.Row> table = new TableView<>();
    private final TableView<SalesProfitStore.AddOnRow> addOns = new TableView<>();
    private final GridPane cards = new GridPane();
    private final Label range = new Label();

    /** Keeps the app state and report data. */
    public SalesProfitPage(AppState app) {
        this.app = app;
        store = new SalesProfitStore(app.db());
    }

    /** Builds the screen. */
    public Parent view() {
        range.getStyleClass().add("dashboard-muted");
        var today = ReportDateFilter.preset("Today", LocalDate.now());
        var filter = new ReportDateFilter("Today", today, f -> refresh(f.period()));
        filter.getStyleClass().add("dashboard-date");
        HBox top = new HBox(12, filter, range);
        top.setAlignment(Pos.CENTER_LEFT);

        cards.setHgap(10);
        cards.setVgap(10);
        for (int i = 0; i < 4; i++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(25);
            cards.getColumnConstraints().add(column);
        }

        buildTable();
        table.setMinHeight(240);

        buildAddOnTable();
        Label addOnNote =
                new Label("Already included in the product figures above. * uses today's price.");
        addOnNote.getStyleClass().add("dashboard-muted");
        VBox body =
                new VBox(
                        10,
                        top,
                        cards,
                        table,
                        ScreenUtil.heading("Add-ons sold"),
                        addOnNote,
                        addOns);
        body.setPadding(new Insets(10, 18, 18, 18));
        VBox.setVgrow(table, Priority.ALWAYS);
        refresh(today);
        ScrollPane page = new ScrollPane(body);
        page.setFitToWidth(true);
        page.setFitToHeight(true);
        page.getStyleClass().add("history-scroll");
        return page;
    }

    /** Sets up the columns. */
    private void buildTable() {
        table.setId("profit-table");
        table.setPlaceholder(new Label("No completed sales in this period."));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        column("Barcode", 76, r -> r.barcode().isBlank() ? "–" : r.barcode(), null);
        column("Product name", 145, SalesProfitStore.Row::name, null);
        column("Expected sales", 125, SalesProfitStore.Row::expectedSales, this::money);
        column("Discounts", 90, SalesProfitStore.Row::discounts, this::discount);
        column("Actual sales", 100, SalesProfitStore.Row::actualSales, this::money);
        column("COGS", 75, SalesProfitStore.Row::cogs, this::money);
        column("Expected profit", 128, SalesProfitStore.Row::expectedProfit, this::money);
        column("Actual profit", 100, SalesProfitStore.Row::actualProfit, this::money);
        marginColumn();
        column("Units", 64, SalesProfitStore.Row::units, String::valueOf);
    }

    /** The table of add-ons: how many sold and what they brought in. */
    private void buildAddOnTable() {
        addOns.setId("profit-addons");
        addOns.setPlaceholder(new Label("No add-ons sold in this period."));
        addOns.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        addOns.setMinHeight(200);
        addOns.setPrefHeight(200);
        addOnColumn("Add-on", r -> r.name() + (r.estimated() ? " *" : ""));
        addOnColumn("Sold", r -> String.valueOf(r.units()));
        addOnColumn("Charges", r -> money(r.charges()));
        addOnColumn("Actual sales", r -> money(r.actualSales()));
    }

    /** Adds one column to the add-on table. */
    private void addOnColumn(String title, Function<SalesProfitStore.AddOnRow, String> value) {
        TableColumn<SalesProfitStore.AddOnRow, String> column = new TableColumn<>(title);
        column.setCellValueFactory(v -> new ReadOnlyObjectWrapper<>(value.apply(v.getValue())));
        addOns.getColumns().add(column);
    }

    /** Margin column, green for a profit and red for a loss. */
    private void marginColumn() {
        TableColumn<SalesProfitStore.Row, SalesProfitStore.Row> column =
                new TableColumn<>("Margin");
        column.setPrefWidth(68);
        column.setCellValueFactory(v -> new ReadOnlyObjectWrapper<>(v.getValue()));
        column.setComparator(java.util.Comparator.comparingDouble(SalesProfitStore.Row::margin));
        column.setCellFactory(
                c ->
                        new TableCell<>() {
                            @Override
                            protected void updateItem(SalesProfitStore.Row row, boolean empty) {
                                super.updateItem(row, empty);
                                getStyleClass().removeAll("profit-gain", "profit-loss");
                                if (empty || row == null) {
                                    setText(null);
                                    return;
                                }
                                // Judged on profit, so a loss with no sales (shown as 0%) is still
                                // red.
                                setText(percent(row.margin()));
                                getStyleClass()
                                        .add(
                                                row.actualProfit() < 0
                                                        ? "profit-loss"
                                                        : "profit-gain");
                            }
                        });
        table.getColumns().add(column);
    }

    /** Adds one column. */
    private <T> void column(
            String title,
            double width,
            Function<SalesProfitStore.Row, T> value,
            Function<T, String> format) {
        TableColumn<SalesProfitStore.Row, T> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(v -> new ReadOnlyObjectWrapper<>(value.apply(v.getValue())));
        if (format != null)
            column.setCellFactory(
                    c ->
                            new TableCell<>() {
                                @Override
                                protected void updateItem(T item, boolean empty) {
                                    super.updateItem(item, empty);
                                    setText(empty || item == null ? null : format.apply(item));
                                }
                            });
        table.getColumns().add(column);
    }

    /** Reloads the figures for the chosen dates. */
    private void refresh(ReportDateFilter.Period period) {
        range.setText(period.label());
        List<SalesProfitStore.Row> rows;
        try {
            rows = store.rows(period);
        } catch (Exception ex) {
            ScreenUtil.error("Could not load sales", ex.getMessage());
            return;
        }
        table.getItems().setAll(rows);
        addOns.getItems().setAll(store.addOns(period));
        double expected = rows.stream().mapToDouble(SalesProfitStore.Row::expectedSales).sum();
        double actual = rows.stream().mapToDouble(SalesProfitStore.Row::actualSales).sum();
        double cogs = rows.stream().mapToDouble(SalesProfitStore.Row::cogs).sum();
        var total =
                new SalesProfitStore.Row(
                        "",
                        "",
                        rows.stream().mapToInt(SalesProfitStore.Row::units).sum(),
                        expected,
                        actual,
                        cogs);
        cards.getChildren().clear();
        card(0, "Expected sales", money(expected), "Full price, before any discount", null);
        card(
                1,
                "Discounts",
                discount(total.discounts()),
                percent(expected > 0 ? total.discounts() / expected * 100 : 0)
                        + " of expected sales",
                "profit-discount");
        card(2, "Actual sales", money(actual), "After discounts", null);
        card(3, "COGS", money(cogs), "Cost of the goods sold", null);
        card(4, "Expected profit", money(total.expectedProfit()), "Expected sales − COGS", null);
        card(
                5,
                "Actual profit",
                money(total.actualProfit()),
                "Actual sales − COGS",
                total.actualProfit() < 0 ? "profit-loss" : "profit-gain");
        card(
                6,
                "Margin",
                percent(total.margin()),
                "Actual profit ÷ actual sales",
                total.actualProfit() < 0 ? "profit-loss" : "profit-gain");
        card(7, "Units sold", String.valueOf(total.units()), "Across all products", null);
    }

    /** One summary box. */
    private void card(int index, String title, String value, String note, String valueStyle) {
        Label heading = new Label(title), amount = new Label(value), detail = new Label(note);
        heading.getStyleClass().add("dashboard-muted");
        amount.getStyleClass().add("profit-value");
        detail.getStyleClass().add("profit-note");
        if (valueStyle != null) amount.getStyleClass().add(valueStyle);
        VBox card = new VBox(3, heading, amount, detail);
        card.getStyleClass().add("profit-card");
        card.setId("profit-card-" + index);
        card.setMaxWidth(Double.MAX_VALUE);
        cards.add(card, index % 4, index / 4);
    }

    /** Formats a price, including negative values. */
    private String money(double value) {
        if (Math.abs(value) < 0.005) return app.primaryMoney(0);
        return value < 0 ? "-" + app.primaryMoney(-value) : app.primaryMoney(value);
    }

    /** Formats a discount with a minus sign. */
    private String discount(double value) {
        return value < 0.005 ? money(0) : "-" + app.primaryMoney(value);
    }

    /** Formats a percentage. */
    private static String percent(double value) {
        return (Math.round(value * 100) / 100.0 + "%").replace(".0%", "%");
    }
}

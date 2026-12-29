package edu.csc320.pos.reports;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.Models;
import edu.csc320.pos.common.ReportDateFilter;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.history.EditSalesPage;

import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.*;

import java.sql.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Reports > Dashboard: headline numbers, donut charts and recent tickets for the chosen dates. */
public class DashboardPage {
    private final AppState app;
    private ReportDateFilter.Period period = ReportDateFilter.preset("Today", LocalDate.now());
    private String selection = "Today";
    private final StackPane host = new StackPane();

    /** Keeps the app state. */
    public DashboardPage(AppState app) {
        this.app = app;
    }

    /** A query that returns one number. */
    private double scalar(String sql) throws SQLException {
        try (Statement s = app.db().connection().createStatement();
                ResultSet r = s.executeQuery(sql)) {
            return r.next() ? r.getDouble(1) : 0;
        }
    }

    /** A query that returns name and number pairs, for charts. */
    private Map<String, Double> rows(String sql) throws SQLException {
        Map<String, Double> result = new LinkedHashMap<>();
        try (Statement s = app.db().connection().createStatement();
                ResultSet r = s.executeQuery(sql)) {
            while (r.next()) result.put(r.getString(1), r.getDouble(2));
        }
        return result;
    }

    /** Returns the screen; it is rebuilt when the date changes. */
    public Parent view() {
        host.getChildren().setAll(content());
        return host;
    }

    /** Runs the queries and lays out the dashboard. */
    private Parent content() {
        String day = period.start().toString();
        String paid = "status='COMPLETED' AND " + period.sql("completed_at");
        VBox body = new VBox(12);
        body.setPadding(new Insets(10, 18, 18, 18));
        body.getStyleClass().add("dashboard");
        ScrollPane scroll = new ScrollPane(body);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("history-scroll");
        ReportDateFilter filter =
                new ReportDateFilter(
                        selection,
                        period,
                        chosen -> {
                            period = chosen.period();
                            selection = chosen.getText();
                            host.getChildren().setAll(content());
                        });
        filter.getStyleClass().add("dashboard-date");
        HBox heading = new HBox(12, filter, muted(period.label()));
        heading.setAlignment(Pos.CENTER_LEFT);
        body.getChildren().add(heading);
        try {
            double sales = scalar("SELECT COALESCE(SUM(total),0) FROM orders WHERE " + paid);
            String today = period.sql("COALESCE(completed_at,created_at)");
            int orders = (int) scalar("SELECT COUNT(*) FROM orders WHERE " + today);
            int customers =
                    (int) scalar("SELECT COUNT(DISTINCT customer_id) FROM orders WHERE " + paid);
            int returning =
                    (int)
                            scalar(
                                    "SELECT COUNT(DISTINCT o.customer_id) FROM orders o WHERE "
                                            + paid
                                            + " AND EXISTS(SELECT 1 FROM orders old WHERE"
                                            + " old.customer_id=o.customer_id AND"
                                            + " old.completed_at<'"
                                            + day
                                            + "' AND old.status IN ('COMPLETED','REFUNDED'))");
            body.getChildren()
                    .addAll(
                            responsive(
                                    scroll,
                                    3,
                                    metric(
                                            "Total Sales",
                                            app.primaryMoney(sales),
                                            "Completed sales in selected period"),
                                    metric(
                                            "Total Orders",
                                            Integer.toString(orders),
                                            "All recorded orders in selected period"),
                                    metric(
                                            "Total Customers",
                                            Integer.toString(customers),
                                            (customers - returning)
                                                    + " new · "
                                                    + returning
                                                    + " returning · assigned customers")));
            VBox top = panel("Top Selling Products", "Ranked by quantity sold in selected period");
            Map<String, Double> products =
                    rows(
                            "SELECT i.product_name,SUM(i.quantity) quantity FROM"
                                + " current_order_items i JOIN orders o ON o.id=i.order_id WHERE "
                                    + paid
                                    + " GROUP BY i.product_id,i.product_name ORDER BY quantity DESC"
                                    + " LIMIT 5");
            double maximum = products.values().stream().mapToDouble(v -> v).max().orElse(1);
            if (products.isEmpty())
                top.getChildren().add(muted("No completed sales in this period."));
            products.forEach(
                    (name, quantity) -> {
                        Label label = new Label(name + "  ·  " + quantity.intValue());
                        label.setWrapText(true);
                        ProgressBar bar = new ProgressBar(quantity / maximum);
                        bar.setMaxWidth(Double.MAX_VALUE);
                        top.getChildren().add(new VBox(5, label, bar));
                    });
            VBox hourly =
                    panel(
                            "Sales by Hour",
                            period.start().equals(period.end())
                                    ? "Completed sales using transaction time"
                                    : "Hourly sales summed across all selected days");
            Map<String, Double> hours =
                    rows(
                            "SELECT substr(completed_at,12,2),SUM(total) FROM orders WHERE "
                                    + paid
                                    + " GROUP BY 1 ORDER BY 1");
            CategoryAxis x = new CategoryAxis();
            NumberAxis y = new NumberAxis();
            y.setLabel(app.currencySettings().usdEnabled() ? "USD" : "LBP");
            LineChart<String, Number> chart = new LineChart<>(x, y);
            chart.setAnimated(false);
            chart.setLegendVisible(false);
            chart.setCreateSymbols(false);
            chart.setMinHeight(200);
            chart.setPrefHeight(230);
            XYChart.Series<String, Number> series = new XYChart.Series<>();
            for (int h = 0; h < 24; h++) {
                double amount = hours.getOrDefault(String.format("%02d", h), 0d);
                series.getData()
                        .add(
                                new XYChart.Data<>(
                                        String.format("%02d", h),
                                        app.currencySettings().usdEnabled()
                                                ? amount
                                                : amount * app.currencySettings().usdToLbp()));
            }
            chart.getData().add(series);
            hourly.getChildren().add(chart);
            String busiest =
                    hours.entrySet().stream()
                            .max(Map.Entry.comparingByValue())
                            .map(e -> e.getKey() + ":00 · " + app.primaryMoney(e.getValue()))
                            .orElse("No sales yet");
            hourly.getChildren().add(muted("Busiest hour by sales: " + busiest));
            body.getChildren().add(responsive(scroll, 2, top, hourly));
            Map<String, Double> statuses =
                    rows(
                            "SELECT CASE WHEN status='COMPLETED' THEN 'Completed' WHEN"
                                    + " status='REFUNDED' THEN 'Refunded' WHEN status='VOIDED' THEN"
                                    + " 'Voided' WHEN status='OPEN' AND table_id IS NOT NULL THEN"
                                    + " 'Table Opened' WHEN status='OPEN' THEN 'Held' ELSE status"
                                    + " END,COUNT(*) FROM orders WHERE "
                                    + today
                                    + " GROUP BY 1");
            for (String status : List.of("Completed", "Held", "Table Opened", "Voided", "Refunded"))
                statuses.putIfAbsent(status, 0d);
            // Allocate change against cash tenders, including mixed USD/LBP payments, once per
            // order.
            Map<String, Double> payments =
                    rows(
                            "SELECT method,SUM(net) FROM (SELECT p.method,CAST(p.base_amount AS"
                                + " REAL)-CASE WHEN p.method='CASH' THEN"
                                + " COALESCE(o.change_amount,0)*CAST(p.base_amount AS"
                                + " REAL)/NULLIF((SELECT SUM(CAST(c.base_amount AS REAL)) FROM"
                                + " sale_payments c WHERE c.order_id=o.id AND c.method='CASH'),0)"
                                + " ELSE 0 END net FROM sale_payments p JOIN orders o ON"
                                + " o.id=p.order_id WHERE "
                                    + paid
                                    + " UNION ALL SELECT"
                                    + " COALESCE(payment_method,'CASH'),COALESCE(payment_amount,total)"
                                    + " FROM orders o WHERE "
                                    + paid
                                    + " AND NOT EXISTS(SELECT 1 FROM sale_payments p WHERE"
                                    + " p.order_id=o.id)) GROUP BY method HAVING SUM(net)>0");
            Map<String, Double> services =
                    rows(
                            "SELECT CASE WHEN table_id IS NULL THEN 'Fast Sales' ELSE 'On Premise"
                                    + " (Table)' END,SUM(total) FROM orders WHERE "
                                    + paid
                                    + " GROUP BY 1");
            Map<String, Double> counts =
                    rows(
                            "SELECT CASE WHEN table_id IS NULL THEN 'Fast Sales' ELSE 'On Premise"
                                    + " (Table)' END,COUNT(*) FROM orders WHERE "
                                    + paid
                                    + " GROUP BY 1");
            Map<String, Double> paymentCounts =
                    rows(
                            "SELECT method,COUNT(DISTINCT order_id) FROM (SELECT"
                                    + " p.method,p.order_id FROM sale_payments p JOIN orders o ON"
                                    + " o.id=p.order_id WHERE "
                                    + paid
                                    + " AND CAST(p.base_amount AS REAL)>0 UNION ALL SELECT"
                                    + " COALESCE(payment_method,'CASH'),id FROM orders o WHERE "
                                    + paid
                                    + " AND NOT EXISTS(SELECT 1 FROM sale_payments p WHERE"
                                    + " p.order_id=o.id)) GROUP BY method");
            int paidOrders = (int) scalar("SELECT COUNT(*) FROM orders WHERE " + paid);
            body.getChildren()
                    .add(
                            responsive(
                                    scroll,
                                    3,
                                    donut(
                                            "Order Status",
                                            statuses,
                                            statuses,
                                            false,
                                            Integer.toString(orders),
                                            "Total"),
                                    donut(
                                            "Order Breakdown",
                                            payments,
                                            paymentCounts,
                                            true,
                                            Integer.toString(paidOrders),
                                            "Orders"),
                                    donut(
                                            "Sales by Service",
                                            services,
                                            counts,
                                            true,
                                            app.primaryMoney(sales),
                                            "Total")));
            VBox transactions =
                    panel(
                            "Transactions",
                            "Selected period’s recent tickets · refunds and stock payments excluded"
                                    + " from sales totals");
            Button all = new Button("View All");
            all.setOnAction(e -> app.show(new EditSalesPage(app).view(), "Order History"));
            transactions.getChildren().add(all);
            var recent =
                    app.db().historyData().sales("").stream()
                            .filter(s -> period.contains(s.time().toLocalDate()))
                            .sorted(Comparator.comparing(Models.SaleSummary::time).reversed())
                            .limit(8)
                            .toList();
            if (recent.isEmpty())
                transactions.getChildren().add(muted("No transactions in this period."));
            for (var sale : recent) {
                Button row =
                        new Button(
                                sale.time().format(DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm"))
                                        + "   Ticket #"
                                        + sale.id()
                                        + "   "
                                        + (sale.customer().isBlank() ? "Walk-in" : sale.customer())
                                        + "   ·   "
                                        + app.primaryMoney(sale.total())
                                        + "   ·   "
                                        + sale.status());
                row.setWrapText(true);
                row.setAlignment(Pos.CENTER_LEFT);
                row.setMaxWidth(Double.MAX_VALUE);
                row.setOnAction(
                        e ->
                                new EditSalesPage(app)
                                        .showReceiptOn(
                                                sale, (StackPane) body.getScene().getRoot()));
                transactions.getChildren().add(row);
            }
            body.getChildren().add(transactions);
        } catch (Exception ex) {
            ScreenUtil.error("Could not load Dashboard", ex.getMessage());
        }
        return scroll;
    }

    /** Grey secondary text. */
    private Label muted(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().add("dashboard-muted");
        return label;
    }

    /** A titled card. */
    private VBox panel(String title, String subtitle) {
        VBox box = ScreenUtil.card(ScreenUtil.heading(title), muted(subtitle));
        box.getStyleClass().add("dashboard-card");
        box.setMinWidth(0);
        return box;
    }

    /** A card showing one big number. */
    private VBox metric(String title, String value, String detail) {
        VBox box = panel(title, detail);
        Label amount = new Label(value);
        amount.getStyleClass().add("report-number");
        amount.setWrapText(true);
        box.getChildren().add(1, amount);
        return box;
    }

    /** A grid that uses fewer columns in a narrow window. */
    private GridPane responsive(ScrollPane scroll, int maximum, Node... nodes) {
        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(16);
        grid.setMinWidth(0);
        grid.setMaxWidth(Double.MAX_VALUE);
        grid.getChildren().addAll(nodes);
        double minimum =
                nodes.length > 0 && nodes[0].getStyleClass().contains("dashboard-donut-card")
                        ? 420
                        : 314;
        Runnable arrange =
                () -> {
                    double width = Math.max(1, grid.getWidth());
                    int columns =
                            Math.max(1, Math.min(maximum, (int) ((width + 16) / (minimum + 16))));
                    if (grid.getColumnConstraints().size() != columns) {
                        grid.getColumnConstraints().clear();
                        for (int i = 0; i < columns; i++) {
                            ColumnConstraints column = new ColumnConstraints();
                            column.setPercentWidth(100.0 / columns);
                            column.setMinWidth(0);
                            column.setHgrow(Priority.ALWAYS);
                            grid.getColumnConstraints().add(column);
                        }
                    }
                    for (int i = 0; i < nodes.length; i++) {
                        Region card = (Region) nodes[i];
                        card.setMinWidth(0);
                        card.setPrefWidth(Region.USE_COMPUTED_SIZE);
                        card.setMaxWidth(Double.MAX_VALUE);
                        card.setMaxHeight(Double.MAX_VALUE);
                        GridPane.setColumnIndex(card, i % columns);
                        GridPane.setRowIndex(card, i / columns);
                        GridPane.setFillWidth(card, true);
                        GridPane.setFillHeight(card, true);
                    }
                };
        grid.widthProperty().addListener((o, a, b) -> arrange.run());
        arrange.run();
        return grid;
    }

    /** A ring chart with a value in the middle and a legend. */
    private VBox donut(
            String title,
            Map<String, Double> values,
            Map<String, Double> counts,
            boolean money,
            String centerValue,
            String centerCaption) {
        VBox card =
                panel(
                        title,
                        money
                                ? "Completed sales in selected period"
                                : "Recorded orders in selected period");
        card.getStyleClass().add("dashboard-donut-card");
        double total = values.values().stream().mapToDouble(v -> Math.max(0, v)).sum();
        StackPane plot = new StackPane();
        plot.setMinSize(128, 128);
        plot.setPrefSize(128, 128);
        plot.setMaxSize(128, 128);
        Circle track = new Circle(53);
        track.getStyleClass().add("dashboard-ring");
        track.setFill(null);
        track.setStrokeWidth(16);
        plot.getChildren().add(track);
        VBox legend = new VBox(14);
        legend.setMinWidth(0);
        legend.setAlignment(Pos.CENTER_LEFT);
        double start = 90;
        int index = 0;
        for (var entry : values.entrySet()) {
            double value = entry.getValue();
            int count = counts.getOrDefault(entry.getKey(), 0d).intValue();
            if (count == 0 && value <= 0) continue;
            String color = "dashboard-color-" + (index++ % 5);
            boolean refunded = title.equals("Order Status") && entry.getKey().equals("Refunded");
            if (refunded) color = "dashboard-refunded";
            if (value > 0 && total > 0) {
                double angle = 360 * value / total;
                Arc arc = new Arc(64, 64, 53, 53, start, -angle);
                arc.setManaged(false);
                arc.setType(ArcType.OPEN);
                arc.setFill(null);
                arc.setStrokeWidth(16);
                arc.getStyleClass().add(color);
                plot.getChildren().add(arc);
                start -= angle;
            }
            Circle dot = new Circle(4);
            dot.getStyleClass().add(color);
            dot.setStrokeWidth(4);
            String name =
                    switch (entry.getKey()) {
                        case "CASH" -> "Cash";
                        case "CARD" -> "Card";
                        default -> entry.getKey();
                    };
            Label label = new Label(name);
            label.setWrapText(true);
            label.setMinWidth(0);
            if (refunded) label.getStyleClass().add("dashboard-refunded");
            Label detail =
                    muted(
                            count
                                    + (count == 1 ? " order" : " orders")
                                    + (money ? " · " + app.primaryMoney(value) : ""));
            VBox text = new VBox(3, label, detail);
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            Label percent =
                    new Label(
                            String.format(
                                    Locale.US, "%.1f%%", total > 0 ? value / total * 100 : 0));
            percent.getStyleClass().add("dashboard-percent");
            percent.setMinWidth(Region.USE_PREF_SIZE);
            HBox row = new HBox(9, new StackPane(dot), text, percent);
            row.setAlignment(Pos.TOP_LEFT);
            legend.getChildren().add(row);
        }
        Label number = new Label(centerValue);
        number.getStyleClass().add("dashboard-donut-number");
        // Scale long currency totals to the hole without truncating the amount.
        StackPane numberBox = new StackPane(number);
        numberBox.setMaxWidth(88);
        number.layoutBoundsProperty()
                .addListener(
                        (o, a, b) -> {
                            double scale = Math.min(1, 88 / Math.max(1, b.getWidth()));
                            number.setScaleX(scale);
                            number.setScaleY(scale);
                        });
        VBox center = new VBox(3, numberBox, muted(centerCaption));
        center.setAlignment(Pos.CENTER);
        center.setMouseTransparent(true);
        plot.getChildren().add(center);
        if (legend.getChildren().isEmpty())
            legend.getChildren().add(muted("No activity in this period."));
        HBox content = new HBox(16, plot, legend);
        content.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(legend, Priority.ALWAYS);
        VBox.setVgrow(content, Priority.ALWAYS);
        card.getChildren().add(content);
        return card;
    }
}

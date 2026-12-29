package edu.csc320.pos.reports;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;

import javafx.collections.*;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** The Reports screen: four tabs (Dashboard, Sales profit, Transactions, Current stock). */
public class ReportsPage {
    private final AppState app;

    /** Keeps the app state. */
    public ReportsPage(AppState app) {
        this.app = app;
    }

    /** Builds the tab buttons and shows the chosen report. */
    public Parent view() {
        StackPane content = new StackPane();
        HBox navigation = new HBox(8);
        String[] names = {"Dashboard", "Sales profit", "Transactions", "Current stock"};
        java.util.List<java.util.function.Supplier<javafx.scene.Node>> pages =
                java.util.List.of(
                        () -> new DashboardPage(app).view(),
                        () -> new SalesProfitPage(app).view(),
                        () -> new TransactionsPage(app).view(),
                        () -> new CurrentStockPage(app).view());
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            Button button = new Button(names[i]);
            button.getStyleClass().add("section-tab");
            button.setOnAction(
                    e -> {
                        navigation
                                .getChildren()
                                .forEach(n -> n.getStyleClass().remove("section-active"));
                        button.getStyleClass().add("section-active");
                        content.getChildren().setAll(pages.get(index).get());
                    });
            navigation.getChildren().add(button);
        }
        navigation.getStyleClass().add("section-navigation");
        ((Button) navigation.getChildren().get(0)).fire();
        VBox body = new VBox(navigation, content);
        VBox.setVgrow(content, Priority.ALWAYS);
        return ScreenUtil.shell(app, "Reports", body);
    }

    /** Old helper. Not used by the current screen. */
    private Tab tab(String name, javafx.scene.Node content) {
        Tab t = new Tab(name, content);
        t.setClosable(false);
        return t;
    }

    /** Old summary report. Not used by the current screen. */
    private VBox overview() {
        double sales = app.db().cashData().completedSalesToday(),
                refunds = app.db().cashData().refundsToday();
        VBox b =
                new VBox(
                        16,
                        ScreenUtil.heading("Today's results"),
                        ScreenUtil.card(new Label("Completed sales"), big(money(sales))),
                        ScreenUtil.card(new Label("Refunds"), big(money(refunds))),
                        ScreenUtil.card(new Label("Net sales"), big(money(sales - refunds))));
        b.setPadding(new Insets(20));
        return b;
    }

    /** Old large number label. Not used by the current screen. */
    private Label big(String s) {
        Label l = new Label(s);
        l.getStyleClass().add("report-number");
        return l;
    }

    /** Old product chart. Not used by the current screen. */
    private BarChart<String, Number> productReport() {
        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis();
        BarChart<String, Number> chart = new BarChart<>(x, y);
        chart.setTitle("Completed sales by product");
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("Revenue");
        for (ProductSales p : app.db().historyData().productSales())
            series.getData().add(new XYChart.Data<>(p.product(), p.total()));
        chart.getData().add(series);
        return chart;
    }

    /** Old sales table. Not used by the current screen. */
    private TableView<SaleSummary> transactions() {
        TableView<SaleSummary> t = new TableView<>();
        TableColumn<SaleSummary, String> id = new TableColumn<>("Receipt");
        id.setCellValueFactory(
                v -> new javafx.beans.property.SimpleStringProperty("#" + v.getValue().id()));
        TableColumn<SaleSummary, String> date = new TableColumn<>("Date");
        date.setCellValueFactory(
                v ->
                        new javafx.beans.property.SimpleStringProperty(
                                v.getValue().time().toString().replace('T', ' ')));
        TableColumn<SaleSummary, String> total = new TableColumn<>("Total");
        total.getStyleClass().add("column-number");
        total.setCellValueFactory(
                v -> new javafx.beans.property.SimpleStringProperty(money(v.getValue().total())));
        TableColumn<SaleSummary, String> status = new TableColumn<>("Status");
        status.setCellValueFactory(
                v -> new javafx.beans.property.SimpleStringProperty(v.getValue().status()));
        t.getColumns().addAll(id, date, total, status);
        t.setItems(FXCollections.observableArrayList(app.db().historyData().sales("")));
        return t;
    }

    /** Old refunds table. Not used by the current screen. */
    private TableView<SaleSummary> refunds() {
        TableView<SaleSummary> t = transactions();
        t.setItems(
                FXCollections.observableArrayList(
                        app.db().historyData().sales("").stream()
                                .filter(s -> s.status().equals("REFUNDED"))
                                .toList()));
        return t;
    }

    /** Formats a price. */
    private String money(double n) {
        return app.primaryMoney(n);
    }
}

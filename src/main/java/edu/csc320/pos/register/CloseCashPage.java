package edu.csc320.pos.register;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;

import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.util.*;

/**
 * Close Cash: totals of the open register, sales by payment, category and product, and closing it.
 */
public class CloseCashPage {
    private final AppState app;
    private final RegisterStore store;

    /** Keeps the app state and register data. */
    public CloseCashPage(AppState app) {
        this.app = app;
        store = app.db().registers();
    }

    /** Shows the open register. */
    public Parent view() {
        return view(store.active().number());
    }

    /** Shows any register by number (closed ones are read-only). */
    public Parent view(int number) {
        var session = store.session(number);
        var summary = store.summary(number);
        VBox details =
                ScreenUtil.card(
                        ScreenUtil.heading("Register " + number),
                        new Label("Opening Date: " + session.openedAt().replace('T', ' ')));
        details.getChildren()
                .add(
                        new Label(
                                "Opening cash: "
                                        + app.usd(session.openingUsd())
                                        + " · "
                                        + app.lbp(session.openingLbp())));
        ComboBox<Integer> previous = new ComboBox<>();
        previous.setPromptText("Previous registers");
        previous.setMinWidth(260);
        previous.setConverter(
                new javafx.util.StringConverter<Integer>() {
                    @Override
                    public String toString(Integer register) {
                        return register == null ? "" : registerLabel(register);
                    }

                    @Override
                    public Integer fromString(String text) {
                        return null;
                    }
                });
        try {
            previous.getItems().setAll(store.closedRegisters());
        } catch (Exception ex) {
            ScreenUtil.error("Register error", ex.getMessage());
        }
        previous.setOnAction(
                e -> {
                    if (previous.getValue() != null)
                        try {
                            app.show(
                                    new CloseCashPage(app).view(previous.getValue()), "Close Cash");
                        } catch (Exception ex) {
                            ScreenUtil.error("Register error", ex.getMessage());
                        }
                });
        Button current = new Button("Active Register");
        current.setOnAction(e -> app.show(new CloseCashPage(app).view(), "Close Cash"));
        details.getChildren().add(new HBox(8, previous, current));
        var payments = amountTable("Payment", paymentRows(summary));
        var taxes = amountTable("Tax", List.of(new RegisterStore.AmountRow("Standard Tax", 0)));
        Button print = ScreenUtil.primary("Print"), close = ScreenUtil.primary("Close Cash");
        print.setOnAction(e -> report(number));
        close.setDisable(session.closedAt() != null);
        close.setOnAction(
                e ->
                        ScreenUtil.confirmInApp(
                                "Close register?",
                                "Close Register "
                                        + number
                                        + " and open Register "
                                        + (number + 1)
                                        + "?",
                                "Close Cash",
                                () -> {
                                    try {
                                        store.close(app.user());
                                        app.show(new CloseCashPage(app).view(), "Close Cash");
                                    } catch (Exception ex) {
                                        ScreenUtil.error("Register error", ex.getMessage());
                                    }
                                }));
        HBox buttons = new HBox(10, print, close);
        VBox left =
                new VBox(
                        12,
                        details,
                        section("Payment details", payments),
                        section("Tax summary", taxes));
        Button users = ScreenUtil.primary("User Wise Details");
        users.setMaxWidth(Double.MAX_VALUE);
        users.setOnAction(
                e -> app.show(new UserWiseDetailsPage(app).view(number), "User Wise Details"));
        VBox middle =
                new VBox(
                        10,
                        users,
                        metric(
                                "Transactions",
                                summary.transactionsIn() + summary.transactionsOut()),
                        metric("Transactions IN", summary.transactionsIn()),
                        metric("Transactions OUT", summary.transactionsOut()),
                        metric("Sales", summary.sales()),
                        metric("Taxes", money(0)),
                        metric("Total", money(summary.total())),
                        metric("Cash in Hand", app.usd(summary.cashUsd())),
                        metric("Ticket Line Voids", summary.lineVoids()));
        // Same card style as the boxes on both sides.
        middle.getStyleClass().addAll("card", "register-summary");
        VBox right =
                new VBox(
                        12,
                        section(
                                "Sales by category",
                                amountTable("Category", store.categories(number))),
                        section("Sales by product", productTable(store.products(number))));
        HBox columns = new HBox(16, left, middle, right);
        columns.setPadding(new Insets(20, 20, 12, 20));
        for (VBox box : List.of(left, middle, right)) {
            HBox.setHgrow(box, Priority.ALWAYS);
            box.setMaxWidth(Double.MAX_VALUE);
            box.setMinWidth(box == right ? 280 : 230);
        }
        // The last box of each side column grows, so all three columns end on the same line.
        for (VBox box : List.of(left, right))
            VBox.setVgrow(box.getChildren().get(box.getChildren().size() - 1), Priority.ALWAYS);
        buttons.setPadding(new Insets(0, 20, 20, 20));
        ScrollPane scroll = new ScrollPane(new VBox(columns, buttons));
        scroll.setFitToWidth(true);
        return ScreenUtil.shell(app, "Close Cash", scroll);
    }

    /** Name in the previous registers list, such as "Register #1 (date)". */
    private String registerLabel(int number) {
        var opened = java.time.LocalDateTime.parse(store.session(number).openedAt());
        return "Register #"
                + number
                + " ("
                + opened.format(
                        java.time.format.DateTimeFormatter.ofPattern(
                                "MMM d, yyyy", java.util.Locale.ENGLISH))
                + ")";
    }

    /** Rows of the payments table. */
    private List<RegisterStore.AmountRow> paymentRows(RegisterStore.Summary s) {
        return List.of(
                        new RegisterStore.AmountRow("Cash", s.cashSales()),
                        new RegisterStore.AmountRow("Card", s.cardSales()),
                        new RegisterStore.AmountRow("Refund", -s.refunds()),
                        new RegisterStore.AmountRow("Stock Payments IN", s.stockIn()),
                        new RegisterStore.AmountRow("Stock Payments OUT", -s.stockOut()))
                .stream()
                .filter(row -> Math.abs(row.amount()) > 0.000001)
                .toList();
    }

    /** A "title ... value" row. */
    private HBox metric(String title, Object value) {
        Label a = new Label(title), b = new Label(String.valueOf(value));
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox row = new HBox(12, a, gap, b);
        row.getStyleClass().add("register-metric");
        return row;
    }

    /** A card with a heading and a table. */
    private VBox section(String title, TableView<?> table) {
        return ScreenUtil.card(ScreenUtil.heading(title), table);
    }

    /** Table of names and amounts. */
    private TableView<RegisterStore.AmountRow> amountTable(
            String first, List<RegisterStore.AmountRow> values) {
        TableView<RegisterStore.AmountRow> t = new TableView<>();
        TableColumn<RegisterStore.AmountRow, String> name = new TableColumn<>(first),
                amount = new TableColumn<>("Amount");
        name.setCellValueFactory(v -> new SimpleStringProperty(v.getValue().name()));
        amount.setCellValueFactory(v -> new SimpleStringProperty(money(v.getValue().amount())));
        name.setPrefWidth(180);
        amount.setPrefWidth(130);
        t.getColumns().addAll(name, amount);
        t.getItems().setAll(values);
        t.setPrefHeight(Math.max(130, Math.min(290, values.size() * 40 + 35)));
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        return t;
    }

    /** Table of products, quantities and amounts. */
    private TableView<RegisterStore.ProductRow> productTable(
            List<RegisterStore.ProductRow> values) {
        TableView<RegisterStore.ProductRow> t = new TableView<>();
        TableColumn<RegisterStore.ProductRow, String> name = new TableColumn<>("Product Name"),
                qty = new TableColumn<>("QTY"),
                amount = new TableColumn<>("Amount");
        name.setCellValueFactory(v -> new SimpleStringProperty(v.getValue().name()));
        qty.setCellValueFactory(
                v -> new SimpleStringProperty(Integer.toString(v.getValue().quantity())));
        amount.setCellValueFactory(v -> new SimpleStringProperty(money(v.getValue().amount())));
        name.setPrefWidth(180);
        qty.setPrefWidth(65);
        amount.setPrefWidth(110);
        t.getColumns().addAll(name, qty, amount);
        t.getItems().setAll(values);
        t.setPrefHeight(300);
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        return t;
    }

    /** Formats a price. */
    private String money(double n) {
        return app.primaryMoney(n);
    }

    /** Builds the register report and prints it. */
    private void report(int number) {
        var s = store.session(number);
        var z = store.summary(number);
        StringBuilder b =
                new StringBuilder(
                        app.db().settings().setting("restaurant_name")
                                + " · Register "
                                + number
                                + "\nOpened: "
                                + s.openedAt()
                                + "\nClosed: "
                                + (s.closedAt() == null ? "Open" : s.closedAt())
                                + "\n\n");
        for (var row : paymentRows(z))
            b.append(row.name()).append(": ").append(money(row.amount())).append('\n');
        b.append("\nSales: ")
                .append(z.sales())
                .append("\nTransactions IN: ")
                .append(z.transactionsIn())
                .append("\nTransactions OUT: ")
                .append(z.transactionsOut())
                .append("\nTotal: ")
                .append(money(z.total()))
                .append("\nCash USD: ")
                .append(app.usd(z.cashUsd()))
                .append("\nCash LBP: ")
                .append(app.lbp(z.cashLbp()))
                .append("\nTicket Line Voids: ")
                .append(z.lineVoids())
                .append("\n\nCategories\n");
        for (var row : store.categories(number))
            b.append(row.name()).append("  ").append(money(row.amount())).append('\n');
        b.append("\nProducts\n");
        for (var row : store.products(number))
            b.append(row.name())
                    .append(" ×")
                    .append(row.quantity())
                    .append("  ")
                    .append(money(row.amount()))
                    .append('\n');
        TextArea text = new TextArea(b.toString());
        text.setEditable(false);
        text.setPrefSize(650, 600);
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Register report");
        dialog.getDialogPane().setContent(text);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();
    }
}

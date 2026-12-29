package edu.csc320.pos.reports;

import static edu.csc320.pos.reports.TransactionsStore.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ReportDateFilter;
import edu.csc320.pos.common.ScreenUtil;

import javafx.geometry.*;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** Reports > Transactions: every ticket with filters, totals and expandable lines. */
public final class TransactionsPage {
    private final AppState app;
    private final TransactionsStore store;
    private final VBox table = new VBox();
    private final FlowPane cards = new FlowPane(12, 12);
    private final Label dates = new Label();
    private final TextField search = new TextField();
    private Runnable pinHeader = () -> {};
    private ReportDateFilter.Period period = ReportDateFilter.preset("Today", LocalDate.now());

    /** Keeps the app state and report data. */
    public TransactionsPage(AppState app) {
        this.app = app;
        store = new TransactionsStore(app.db().connection());
    }

    /** Builds the filters and the list with fixed column titles. */
    public Parent view() {
        search.setPromptText("Name, phone or ticket #");
        search.setPrefWidth(250);
        ReportDateFilter date =
                new ReportDateFilter(
                        "Today",
                        period,
                        f -> {
                            period = f.period();
                            refresh();
                        },
                        new String[] {
                            "Today", "Yesterday", "This Month", "This Year", "Custom Date Range"
                        });
        date.getStyleClass().add("transactions-date");
        FlowPane filters = new FlowPane(12, 10, search, date, dates);
        filters.setRowValignment(VPos.CENTER);
        ScrollPane tableScroll = new ScrollPane(table);
        tableScroll.setFitToWidth(true);
        tableScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.ALWAYS);
        tableScroll.setMinWidth(0);
        tableScroll.getStyleClass().add("history-scroll");
        dates.getStyleClass().add("dashboard-muted");
        VBox body = new VBox(12, filters, cards, tableScroll);
        body.setPadding(new Insets(10, 18, 18, 18));
        body.setMinWidth(0);
        table.setMinWidth(1720);
        cards.prefWrapLengthProperty().bind(body.widthProperty().subtract(36));
        ScrollPane scroll = new ScrollPane(body);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("history-scroll");
        // Only the page scrolls vertically; the column titles stay at the top once the table
        // reaches it.
        pinHeader =
                () -> {
                    if (table.getChildren().isEmpty()) return;
                    var header = (Region) table.getChildren().getFirst();
                    double scrolled =
                            Math.max(0, body.getHeight() - scroll.getViewportBounds().getHeight())
                                    * scroll.getVvalue();
                    double past = scrolled - tableScroll.getBoundsInParent().getMinY();
                    header.setTranslateY(
                            Math.max(0, Math.min(past, table.getHeight() - header.getHeight())));
                };
        scroll.vvalueProperty().addListener((o, a, b) -> pinHeader.run());
        scroll.viewportBoundsProperty().addListener((o, a, b) -> pinHeader.run());
        body.heightProperty().addListener((o, a, b) -> pinHeader.run());
        tableScroll.boundsInParentProperty().addListener((o, a, b) -> pinHeader.run());
        search.textProperty().addListener((o, a, b) -> refresh());
        refresh();
        return scroll;
    }

    /** The chosen id, or null for "All". */
    private Integer selectedPerson(ComboBox<Choice> box) {
        return box.getValue() == null || box.getValue().id() == -1 ? null : box.getValue().id();
    }

    /** Reloads with the current filters. */
    private void refresh() {
        dates.setText(period.label());
        try {
            var rows =
                    store.rows(
                            new Filter(
                                    period, search.getText().trim(), null, null, null, null, null));
            renderRows(rows);
            Summary summary = TransactionsStore.summarize(rows);
            cards.getChildren()
                    .setAll(
                            card(
                                    "Transactions",
                                    Long.toString(summary.count()),
                                    "Completed orders"),
                            card(
                                    "Net sales",
                                    money(summary.sales()),
                                    "After discounts, excluding tax"),
                            card(
                                    "Gross sales",
                                    money(summary.sales()),
                                    "After discounts, including tax"),
                            card("Tax", money(0), "No tax recorded"),
                            card(
                                    "Average order value",
                                    money(summary.average()),
                                    "Net sales ÷ completed orders"),
                            card(
                                    "Discounts",
                                    money(summary.discounts()),
                                    "Completed order discounts"),
                            card(
                                    "Total charged",
                                    money(summary.sales()),
                                    "Completed orders after discounts"));
        } catch (Exception ex) {
            table.getChildren().clear();
            cards.getChildren().clear();
            ScreenUtil.error("Could not load transactions", ex.getMessage());
        }
    }

    /** One summary box. */
    private VBox card(String title, String value, String detail) {
        Label amount = new Label(value);
        amount.getStyleClass().add("report-number");
        amount.setWrapText(true);
        VBox card = ScreenUtil.card(new Label(title), amount, muted(detail));
        card.getStyleClass().add("dashboard-card");
        card.setPrefWidth(230);
        card.setMinWidth(0);
        return card;
    }

    private static final double[] WIDTHS = {
        220, 165, 120, 115, 185, 150, 120, 70, 130, 100, 130, 130
    };

    /** One row of the list, or the title row. */
    private HBox cells(String[] values, boolean header) {
        HBox line = new HBox();
        line.setAlignment(Pos.CENTER_LEFT);
        line.getStyleClass().add(header ? "transactions-table-header" : "transactions-table-row");
        if (header) line.setViewOrder(-1);
        for (int i = 0; i < values.length; i++) {
            Label label = new Label(values[i]);
            label.setWrapText(true);
            if (!header && (i == 1 || i == 2 || i == 6))
                label.getStyleClass().add("transactions-badge");
            StackPane cell = new StackPane(label);
            cell.setAlignment(Pos.CENTER_LEFT);
            cell.setPadding(new Insets(10));
            cell.setMinWidth(WIDTHS[i]);
            cell.setPrefWidth(WIDTHS[i]);
            line.getChildren().add(cell);
        }
        return line;
    }

    /** Draws the title row and ticket rows. */
    private void renderRows(java.util.List<Row> rows) {
        table.getChildren()
                .setAll(
                        cells(
                                new String[] {
                                    "Date ↓",
                                    "Type",
                                    "Status",
                                    "Number",
                                    "Customer",
                                    "Staff",
                                    "Payment",
                                    "Items",
                                    "Net",
                                    "Tax",
                                    "Gross",
                                    "Total"
                                },
                                true));
        javafx.application.Platform.runLater(pinHeader);
        if (rows.isEmpty()) {
            table.getChildren().add(muted("No transactions match these filters."));
            return;
        }
        for (Row row : rows) {
            var sale = row.sale();
            HBox line =
                    cells(
                            new String[] {
                                "",
                                sale.tableName().equals("Fast Sale")
                                        ? "Fast Sales"
                                        : "On Premise (Table)",
                                display(sale.status()),
                                "Ticket #" + sale.id(),
                                (sale.customer().isBlank() ? "Walk-in" : sale.customer())
                                        + (row.phone().isBlank() ? "" : "\n" + row.phone()),
                                sale.cashier(),
                                display(row.payment()),
                                Integer.toString(row.items()),
                                money(sale.total()),
                                money(0),
                                money(sale.total()),
                                money(sale.total())
                            },
                            false);
            Button arrow = new Button("›");
            arrow.setAccessibleText("Expand receipt items for ticket " + sale.id());
            Label date =
                    new Label(sale.time().format(DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm")));
            HBox dateCell = new HBox(8, arrow, date);
            dateCell.setAlignment(Pos.CENTER_LEFT);
            ((StackPane) line.getChildren().getFirst()).getChildren().setAll(dateCell);
            VBox details = new VBox(8);
            details.setVisible(false);
            details.setManaged(false);
            details.getStyleClass().add("transactions-details");
            details.setPadding(new Insets(16, 28, 16, 48));
            arrow.setOnAction(
                    e -> {
                        if (details.isVisible()) {
                            details.setVisible(false);
                            details.setManaged(false);
                            arrow.setText("›");
                            return;
                        }
                        details.getChildren().clear();
                        try {
                            GridPane nested = new GridPane();
                            nested.setHgap(24);
                            nested.setVgap(12);
                            String[] titles = {
                                "Code", "Product", "Qty", "Net", "Tax", "Total (incl. tax)"
                            };
                            for (int i = 0; i < titles.length; i++)
                                nested.add(muted(titles[i]), i, 0);
                            int index = 1;
                            boolean estimated = false;
                            for (Item item : store.items(sale.id())) {
                                String[] values = {
                                    item.code() == null ? "—" : item.code(),
                                    item.product(),
                                    Integer.toString(item.quantity()),
                                    money(item.net()),
                                    money(0),
                                    money(item.net())
                                };
                                for (int i = 0; i < values.length; i++) {
                                    Label label = new Label(values[i]);
                                    if (i == 1) label.setMinWidth(300);
                                    nested.add(label, i, index);
                                }
                                index++;
                                // Each add-on of the line, already counted in the line above.
                                for (var addOn : item.addOns()) {
                                    estimated |= addOn.estimated();
                                    nested.add(
                                            muted(
                                                    "    + "
                                                            + addOn.name()
                                                            + (addOn.estimated() ? " *" : "")
                                                            + "  ("
                                                            + money(addOn.price())
                                                            + " each)"),
                                            1,
                                            index);
                                    nested.add(muted(Integer.toString(item.quantity())), 2, index);
                                    nested.add(
                                            muted(money(addOn.price() * item.quantity())),
                                            3,
                                            index);
                                    index++;
                                }
                            }
                            details.getChildren().add(nested);
                            details.getChildren()
                                    .add(
                                            muted(
                                                    "Item amounts include item discounts;"
                                                        + " order-level discounts are reflected in"
                                                        + " the order total. Add-on lines are"
                                                        + " already included in the item above."));
                            if (estimated)
                                details.getChildren()
                                        .add(
                                                muted(
                                                        "* Price not saved with this sale; today's"
                                                                + " price."));
                            if (index == 1)
                                details.getChildren().add(muted("No receipt items recorded."));
                        } catch (Exception ex) {
                            ScreenUtil.error("Could not load receipt items", ex.getMessage());
                            return;
                        }
                        details.setVisible(true);
                        details.setManaged(true);
                        arrow.setText("⌄");
                    });
            table.getChildren().addAll(line, details);
        }
    }

    /** Makes a stored value readable. */
    private static String display(String value) {
        return value.equals("MIXED")
                ? "Cash + Card"
                : value.substring(0, 1) + value.substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    /** Grey secondary text. */
    private Label muted(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().add("dashboard-muted");
        return label;
    }

    /** Formats a price. */
    private String money(double amount) {
        return app.primaryMoney(amount);
    }
}

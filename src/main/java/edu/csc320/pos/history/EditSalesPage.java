package edu.csc320.pos.history;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.CashPayout;
import edu.csc320.pos.common.PayoutFields;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.database.CheckoutData;
import edu.csc320.pos.database.HistoryData;
import edu.csc320.pos.database.PayoutData;
import edu.csc320.pos.maintenance.MaintenanceStore;
import edu.csc320.pos.stock.CustomizationStore;

import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.print.PrinterJob;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;
import javafx.scene.transform.Scale;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;

/**
 * Order History: past tickets as cards or a table, with search and date filters. Opens receipts,
 * reprints, edits, refunds and voids. Close Cash reuses its table and receipts.
 */
public class EditSalesPage {
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("MMM dd, yyyy · HH:mm", Locale.ENGLISH);
    private static final String RECEIPT =
            "M5 3 H19 V21 L16 19 L13 21 L10 19 L7 21 L5 19 Z M8 7 H16 M8 11 H16 M8 15 H14";
    private final AppState app;
    private final TextField search = new TextField();
    private final ComboBox<String> dateFilter = new ComboBox<>();
    private final DatePicker from = new DatePicker(LocalDate.now().minusDays(6)),
            to = new DatePicker(LocalDate.now());
    private final Label count = new Label();
    private String dateError = "";
    private final TilePane cards = new TilePane(16, 16);
    private final TableView<SaleSummary> table = new TableView<>();
    private final StackPane results = new StackPane();
    private final List<SaleSummary> orders = new ArrayList<>();
    private ScrollPane gridScroll;
    private boolean tableMode;
    private boolean openRowsOnSingleClick;
    private StackPane externalReceiptHost;
    private Runnable externalRefresh;

    /** Keeps the app state. */
    public EditSalesPage(AppState app) {
        this.app = app;
    }

    /** Builds the screen with its filters. */
    public Parent view() {
        search.setId("history-search");
        search.setPromptText("Search order number, customer or table…");
        search.setMaxWidth(Double.MAX_VALUE);
        search.setMinWidth(0);
        dateFilter.setId("history-date-filter");
        dateFilter
                .getItems()
                .setAll(
                        "All Time",
                        "Today",
                        "Yesterday",
                        "Last 7 Days",
                        "Last 30 Days",
                        "Custom Date Range");
        dateFilter.setValue("All Time");
        dateFilter.setMinWidth(160);
        dateFilter.setMaxWidth(210);
        ToggleButton grid =
                toggle(
                        "Grid view",
                        "M3 3 H10 V10 H3 Z M14 3 H21 V10 H14 Z M3 14 H10 V21 H3 Z M14 14 H21 V21"
                                + " H14 Z");
        ToggleButton list = toggle("Table view", "M3 4 H21 V20 H3 Z M3 9 H21 M3 14 H21 M9 4 V20");
        ToggleGroup modes = new ToggleGroup();
        grid.setToggleGroup(modes);
        list.setToggleGroup(modes);
        grid.setSelected(true);
        grid.setOnAction(
                e -> {
                    grid.setSelected(true);
                    tableMode = false;
                    showResults();
                });
        list.setOnAction(
                e -> {
                    list.setSelected(true);
                    tableMode = true;
                    showResults();
                });
        HBox views = new HBox(6, grid, list);
        views.setAlignment(Pos.CENTER_RIGHT);
        HBox toolbar = new HBox(12, search, dateFilter, views);
        HBox.setHgrow(search, Priority.ALWAYS);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        dateFilter.prefWidthProperty().bind(toolbar.widthProperty().multiply(.2));
        from.setId("history-from");
        to.setId("history-to");
        HBox custom = new HBox(10, new Label("From"), from, new Label("To"), to);
        custom.setAlignment(Pos.CENTER_LEFT);
        custom.visibleProperty().bind(dateFilter.valueProperty().isEqualTo("Custom Date Range"));
        custom.managedProperty().bind(custom.visibleProperty());
        cards.setId("history-cards");
        cards.setPadding(new Insets(8));
        cards.setAlignment(Pos.TOP_LEFT);
        cards.setTileAlignment(Pos.TOP_LEFT);
        cards.setPrefTileHeight(220);
        gridScroll = new ScrollPane(cards);
        gridScroll.setFitToWidth(true);
        gridScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        gridScroll.getStyleClass().add("history-scroll");
        cards.prefTileWidthProperty()
                .bind(
                        Bindings.createDoubleBinding(
                                () -> {
                                    // Leave a few pixels for layout rounding so the last column
                                    // never wraps.
                                    double usable =
                                            Math.max(
                                                    1,
                                                    gridScroll.getViewportBounds().getWidth() - 24);
                                    int columns = Math.max(1, (int) ((usable + 16) / (270 + 16)));
                                    return Math.max(
                                            1, Math.floor((usable - (columns - 1) * 16) / columns));
                                },
                                gridScroll.viewportBoundsProperty()));
        buildTable();
        count.getStyleClass().add("history-muted");
        VBox body = new VBox(12, toolbar, custom, count, results);
        body.setPadding(new Insets(18));
        body.getStyleClass().add("history-page");
        VBox.setVgrow(results, Priority.ALWAYS);
        search.textProperty().addListener((o, a, b) -> filter());
        dateFilter.setOnAction(e -> filter());
        from.valueProperty().addListener((o, a, b) -> filter());
        to.valueProperty().addListener((o, a, b) -> filter());
        load();
        return ScreenUtil.shell(app, "Order History", body);
    }

    /** A button for switching between cards and table. */
    private ToggleButton toggle(String title, String path) {
        ToggleButton button = new ToggleButton("", icon(path));
        button.getStyleClass().add("history-view-toggle");
        button.setAccessibleText(title);
        button.setTooltip(new Tooltip(title));
        return button;
    }

    /** Draws an outline icon. */
    private Node icon(String path) {
        SVGPath svg = new SVGPath();
        svg.setContent(path);
        svg.getStyleClass().add("history-icon");
        StackPane frame = new StackPane(svg);
        frame.setMinSize(22, 22);
        frame.setPrefSize(22, 22);
        frame.setMaxSize(22, 22);
        frame.setMouseTransparent(true);
        return frame;
    }

    /** Reads all tickets, newest first. */
    private void load() {
        try {
            orders.clear();
            orders.addAll(app.db().historyData().sales(""));
            orders.sort(
                    Comparator.comparing(SaleSummary::time)
                            .reversed()
                            .thenComparing(Comparator.comparingInt(SaleSummary::id).reversed()));
            filter();
        } catch (Exception ex) {
            ScreenUtil.error(
                    "Order history unavailable",
                    "Could not load order history: " + ex.getMessage());
        }
    }

    /** Applies the search text and date range. */
    private void filter() {
        if (gridScroll == null) return;
        LocalDate today = LocalDate.now(), start = null, end = null;
        String previousError = dateError;
        dateError = "";
        switch (dateFilter.getValue()) {
            case "Today" -> {
                start = today;
                end = today;
            }
            case "Yesterday" -> {
                start = today.minusDays(1);
                end = start;
            }
            case "Last 7 Days" -> {
                start = today.minusDays(6);
                end = today;
            }
            case "Last 30 Days" -> {
                start = today.minusDays(29);
                end = today;
            }
            case "Custom Date Range" -> {
                start = from.getValue();
                end = to.getValue();
                if (start == null || end == null) dateError = "Choose both a start and end date.";
                else if (start.isAfter(end))
                    dateError = "The start date must be on or before the end date.";
            }
            default -> {}
        }
        if (!dateError.isEmpty() && !dateError.equals(previousError))
            ScreenUtil.error("Invalid date range", dateError);
        String query = search.getText().trim().toLowerCase(Locale.ROOT);
        boolean numberOnly = query.startsWith("#");
        if (numberOnly) query = query.substring(1);
        List<SaleSummary> filtered = new ArrayList<>();
        if (dateError.isEmpty())
            for (SaleSummary sale : orders) {
                LocalDate day = sale.time().toLocalDate();
                boolean matches =
                        numberOnly
                                ? Integer.toString(sale.id()).equals(query)
                                : Integer.toString(sale.id()).contains(query)
                                        || sale.customer().toLowerCase(Locale.ROOT).contains(query)
                                        || location(sale).toLowerCase(Locale.ROOT).contains(query);
                if (matches
                        && (start == null || !day.isBefore(start))
                        && (end == null || !day.isAfter(end))) filtered.add(sale);
            }
        table.getItems().setAll(filtered);
        cards.getChildren().clear();
        filtered.forEach(s -> cards.getChildren().add(orderCard(s)));
        count.setText(filtered.size() + " order" + (filtered.size() == 1 ? "" : "s"));
        showResults();
    }

    /** Shows the filtered tickets as cards or as a table. */
    private void showResults() {
        if (tableMode) results.getChildren().setAll(table);
        else if (cards.getChildren().isEmpty()) {
            Label empty =
                    new Label(
                            dateError.isEmpty()
                                    ? "No orders match these filters."
                                    : "Update the date range to show orders.");
            empty.getStyleClass().add("history-empty");
            results.getChildren().setAll(empty);
        } else results.getChildren().setAll(gridScroll);
    }

    /** "Floor · Table" text for a ticket. */
    private String location(SaleSummary sale) {
        return sale.floor().isBlank() ? sale.tableName() : sale.floor() + " · " + sale.tableName();
    }

    /** Readable status: Paid, Refunded or Voided. */
    private String status(SaleSummary sale) {
        return switch (sale.status()) {
            case "COMPLETED" -> "Paid";
            case "REFUNDED" -> "Refunded";
            case "VOIDED" -> "Voided";
            default -> sale.status();
        };
    }

    /** The coloured status label. */
    private Label badge(SaleSummary sale) {
        Label badge = new Label(status(sale));
        badge.getStyleClass()
                .addAll(
                        "history-status",
                        "history-status-" + sale.status().toLowerCase(Locale.ROOT));
        return badge;
    }

    /** One ticket card. */
    private VBox orderCard(SaleSummary sale) {
        Label number = new Label("Order #" + sale.id());
        number.getStyleClass().add("history-order-number");
        HBox heading = new HBox(8, number, spacer(), badge(sale));
        heading.setAlignment(Pos.CENTER_LEFT);
        VBox metadata = new VBox(7, new Label("Cashier: " + sale.cashier()));
        metadata.getStyleClass().add("history-metadata");
        if (!sale.customer().isBlank())
            metadata.getChildren().add(wrapped("Customer: " + sale.customer()));
        metadata.getChildren().addAll(wrapped(location(sale)), wrapped(DATE.format(sale.time())));
        Label total = new Label(app.primaryMoney(sale.total()));
        total.getStyleClass().add("history-order-total");
        Button preview = new Button("", icon(RECEIPT));
        preview.getStyleClass().add("history-receipt-button");
        preview.setAccessibleText("Preview receipt for order " + sale.id());
        preview.setTooltip(new Tooltip("Receipt preview"));
        preview.setOnAction(e -> openReceipt(sale, true));
        preview.setOnMouseClicked(e -> e.consume());
        HBox footer = new HBox(total, spacer(), preview);
        footer.setAlignment(Pos.CENTER_LEFT);
        Region vertical = new Region();
        VBox.setVgrow(vertical, Priority.ALWAYS);
        VBox card = new VBox(8, heading, metadata, vertical, new Separator(), footer);
        card.getStyleClass().add("history-order-card");
        card.setId("order-card-" + sale.id());
        card.prefWidthProperty().bind(cards.prefTileWidthProperty());
        card.setMinWidth(0);
        card.setMaxWidth(Double.MAX_VALUE);
        card.setMinHeight(220);
        card.setPrefHeight(220);
        card.setMaxHeight(220);
        card.setFocusTraversable(true);
        card.setAccessibleText(
                "Order " + sale.id() + ", " + status(sale) + ", " + app.primaryMoney(sale.total()));
        ScreenUtil.addSubtleHover(card);
        card.setOnMouseClicked(
                e -> {
                    if (e.getButton() == MouseButton.PRIMARY) openReceipt(sale, false);
                });
        card.setOnKeyPressed(
                e -> {
                    if (e.getTarget() == card
                            && (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE)) {
                        openReceipt(sale, false);
                        e.consume();
                    }
                });
        return card;
    }

    /** A label that wraps long text. */
    private Label wrapped(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        return label;
    }

    /** Empty space that pushes items apart. */
    private Region spacer() {
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        return space;
    }

    /** Sets up the table columns. */
    private void buildTable() {
        table.setId("history-table");
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("No orders match these filters."));
        column("Order", s -> "#" + s.id(), 90);
        column("Date / time", s -> DATE.format(s.time()), 190);
        column("Cashier", SaleSummary::cashier, 130);
        column("Floor / Table", this::location, 170);
        column("Customer", SaleSummary::customer, 140);
        column("Total", s -> app.primaryMoney(s.total()), 110);
        column("Status", this::status, 100);
        table.setRowFactory(
                t -> {
                    TableRow<SaleSummary> row = new TableRow<>();
                    row.setOnMouseClicked(
                            e -> {
                                if (!row.isEmpty()
                                        && e.getButton() == MouseButton.PRIMARY
                                        && (openRowsOnSingleClick || e.getClickCount() == 2))
                                    openReceipt(row.getItem(), false);
                            });
                    return row;
                });
        table.setOnKeyPressed(
                e -> {
                    if (e.getCode() == KeyCode.ENTER
                            && table.getSelectionModel().getSelectedItem() != null) {
                        openReceipt(table.getSelectionModel().getSelectedItem(), false);
                        e.consume();
                    }
                });
        TableColumn<SaleSummary, SaleSummary> preview = new TableColumn<>("");
        preview.setSortable(false);
        preview.setMinWidth(52);
        preview.setMaxWidth(60);
        preview.setCellValueFactory(
                v -> new javafx.beans.property.ReadOnlyObjectWrapper<>(v.getValue()));
        preview.setCellFactory(
                c ->
                        new TableCell<>() {
                            final Button button = new Button("", icon(RECEIPT));

                            {
                                button.getStyleClass().add("history-receipt-button");
                                button.setAccessibleText("Receipt preview");
                                button.setOnAction(
                                        e -> {
                                            if (getItem() != null) openReceipt(getItem(), true);
                                        });
                                button.setOnMouseClicked(e -> e.consume());
                            }

                            @Override
                            protected void updateItem(SaleSummary s, boolean empty) {
                                super.updateItem(s, empty);
                                setGraphic(empty ? null : button);
                            }
                        });
        table.getColumns().add(preview);
    }

    /** Adds one text column. */
    private void column(String title, Function<SaleSummary, String> value, double width) {
        TableColumn<SaleSummary, String> c = new TableColumn<>(title);
        c.setCellValueFactory(v -> new SimpleStringProperty(value.apply(v.getValue())));
        c.setPrefWidth(width);
        c.getStyleClass().add(title.equals("Total") ? "column-number" : "column-text");
        table.getColumns().add(c);
    }

    /** Shows the receipt panel with its actions. */
    private void openReceipt(SaleSummary sale, boolean preview) {
        StackPane host =
                externalReceiptHost != null
                        ? externalReceiptHost
                        : (StackPane) results.getScene().getRoot();
        if (host.lookup("#history-receipt-overlay") != null) return;
        try {
            List<SaleLine> lines = app.db().historyData().saleLines(sale.id());
            HistoryData.ReceiptTotals totals = app.db().historyData().receiptTotals(sale.id());
            List<CheckoutData.SalePayment> payments =
                    app.db().checkoutData().salePayments(sale.id());
            StackPane overlay = new StackPane();
            overlay.setId("history-receipt-overlay");
            overlay.getStyleClass().add("modal-overlay");
            Label title = ScreenUtil.heading((preview ? "Receipt #" : "Order #") + sale.id());
            Button close = new Button("Close");
            close.setOnAction(e -> host.getChildren().remove(overlay));
            HBox header = new HBox(12, title, spacer(), badge(sale));
            header.setAlignment(Pos.CENTER_LEFT);
            VBox receipt = new VBox(12);
            receipt.getStyleClass().add("history-receipt-content");
            receipt.getChildren()
                    .addAll(
                            wrapped(
                                    DATE.format(sale.time())
                                            + "\nCashier: "
                                            + sale.cashier()
                                            + "\n"
                                            + location(sale)));
            if (!sale.customer().isBlank())
                receipt.getChildren().add(wrapped("Customer: " + sale.customer()));
            receipt.getChildren().add(new Separator());
            try (var p =
                    app.db()
                            .connection()
                            .prepareStatement(
                                    "SELECT method,cash,card,restocked FROM order_reversals WHERE"
                                            + " order_id=?")) {
                p.setInt(1, sale.id());
                try (var r = p.executeQuery()) {
                    if (r.next()) {
                        receipt.getChildren()
                                .add(
                                        wrapped(
                                                "Returned via "
                                                        + r.getString(1)
                                                        + " · Cash "
                                                        + app.usd(r.getDouble(2))
                                                        + " · Card "
                                                        + app.usd(r.getDouble(3))
                                                        + " · "
                                                        + (r.getBoolean(4)
                                                                ? "Items restocked"
                                                                : "Items not restocked")));
                        receipt.getChildren()
                                .addAll(
                                        payoutLines(
                                                sale.id(),
                                                PayoutData.Kind.REFUND,
                                                r.getDouble(2),
                                                "Refund handed out"));
                    }
                }
            }
            for (SaleLine line : lines) {
                Label name = wrapped(line.quantity() + " × " + line.product());
                name.getStyleClass().add("history-line-name");
                HBox top = amountRow(name, app.primaryMoney(line.total()));
                VBox item =
                        new VBox(
                                5, top, muted("Unit price: " + app.primaryMoney(line.unitPrice())));
                if (line.options() != null && !line.options().isBlank())
                    item.getChildren().add(muted("Add-ons: " + line.options()));
                if (line.discount() > 0)
                    item.getChildren()
                            .add(muted("Item discount: −" + app.primaryMoney(line.discount())));
                item.getStyleClass().add("history-receipt-line");
                receipt.getChildren().add(item);
            }
            receipt.getChildren()
                    .addAll(
                            new Separator(),
                            amountRow(new Label("Subtotal"), app.primaryMoney(totals.subtotal())));
            double itemDiscounts = lines.stream().mapToDouble(SaleLine::discount).sum();
            if (itemDiscounts > 0)
                receipt.getChildren()
                        .add(
                                amountRow(
                                        new Label("Item discounts"),
                                        "−" + app.primaryMoney(itemDiscounts)));
            if (totals.discount() > 0)
                receipt.getChildren()
                        .add(
                                amountRow(
                                        new Label("Order discount"),
                                        "−" + app.primaryMoney(totals.discount())));
            HBox total = amountRow(new Label("Total"), app.primaryMoney(sale.total()));
            total.getStyleClass().add("history-receipt-total");
            receipt.getChildren().add(total);
            receipt.getChildren()
                    .addAll(
                            new Separator(),
                            ScreenUtil.heading(
                                    sale.status().equals("COMPLETED")
                                            ? "Payment details"
                                            : "Original payment details"));
            if (payments.isEmpty()) {
                receipt.getChildren()
                        .add(
                                wrapped(
                                        totals.method() == null
                                                ? "Payment method was not recorded for this older"
                                                        + " order."
                                                : "Method: " + totals.method()));
                if (totals.paymentAmount() != null)
                    receipt.getChildren()
                            .add(
                                    amountRow(
                                            new Label("Payment amount (USD base)"),
                                            app.usd(totals.paymentAmount())));
                if (totals.received() != null)
                    receipt.getChildren()
                            .add(
                                    amountRow(
                                            new Label("Cash received (USD base)"),
                                            app.usd(totals.received())));
            } else
                for (CheckoutData.SalePayment payment : payments) {
                    String amount =
                            payment.currency().equals("USD")
                                    ? app.usd(payment.amount().doubleValue())
                                    : String.format(Locale.US, "%,.0f LBP", payment.amount());
                    receipt.getChildren()
                            .add(
                                    amountRow(
                                            new Label(
                                                    payment.method().equals("CASH")
                                                            ? "Cash received"
                                                            : "Card payment"),
                                            amount));
                    if (payment.currency().equals("LBP"))
                        receipt.getChildren()
                                .add(
                                        muted(
                                                "Recorded rate: 1 USD = "
                                                        + String.format(
                                                                Locale.US,
                                                                "%,.2f",
                                                                payment.exchangeRate())
                                                        + " LBP · USD base: "
                                                        + app.usd(
                                                                payment.baseAmount()
                                                                        .doubleValue())));
                }
            if (totals.change() != null)
                receipt.getChildren()
                        .add(amountRow(new Label("Change (USD base)"), app.usd(totals.change())));
            if (totals.change() != null)
                receipt.getChildren()
                        .addAll(
                                payoutLines(
                                        sale.id(),
                                        PayoutData.Kind.CHANGE,
                                        totals.change(),
                                        "Change handed out"));
            ScrollPane scroll = new ScrollPane(receipt);
            scroll.setFitToWidth(true);
            scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            scroll.getStyleClass().add("history-scroll");
            VBox.setVgrow(scroll, Priority.ALWAYS);
            HBox footer = new HBox(10);
            footer.setAlignment(Pos.CENTER_LEFT);
            if (preview) {
                Button details = ScreenUtil.primary("Order Details");
                details.setOnAction(
                        e -> {
                            host.getChildren().remove(overlay);
                            openReceipt(sale, false);
                        });
                Button reprint = new Button("Reprint");
                reprint.setOnAction(e -> reprint(receipt, host, reprint));
                footer.getChildren().addAll(details, reprint);
            } else if (sale.status().equals("COMPLETED")) {
                Button refund = new Button("Refund Sale"), voidButton = new Button("Void Sale");
                refund.getStyleClass().add("danger-button");
                voidButton.getStyleClass().add("danger-button");
                refund.setOnAction(
                        e -> confirmAction(sale, true, host, overlay, refund, voidButton));
                voidButton.setOnAction(
                        e -> confirmAction(sale, false, host, overlay, refund, voidButton));
                footer.getChildren().addAll(refund, voidButton);
                Button edit = new Button("Edit Ticket");
                edit.setOnAction(
                        e -> {
                            host.getChildren().remove(overlay);
                            openTicketEditor(sale, host);
                        });
                footer.getChildren().add(edit);
            }
            footer.getChildren().addAll(spacer(), close);
            VBox modal = ScreenUtil.card(header, scroll, footer);
            modal.getStyleClass().addAll("history-page", "history-receipt-modal");
            modal.setMaxWidth(760);
            modal.setPrefHeight(690);
            modal.maxHeightProperty().bind(host.heightProperty().subtract(48));
            modal.setMinHeight(0);
            overlay.getChildren().add(modal);
            overlay.setOnKeyPressed(
                    e -> {
                        if (e.getCode() == KeyCode.ESCAPE) {
                            host.getChildren().remove(overlay);
                            e.consume();
                        }
                    });
            host.getChildren().add(overlay);
            close.requestFocus();
        } catch (Exception ex) {
            ScreenUtil.error("Receipt unavailable", "Could not open receipt: " + ex.getMessage());
        }
    }

    /** Opens the receipt of an order by id. */
    public void showReceipt(int orderId) {
        orders.stream()
                .filter(s -> s.id() == orderId)
                .findFirst()
                .ifPresent(s -> openReceipt(s, false));
    }

    /** Opens a receipt on top of another screen. */
    public void showReceiptOn(SaleSummary sale, StackPane host) {
        externalReceiptHost = host;
        openReceipt(sale, false);
    }

    /** The ticket table used on the User Wise Details screen. */
    public TableView<SaleSummary> registerTable(StackPane host) {
        return registerTable(host, null);
    }

    /** Same, with something to refresh after a change. */
    public TableView<SaleSummary> registerTable(StackPane host, Runnable refresh) {
        externalReceiptHost = host;
        externalRefresh = refresh;
        openRowsOnSingleClick = true;
        buildTable();
        return table;
    }

    /** A ticket card for the register screens. */
    public VBox registerCard(SaleSummary sale, StackPane host) {
        VBox card = orderCard(sale);
        card.prefWidthProperty().unbind();
        card.setPrefWidth(280);
        card.setOnMouseClicked(
                e -> {
                    if (e.getButton() == MouseButton.PRIMARY) showReceiptOn(sale, host);
                });
        HBox footer = (HBox) card.getChildren().get(4);
        Button preview = (Button) footer.getChildren().get(2);
        preview.setOnAction(
                e -> {
                    externalReceiptHost = host;
                    openReceipt(sale, true);
                });
        return card;
    }

    /** Grey secondary text. */
    private Label muted(String text) {
        Label label = wrapped(text);
        label.getStyleClass().add("history-muted");
        return label;
    }

    /** A "title ... amount" row. */
    private HBox amountRow(Label title, String value) {
        Label amount = new Label(value);
        amount.setMinWidth(Region.USE_PREF_SIZE);
        title.setMinWidth(0);
        title.setWrapText(true);
        HBox row = new HBox(12, title, spacer(), amount);
        row.setAlignment(Pos.TOP_LEFT);
        return row;
    }

    /**
     * The currencies handed out. If they were not recorded, says so and shows the pound equivalent
     * only as an estimate.
     */
    private List<javafx.scene.Node> payoutLines(
            int orderId, PayoutData.Kind kind, double usdDue, String title) {
        var recorded = app.db().payoutData().find(orderId, kind);
        if (recorded != null)
            return List.of(
                    amountRow(
                            new Label(title + " (USD)"),
                            app.usd(recorded.payout().usd().doubleValue())),
                    amountRow(
                            new Label(title + " (LBP)"),
                            String.format(Locale.US, "%,.0f LBP", recorded.payout().lbp())));
        BigDecimal saved = app.db().payoutData().savedRate(orderId);
        BigDecimal rate = saved != null ? saved : currentRate();
        if (!CashPayout.needed(BigDecimal.valueOf(usdDue), rate)) return List.of();
        return List.of(
                wrapped(title + ": currency unknown (not recorded)"),
                muted(
                        String.format(
                                Locale.US,
                                "Estimate only, not a recorded payout: about %,.0f LBP at the %s"
                                        + " rate",
                                usdDue * rate.doubleValue(),
                                saved != null ? "ticket's saved" : "current")));
    }

    /** Today's exchange rate, used only for tickets that did not save one. */
    private BigDecimal currentRate() {
        return BigDecimal.valueOf(app.currencySettings().usdToLbp());
    }

    /** Refund or void: asks for payout method, restock and reason, then confirms. */
    private void confirmAction(
            SaleSummary sale,
            boolean refund,
            StackPane host,
            StackPane overlay,
            Button refundButton,
            Button voidButton) {
        Dialog<ButtonType> choice = new Dialog<>();
        choice.setTitle(refund ? "Refund options" : "Void options");
        choice.initOwner(host.getScene().getWindow());
        choice.getDialogPane().getStylesheets().setAll(host.getScene().getStylesheets());
        ComboBox<String> method = new ComboBox<>();
        method.getItems().addAll("Original methods", "Cash", "Card");
        method.setPromptText("Choose payout method");
        ComboBox<String> stock = new ComboBox<>();
        stock.getItems().addAll("Return items to stock", "Do not restock");
        stock.setPromptText("Choose stock disposition");
        ComboBox<String> reason = new ComboBox<>();
        reason.setId("cancel-reason");
        reason.getItems()
                .addAll(
                        new MaintenanceStore(app.db())
                                .reasons().stream().map(MaintenanceStore.Reason::text).toList());
        reason.setPromptText("Choose a reason");
        VBox fields =
                new VBox(
                        12,
                        new Label("Return the full payment using:"),
                        method,
                        new Label("Inventory:"),
                        stock);
        if (!reason.getItems().isEmpty()) fields.getChildren().addAll(new Label("Reason:"), reason);
        PayoutFields handedOut = new PayoutFields("Cash to hand back", true, true);
        handedOut.setDisable(true);
        fields.getChildren().add(handedOut);
        BigDecimal saved = app.db().payoutData().savedRate(sale.id());
        BigDecimal rate = saved != null ? saved : currentRate();
        if (saved == null)
            fields.getChildren().add(muted("No rate was saved with this ticket; using today's."));
        // The cash part depends on the chosen method, so the boxes follow it.
        double[] cashDue = {0};
        method.valueProperty()
                .addListener(
                        (o, a, chosen) -> {
                            try {
                                cashDue[0] =
                                        new OrderReversalStore(app.db())
                                                .split(sale.id(), chosen)
                                                .cash();
                            } catch (Exception ex) {
                                cashDue[0] = 0;
                                ScreenUtil.error("Choose another method", ex.getMessage());
                            }
                            BigDecimal due =
                                    BigDecimal.valueOf(cashDue[0])
                                            .setScale(6, java.math.RoundingMode.HALF_UP);
                            handedOut.setDisable(!CashPayout.needed(due, rate));
                            handedOut.setDue(due, rate);
                        });
        choice.getDialogPane().setContent(fields);
        choice.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, ButtonType.OK);
        choice.getDialogPane()
                .lookupButton(ButtonType.OK)
                .disableProperty()
                .bind(
                        method.valueProperty()
                                .isNull()
                                .or(stock.valueProperty().isNull())
                                .or(handedOut.validProperty().not())
                                .or(
                                        reason.valueProperty()
                                                .isNull()
                                                .and(
                                                        javafx.beans.binding.Bindings.isNotEmpty(
                                                                reason.getItems()))));
        if (choice.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        CashPayout payout = handedOut.isDisabled() ? null : handedOut.value();
        ScreenUtil.confirmInApp(
                refund ? "Refund order?" : "Void order?",
                (refund ? "Refund order #" : "Void order #")
                        + sale.id()
                        + (refund ? " in full?" : "? The audit record will be preserved.")
                        + (payout == null ? "" : " Hand back " + payout.describe() + "."),
                refund ? "Refund" : "Void",
                () -> {
                    refundButton.setDisable(true);
                    voidButton.setDisable(true);
                    try {
                        new OrderReversalStore(app.db())
                                .reverse(
                                        sale.id(),
                                        refund,
                                        stock.getSelectionModel().getSelectedIndex() == 0,
                                        method.getValue(),
                                        app.user(),
                                        Objects.toString(reason.getValue(), ""),
                                        payout,
                                        rate);
                        host.getChildren().remove(overlay);
                        if (externalRefresh != null) externalRefresh.run();
                        else load();
                        app.db().historyData().sales("").stream()
                                .filter(s -> s.id() == sale.id())
                                .findFirst()
                                .ifPresent(s -> openReceipt(s, false));
                    } catch (Exception ex) {
                        refundButton.setDisable(false);
                        voidButton.setDisable(false);
                        ScreenUtil.error(refund ? "Refund failed" : "Void failed", ex.getMessage());
                    }
                });
    }

    /** Sends the receipt to a printer. */
    private void reprint(VBox receipt, StackPane host, Button button) {
        button.setDisable(true);
        try {
            PrinterJob job = PrinterJob.createPrinterJob();
            if (job == null) {
                ScreenUtil.error(
                        "Printing failed",
                        "No printer is available. The receipt remains open for preview.");
                return;
            }
            if (job.showPrintDialog(host.getScene().getWindow())) {
                receipt.applyCss();
                receipt.layout();
                double width = receipt.getLayoutBounds().getWidth(),
                        height = receipt.getLayoutBounds().getHeight();
                var page = job.getJobSettings().getPageLayout();
                double fit =
                        Math.min(
                                1,
                                Math.min(
                                        page.getPrintableWidth() / Math.max(1, width),
                                        page.getPrintableHeight() / Math.max(1, height)));
                Scale scale = new Scale(fit, fit);
                receipt.getTransforms().add(scale);
                try {
                    if (job.printPage(receipt)) job.endJob();
                    else ScreenUtil.error("Printing failed", "Could not print this receipt.");
                } finally {
                    receipt.getTransforms().remove(scale);
                }
            }
        } catch (Exception ex) {
            ScreenUtil.error("Printing failed", "Could not print this receipt: " + ex.getMessage());
        } finally {
            button.setDisable(false);
        }
    }

    /** Editor for correcting the items of a paid ticket. */
    private void openTicketEditor(SaleSummary sale, StackPane host) {
        try {
            List<CartItem> original = app.db().historyData().ticketCart(sale.id());
            if (original.size() != app.db().historyData().saleLines(sale.id()).size())
                throw new IllegalStateException(
                        "A product on this ticket is no longer available for editing.");
            List<Product> products = new ArrayList<>(app.db().productData().products(true));
            for (CartItem item : original)
                if (products.stream().noneMatch(p -> p.id() == item.product().id()))
                    products.add(item.product());
            StackPane overlay = new StackPane();
            overlay.setId("history-ticket-editor-overlay");
            overlay.getStyleClass().add("modal-overlay");
            VBox rows = new VBox(10);
            List<TicketLineEditor> editors = new ArrayList<>();
            for (CartItem item : original) {
                TicketLineEditor row = new TicketLineEditor(item, products);
                editors.add(row);
                rows.getChildren().add(row.view);
                row.remove.setOnAction(
                        e -> {
                            editors.remove(row);
                            rows.getChildren().remove(row.view);
                        });
            }
            Button add = ScreenUtil.primary("+ Add Product");
            add.setOnAction(
                    e -> {
                        TicketLineEditor row = new TicketLineEditor(null, products);
                        editors.add(row);
                        rows.getChildren().add(row.view);
                        row.remove.setOnAction(
                                action -> {
                                    editors.remove(row);
                                    rows.getChildren().remove(row.view);
                                });
                    });
            TextField orderDiscount =
                    new TextField(
                            String.format(
                                    Locale.US,
                                    "%.2f",
                                    app.db().historyData().receiptTotals(sale.id()).discount()));
            orderDiscount.setPromptText("0.00");
            orderDiscount.setMaxWidth(130);
            HBox discountRow = new HBox(10, new Label("Order discount"), orderDiscount);
            discountRow.setAlignment(Pos.CENTER_LEFT);
            Label note =
                    wrapped(
                            "The corrected total must match the original paid amount ("
                                    + app.primaryMoney(sale.total())
                                    + "). Payments and closed register totals stay unchanged.");
            note.getStyleClass().add("history-muted");
            VBox content = new VBox(12, note, rows, add, discountRow);
            ScrollPane scroll = new ScrollPane(content);
            scroll.setFitToWidth(true);
            scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            scroll.getStyleClass().add("history-scroll");
            VBox.setVgrow(scroll, Priority.ALWAYS);
            Button cancel = new Button("Cancel"), save = ScreenUtil.primary("Save Correction");
            cancel.setOnAction(e -> host.getChildren().remove(overlay));
            save.setOnAction(
                    e -> {
                        try {
                            List<CartItem> corrected = new ArrayList<>();
                            for (TicketLineEditor row : editors) corrected.add(row.item());
                            double discount =
                                    orderDiscount.getText().isBlank()
                                            ? 0
                                            : ScreenUtil.number(
                                                    orderDiscount.getText(), "Order discount");
                            app.db()
                                    .historyData()
                                    .correctPaidTicket(sale.id(), app.user(), corrected, discount);
                            host.getChildren().remove(overlay);
                            if (externalRefresh != null) externalRefresh.run();
                            else load();
                            app.db().historyData().sales("").stream()
                                    .filter(s -> s.id() == sale.id())
                                    .findFirst()
                                    .ifPresent(s -> openReceipt(s, false));
                        } catch (Exception ex) {
                            ScreenUtil.error("Correction not saved", ex.getMessage());
                        }
                    });
            HBox footer = new HBox(10, cancel, spacer(), save);
            footer.setAlignment(Pos.CENTER_LEFT);
            VBox modal =
                    ScreenUtil.card(
                            ScreenUtil.heading("Edit Ticket #" + sale.id()), scroll, footer);
            modal.getStyleClass().addAll("history-page", "history-receipt-modal");
            modal.setMaxWidth(760);
            modal.setPrefHeight(690);
            modal.maxHeightProperty().bind(host.heightProperty().subtract(48));
            modal.setMinHeight(0);
            overlay.getChildren().add(modal);
            overlay.setOnKeyPressed(
                    e -> {
                        if (e.getCode() == KeyCode.ESCAPE) {
                            host.getChildren().remove(overlay);
                            e.consume();
                        }
                    });
            host.getChildren().add(overlay);
        } catch (Exception ex) {
            ScreenUtil.error("Cannot edit ticket", "Could not edit ticket: " + ex.getMessage());
        }
    }

    /** One editable line in the ticket editor: product, quantity, options and discount. */
    private final class TicketLineEditor {
        final VBox view = new VBox(8);
        final ComboBox<Product> product = new ComboBox<>();
        final Spinner<Integer> quantity = new Spinner<>(1, 999, 1);
        final TextField discount = new TextField();
        final Button remove = new Button("Remove");
        final VBox options = new VBox(5);
        final Map<AddOn, CheckBox> choices = new LinkedHashMap<>();
        final CartItem original;

        TicketLineEditor(CartItem original, List<Product> products) {
            this.original = original;
            view.getStyleClass().add("history-receipt-line");
            product.getItems().setAll(products);
            product.setPromptText("Choose product");
            product.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(product, Priority.ALWAYS);
            quantity.setEditable(false);
            quantity.setPrefWidth(95);
            quantity.setMaxWidth(95);
            discount.setPromptText("0.00");
            discount.setPrefWidth(105);
            discount.setMaxWidth(105);
            if (original != null) {
                product.getItems().stream()
                        .filter(p -> p.id() == original.product().id())
                        .findFirst()
                        .ifPresent(product::setValue);
                quantity.getValueFactory().setValue(original.quantity());
                discount.setText(String.format(Locale.US, "%.2f", original.discount()));
            }
            product.valueProperty().addListener((o, a, b) -> buildOptions(b, Set.of()));
            if (product.getValue() != null) {
                Set<String> selected = new HashSet<>();
                for (AddOn option : original.options()) selected.add(option.name());
                buildOptions(product.getValue(), selected);
            }
            remove.getStyleClass().add("danger-button");
            HBox fields = new HBox(8, product, quantity, discount, remove);
            fields.setAlignment(Pos.CENTER_LEFT);
            HBox labels =
                    new HBox(
                            8,
                            new Label("Product"),
                            spacer(),
                            new Label("Quantity"),
                            new Label("Discount"),
                            new Label(""));
            view.getChildren().addAll(labels, fields, options);
        }

        /** Option tick boxes for the chosen product. */
        void buildOptions(Product chosen, Set<String> selected) {
            choices.clear();
            options.getChildren().clear();
            if (chosen == null) return;
            for (AddOn addOn : app.db().addOnData().addOnsForProduct(chosen.id())) {
                CheckBox box = new CheckBox(addOn.name() + "  +" + app.primaryMoney(addOn.price()));
                box.setSelected(selected.contains(addOn.name()));
                choices.put(addOn, box);
                options.getChildren().add(box);
                if (new CustomizationStore(app.db()).group(addOn.groupName()).single())
                    box.selectedProperty()
                            .addListener(
                                    (o, a, b) -> {
                                        if (b)
                                            choices.forEach(
                                                    (other, choice) -> {
                                                        if (other != addOn
                                                                && other.groupName()
                                                                        .equals(addOn.groupName()))
                                                            choice.setSelected(false);
                                                    });
                                    });
            }
            if (original != null && chosen.id() == original.product().id())
                for (AddOn old : original.options())
                    if (choices.keySet().stream().noneMatch(a -> a.name().equals(old.name()))) {
                        CheckBox box = new CheckBox(old.name() + " (saved option)");
                        box.setSelected(true);
                        choices.put(old, box);
                        options.getChildren().add(box);
                    }
        }

        /** Turns the line back into a cart item, checking the input. */
        CartItem item() {
            Product chosen = product.getValue();
            if (chosen == null)
                throw new IllegalArgumentException("Choose a product for every ticket line.");
            int count = quantity.getValue();
            List<AddOn> selected =
                    choices.entrySet().stream()
                            .filter(e -> e.getValue().isSelected())
                            .map(Map.Entry::getKey)
                            .toList();
            CustomizationStore groups = new CustomizationStore(app.db());
            for (String group :
                    choices.keySet().stream()
                            .map(AddOn::groupName)
                            .filter(name -> !name.isBlank())
                            .distinct()
                            .toList()) {
                long selectedCount =
                        selected.stream().filter(a -> a.groupName().equals(group)).count();
                CustomizationStore.Group setting = groups.group(group);
                if (setting.required() && selectedCount == 0)
                    throw new IllegalArgumentException("Choose an option from " + group + ".");
                if (setting.single() && selectedCount > 1)
                    throw new IllegalArgumentException(
                            "Choose only one option from " + group + ".");
            }
            boolean same =
                    original != null
                            && chosen.id() == original.product().id()
                            && selected.size() == original.options().size()
                            && new HashSet<>(selected.stream().map(AddOn::name).toList())
                                    .equals(
                                            new HashSet<>(
                                                    original.options().stream()
                                                            .map(AddOn::name)
                                                            .toList()));
            CartItem item =
                    same
                            ? new CartItem(chosen, count, original.options(), original.unitPrice())
                            : new CartItem(chosen, count, selected);
            double value =
                    discount.getText().isBlank()
                            ? 0
                            : ScreenUtil.number(discount.getText(), "Item discount");
            if (!Double.isFinite(value) || value < 0 || value > item.subtotal())
                throw new IllegalArgumentException("Enter a valid item discount.");
            item.setDiscount(value);
            return item;
        }
    }
}

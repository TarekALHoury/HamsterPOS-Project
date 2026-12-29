package edu.csc320.pos.stock;

import static edu.csc320.pos.common.Models.*;
import static edu.csc320.pos.stock.InventoryStore.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.common.SectionNavigation;
import edu.csc320.pos.sales.CheckoutPage;
import edu.csc320.pos.sales.DiscountDialog;

import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.*;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.scene.layout.*;

import java.util.*;
import java.util.function.Function;

/**
 * Stock > Inventory: build a purchase, return or transfer ticket, hold it or complete it, and look
 * at past tickets.
 */
public class InventoryPage {
    private final AppState app;
    private final InventoryStore store;
    private Ticket ticket = new Ticket();
    private final DatePicker date = new DatePicker();
    private final ComboBox<String> reason = new ComboBox<>();
    private final ComboBox<Named> location = new ComboBox<>(), partner = new ComboBox<>();
    private final Label locationLabel = new Label("Stock Location"),
            partnerLabel = new Label("Supplier"),
            totals = new Label();
    private final TextField document = new TextField(), search = new TextField();
    private final ComboBox<Category> category = new ComboBox<>();
    private final TableView<CartItem> lines = new TableView<>();
    private final TableView<ProductDetails> products = new TableView<>();
    private final Button discount = new Button("Discount");
    private Map<Integer, Integer> quantities = Map.of();
    private final Map<Integer, String> categoryNames = new HashMap<>();
    private boolean loading;

    /** Keeps the app state and inventory data. */
    public InventoryPage(AppState app) {
        this.app = app;
        store = new InventoryStore(app.db());
    }

    /** Builds the ticket form, the ticket lines and the product grid. */
    public Parent view() {
        reason.getItems().setAll(PURCHASE, RETURN, TRANSFER);
        location.getItems().setAll(store.names(true));
        document.setPromptText("Optional reference");
        VBox details =
                new VBox(
                        7,
                        new Label("Date"),
                        date,
                        new Label("Reason"),
                        reason,
                        locationLabel,
                        location,
                        partnerLabel,
                        partner,
                        new Label("Document"),
                        document);
        details.getStyleClass().add("inventory-details");
        details.setPrefWidth(190);
        details.setMinWidth(170);
        for (Control field : List.of(date, reason, location, partner, document))
            field.setMaxWidth(Double.MAX_VALUE);
        reason.setOnAction(
                e -> {
                    if (!loading) {
                        ticket.reason = reason.getValue();
                        if (TRANSFER.equals(ticket.reason)) {
                            ticket.discount = 0;
                            ticket.lines.forEach(l -> l.setDiscount(0));
                        }
                        configurePartner(null);
                        refreshTicket();
                    }
                });
        location.setOnAction(
                e -> {
                    if (!loading) {
                        if (TRANSFER.equals(reason.getValue()))
                            configurePartner(partner.getValue());
                        loadProducts();
                    }
                });
        lines.setEditable(true);
        lines.setId("inventory-ticket");
        lines.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        lines.getColumns().add(column("Product Name", l -> l.product().name()));
        TableColumn<CartItem, String> quantity =
                column("Quantity", l -> Integer.toString(l.quantity()));
        quantity.setCellFactory(TextFieldTableCell.forTableColumn());
        quantity.setOnEditCommit(
                e ->
                        attempt(
                                () -> {
                                    int n = Integer.parseInt(e.getNewValue());
                                    if (n < 1)
                                        throw new IllegalArgumentException(
                                                "Quantity must be a positive whole number.");
                                    e.getRowValue().setQuantity(n);
                                    e.getRowValue().setDiscount(e.getRowValue().discount());
                                    refreshTicket();
                                }));
        TableColumn<CartItem, String> price =
                column("Unit Price", l -> String.format(Locale.US, "%.2f", l.unitPrice()));
        price.setCellFactory(TextFieldTableCell.forTableColumn());
        price.setOnEditCommit(
                e ->
                        attempt(
                                () -> {
                                    double n = Double.parseDouble(e.getNewValue());
                                    if (!Double.isFinite(n) || n < 0)
                                        throw new IllegalArgumentException(
                                                "Unit price cannot be negative.");
                                    CartItem old = e.getRowValue();
                                    int index = ticket.lines.indexOf(old);
                                    ticket.lines.set(
                                            index,
                                            new CartItem(
                                                    old.product(),
                                                    old.quantity(),
                                                    List.of(),
                                                    n,
                                                    old.discount()));
                                    refreshTicket();
                                }));
        lines.getColumns()
                .addAll(quantity, price, column("Total", l -> app.primaryMoney(l.total())));
        lines.setPlaceholder(new Label("Click a product below to add it to this ticket"));
        totals.setWrapText(true);
        totals.getStyleClass().add("inventory-totals");
        Label heading = ScreenUtil.heading("Inventory ticket"),
                help = new Label("Double-click quantity or unit price to edit · Prices in USD");
        help.getStyleClass().add("hint");
        // The form column sets the row height; the table stretches to end level with it.
        lines.setMinSize(340, 0);
        lines.setPrefHeight(0);
        HBox.setHgrow(lines, Priority.ALWAYS);
        Button deleteLine = new Button("Delete Line"),
                deleteTicket = new Button("Delete Ticket"),
                hold = new Button("Hold Ticket"),
                tickets = new Button("Ticket List"),
                history = new Button("Show History"),
                settle = ScreenUtil.primary("Settle");
        deleteLine.setOnAction(
                e -> {
                    CartItem selected = lines.getSelectionModel().getSelectedItem();
                    if (selected != null) {
                        ticket.lines.remove(selected);
                        refreshTicket();
                    }
                });
        deleteTicket.setOnAction(
                e ->
                        ScreenUtil.confirmInApp(
                                "Delete ticket?",
                                "Remove this inventory ticket and its discounts? Stock will not"
                                        + " change.",
                                "Delete",
                                () ->
                                        attempt(
                                                () -> {
                                                    if (ticket.id != 0) store.delete(ticket.id);
                                                    reset();
                                                })));
        hold.setOnAction(
                e ->
                        attempt(
                                () -> {
                                    capture();
                                    store.hold(ticket, app.user());
                                    reset();
                                }));
        tickets.setOnAction(e -> showTickets(false));
        history.setOnAction(e -> showTickets(true));
        discount.setOnAction(
                e -> {
                    if (ticket.lines.isEmpty()) return;
                    DiscountDialog.show(
                            app,
                            lines.getSelectionModel().getSelectedItem(),
                            () -> ticket.subtotal() - ticket.itemDiscounts(),
                            v -> ticket.discount = v,
                            this::refreshTicket);
                });
        settle.setOnAction(e -> attempt(this::settle));
        VBox actions =
                new VBox(8, deleteLine, deleteTicket, hold, tickets, history, discount, settle);
        actions.setPrefWidth(145);
        actions.setMinWidth(130);
        deleteLine.getStyleClass().add("inventory-destructive");
        deleteTicket.getStyleClass().add("inventory-destructive");
        for (javafx.scene.Node node : actions.getChildren()) {
            Button b = (Button) node;
            b.setMaxWidth(Double.MAX_VALUE);
            b.setMinHeight(38);
            ScreenUtil.addSubtleHover(b);
        }
        HBox top = new HBox(14, details, lines, actions);
        top.setMinHeight(Region.USE_PREF_SIZE);
        top.setMaxHeight(Region.USE_PREF_SIZE);
        VBox ticketArea = new VBox(8, heading, help, top, totals);
        search.setPromptText("Search products or barcode…");
        search.setId("inventory-search");
        HBox.setHgrow(search, Priority.ALWAYS);
        category.getItems().add(new Category(0, "All Categories", true));
        category.getItems().addAll(app.db().categoryData().categories(false));
        category.getSelectionModel().selectFirst();
        category.setPrefWidth(230);
        category.getItems().forEach(c -> categoryNames.put(c.id(), c.name()));
        search.textProperty().addListener((o, a, b) -> loadProducts());
        category.setOnAction(e -> loadProducts());
        products.setId("inventory-products");
        products.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        products.setPrefHeight(300);
        products.setMinHeight(240);
        VBox.setVgrow(products, Priority.ALWAYS);
        products.getColumns()
                .addAll(
                        column("Barcode", ProductDetails::barcode),
                        column("Product Name", ProductDetails::name),
                        column("Category", p -> categoryNames.getOrDefault(p.categoryId(), "")),
                        column("Stock", p -> Integer.toString(quantities.getOrDefault(p.id(), 0))),
                        column("Buy Price", p -> app.primaryMoney(p.costPrice())),
                        column("Sell Price", p -> app.primaryMoney(p.price())));
        products.setRowFactory(
                table -> {
                    TableRow<ProductDetails> row = new TableRow<>();
                    row.setOnMouseClicked(
                            e -> {
                                if (!row.isEmpty()
                                        && e.getButton() == javafx.scene.input.MouseButton.PRIMARY)
                                    add(row.getItem());
                            });
                    return row;
                });
        VBox body =
                new VBox(
                        14,
                        new StockPage(app).managementButtons(),
                        ticketArea,
                        new Separator(),
                        new HBox(12, search, category),
                        products);
        body.setPadding(new Insets(18));
        body.getStyleClass().add("inventory-page");
        ScrollPane responsive = new ScrollPane(body);
        responsive.setFitToWidth(true);
        responsive.setFitToHeight(true);
        reset();
        return SectionNavigation.stock(app, "Inventory", responsive);
    }

    /** Creates a text column for a table. */
    private static <T> TableColumn<T, String> column(String name, Function<T, String> value) {
        TableColumn<T, String> c = new TableColumn<>(name);
        c.setCellValueFactory(v -> new SimpleStringProperty(value.apply(v.getValue())));
        c.setMinWidth(70);
        c.setPrefWidth(name.equals("Product Name") || name.equals("Product") ? 280 : 110);
        c.getStyleClass()
                .add(
                        switch (name) {
                            case "Quantity", "Stock" -> "column-center";
                            case "Buy Price",
                                    "Sell Price",
                                    "Unit Price",
                                    "Total",
                                    "Amount",
                                    "Discount" ->
                                    "column-number";
                            default -> "column-text";
                        });
        if (name.equals("Stock"))
            c.setCellFactory(
                    col ->
                            new TableCell<>() {
                                @Override
                                protected void updateItem(String item, boolean empty) {
                                    super.updateItem(item, empty);
                                    setText(empty ? null : item);
                                    setGraphic(null);
                                    pseudoClassStateChanged(
                                            javafx.css.PseudoClass.getPseudoClass("zero-stock"),
                                            !empty && item != null && Integer.parseInt(item) <= 0);
                                }
                            });
        return c;
    }

    /** Runs an action and shows an error popup if it fails. */
    private void attempt(Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            ScreenUtil.error(
                    "Inventory error", e.getMessage() == null ? "Invalid value." : e.getMessage());
            lines.refresh();
        }
    }

    /** Shows "Supplier" or "To Location" depending on the reason. */
    private void configurePartner(Named previous) {
        boolean transfer = TRANSFER.equals(reason.getValue());
        locationLabel.setText(transfer ? "From Location" : "Stock Location");
        partnerLabel.setText(transfer ? "To Location" : "Supplier");
        List<Named> options = store.names(transfer);
        if (transfer && location.getValue() != null)
            options = options.stream().filter(n -> n.id() != location.getValue().id()).toList();
        partner.getItems().setAll(options);
        if (previous != null && options.contains(previous)) partner.setValue(previous);
        else partner.getSelectionModel().selectFirst();
        discount.setDisable(transfer);
    }

    /** Starts a new empty ticket. */
    private void reset() {
        ticket = new Ticket();
        populate();
    }

    /** Copies the ticket into the form. */
    private void populate() {
        loading = true;
        date.setValue(ticket.date);
        reason.setValue(ticket.reason);
        location.getItems().setAll(store.names(true));
        location.setValue(
                location.getItems().stream()
                        .filter(n -> n.id() == ticket.location)
                        .findFirst()
                        .orElse(null));
        configurePartner(null);
        Integer id = TRANSFER.equals(ticket.reason) ? ticket.destination : ticket.supplier;
        if (id != null)
            partner.setValue(
                    partner.getItems().stream().filter(n -> n.id() == id).findFirst().orElse(null));
        document.setText(ticket.document);
        loading = false;
        refreshTicket();
        loadProducts();
    }

    /** Copies the form back into the ticket. */
    private void capture() {
        ticket.date = date.getValue();
        ticket.reason = reason.getValue();
        ticket.location = location.getValue() == null ? 0 : location.getValue().id();
        ticket.document = document.getText();
        Integer selected = partner.getValue() == null ? null : partner.getValue().id();
        if (TRANSFER.equals(ticket.reason)) {
            ticket.destination = selected;
            ticket.supplier = null;
        } else {
            ticket.supplier = selected;
            ticket.destination = null;
        }
        store.validate(ticket);
    }

    /** Fills the product list for the chosen location and category. */
    private void loadProducts() {
        quantities = store.quantities(location.getValue() == null ? 1 : location.getValue().id());
        Category selected = category.getValue();
        products.getItems()
                .setAll(
                        app.db().productData().productDetailsList(search.getText()).stream()
                                .filter(
                                        p ->
                                                selected == null
                                                        || selected.id() == 0
                                                        || selected.id() == p.categoryId())
                                .toList());
    }

    /** Adds a product to the ticket, or one more of it. */
    private void add(ProductDetails p) {
        CartItem existing =
                ticket.lines.stream()
                        .filter(l -> l.product().id() == p.id())
                        .findFirst()
                        .orElse(null);
        if (existing != null) existing.setQuantity(existing.quantity() + 1);
        else {
            existing =
                    new CartItem(
                            new Product(
                                    p.id(),
                                    p.categoryId(),
                                    p.name(),
                                    p.price(),
                                    p.stock(),
                                    0,
                                    p.active(),
                                    p.trackStock()),
                            1,
                            List.of(),
                            p.costPrice());
            ticket.lines.add(existing);
        }
        refreshTicket();
        lines.getSelectionModel().select(existing);
    }

    /** Redraws the lines and totals. */
    private void refreshTicket() {
        ticket.discount =
                Math.min(ticket.discount, Math.max(0, ticket.subtotal() - ticket.itemDiscounts()));
        lines.getItems().setAll(ticket.lines);
        lines.refresh();
        double reductions = ticket.discount + ticket.itemDiscounts();
        totals.setText(
                "Lines: "
                        + ticket.lines.size()
                        + "    Quantity: "
                        + ticket.quantity()
                        + "    Subtotal: "
                        + app.primaryMoney(ticket.subtotal())
                        + (reductions > 0 ? "    Discount: −" + app.primaryMoney(reductions) : "")
                        + "    Total Amount: "
                        + app.primaryMoney(ticket.total()));
    }

    /** The window layer popups are added to. */
    private StackPane host() {
        return (StackPane) lines.getScene().getRoot();
    }

    /** Completes the ticket, taking payment unless it is a transfer. */
    private void settle() {
        capture();
        Ticket settling = ticket;
        settling.affectsRegister = false;
        if (TRANSFER.equals(ticket.reason))
            ScreenUtil.confirmInApp(
                    "Transfer stock?",
                    "Move these products to the selected destination? No payment is required.",
                    "Transfer",
                    () ->
                            attempt(
                                    () -> {
                                        store.settle(settling, app.user(), List.of());
                                        reset();
                                    }));
        else
            new CheckoutPage(
                            app,
                            ticket.total(),
                            (payments, receipt) -> {
                                store.settle(settling, app.user(), payments);
                                reset();
                                if (receipt) inspect(settling);
                            })
                    .stockContext(
                            PURCHASE.equals(ticket.reason),
                            value -> settling.affectsRegister = value)
                    .show(host());
    }

    /** A popup with a title and a Close button. */
    private StackPane modal(String title, javafx.scene.Node content) {
        StackPane host = host(), overlay = new StackPane();
        overlay.getStyleClass().add("modal-overlay");
        Button close = new Button("Close");
        close.setOnAction(e -> host.getChildren().remove(overlay));
        VBox card = ScreenUtil.card(ScreenUtil.heading(title), content, close);
        card.getStyleClass().addAll("inventory-page", "inventory-dialog");
        card.setMaxWidth(850);
        card.setMaxHeight(580);
        VBox.setVgrow(content, Priority.ALWAYS);
        StackPane.setMargin(card, new Insets(25));
        overlay.getChildren().add(card);
        host.getChildren().add(overlay);
        return overlay;
    }

    /** Lists held or completed tickets. */
    private void showTickets(boolean completed) {
        TableView<Ticket> list = new TableView<>();
        list.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        list.getItems().setAll(store.tickets(completed));
        list.getColumns()
                .addAll(
                        column("Transaction", t -> "#" + t.id),
                        column("Date", t -> t.date.toString()),
                        column("Reason", t -> t.reason),
                        column("Supplier / Locations", this::party),
                        column("Document", t -> t.document),
                        column("Quantity", t -> Integer.toString(t.quantity())),
                        column("Amount", t -> app.primaryMoney(t.total())),
                        column("User", t -> t.cashier));
        list.setPlaceholder(
                new Label(completed ? "No completed inventory transactions" : "No held tickets"));
        Button open = ScreenUtil.primary(completed ? "Inspect" : "Reopen"),
                delete = new Button("Delete held ticket");
        delete.setVisible(!completed);
        delete.setManaged(!completed);
        VBox content = new VBox(10, list, new HBox(10, open, delete));
        VBox.setVgrow(list, Priority.ALWAYS);
        StackPane overlay =
                modal(completed ? "Inventory history" : "Held inventory tickets", content);
        open.setOnAction(
                e -> {
                    Ticket selected = list.getSelectionModel().getSelectedItem();
                    if (selected == null) return;
                    if (completed) inspect(selected);
                    else {
                        Runnable reopen =
                                () -> {
                                    host().getChildren().remove(overlay);
                                    ticket = selected;
                                    populate();
                                };
                        if (!ticket.lines.isEmpty())
                            ScreenUtil.confirmInApp(
                                    "Replace current ticket?",
                                    "Unsaved changes in the current workspace will be discarded.",
                                    "Reopen",
                                    reopen);
                        else reopen.run();
                    }
                });
        delete.setOnAction(
                e -> {
                    Ticket selected = list.getSelectionModel().getSelectedItem();
                    if (selected != null)
                        ScreenUtil.confirmInApp(
                                "Delete held ticket?",
                                "This cannot be undone. Existing stock will not change.",
                                "Delete",
                                () ->
                                        attempt(
                                                () -> {
                                                    store.delete(selected.id);
                                                    list.getItems().setAll(store.tickets(false));
                                                    if (ticket.id == selected.id) reset();
                                                }));
                });
    }

    /** The supplier, or "from → to" for a transfer. */
    private String party(Ticket t) {
        String from =
                store.names(true).stream()
                        .filter(n -> n.id() == t.location)
                        .map(Named::name)
                        .findFirst()
                        .orElse("");
        return TRANSFER.equals(t.reason)
                ? from
                        + " → "
                        + store.names(true).stream()
                                .filter(n -> Objects.equals(n.id(), t.destination))
                                .map(Named::name)
                                .findFirst()
                                .orElse("")
                : store.names(false).stream()
                                .filter(n -> Objects.equals(n.id(), t.supplier))
                                .map(Named::name)
                                .findFirst()
                                .orElse("")
                        + " / "
                        + from;
    }

    /** Shows the lines of one ticket. */
    private void inspect(Ticket t) {
        TableView<CartItem> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getItems().setAll(t.lines);
        table.getColumns()
                .addAll(
                        column("Product", l -> l.product().name()),
                        column("Quantity", l -> "" + l.quantity()),
                        column("Unit Price", l -> app.primaryMoney(l.unitPrice())),
                        column("Discount", l -> app.primaryMoney(l.discount())),
                        column("Total", l -> app.primaryMoney(l.total())));
        Label summary =
                new Label(
                        t.date
                                + " · "
                                + t.reason
                                + " · "
                                + party(t)
                                + "\nDocument: "
                                + t.document
                                + " · User: "
                                + (t.cashier.isBlank() ? app.user().name() : t.cashier)
                                + "\nTicket discount: "
                                + app.primaryMoney(t.discount)
                                + " · Total: "
                                + app.primaryMoney(t.total()));
        summary.setWrapText(true);
        VBox content = new VBox(12, summary, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        modal("Inventory transaction #" + t.id, content);
    }
}

package edu.csc320.pos.sales;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.database.OrderData;

import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;

import java.util.*;

/**
 * The main selling screen: the order (cart) on the left, the products on the right and the action
 * buttons underneath.
 */
public class SalesPage {
    private final AppState app;
    private final TilePane products = new TilePane(14, 14);
    private final VBox cartLines = new VBox(3), summary = new VBox(5);
    private final Label customerName = new Label();
    private final TextField search = new TextField();
    private final HBox categoryBar = new HBox(10);
    private Button pay;
    private CartItem selectedItem;
    private int categoryId;
    private final BorderPane productArea = new BorderPane();
    private VBox catalogProducts;

    /** Keeps the app state. */
    public SalesPage(AppState app) {
        this.app = app;
    }

    /** Builds the whole screen: search, categories, product grid, cart and the bottom buttons. */
    public Parent view() {
        search.setPromptText("Search items or scan barcode...");
        search.getStyleClass().add("sales-search");
        search.textProperty().addListener((o, a, b) -> loadProducts());
        categoryBar.getChildren().add(categoryButton("ALL ITEMS", 0));
        for (Category c : app.db().categoryData().categories(true))
            categoryBar.getChildren().add(categoryButton(c.name().toUpperCase(), c.id()));
        categoryBar.setAlignment(Pos.CENTER);
        categoryBar.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));
        products.setPrefColumns(4);
        products.setPrefTileWidth(152);
        products.setPrefTileHeight(180);
        products.setPadding(new Insets(2));
        // Stretch the cards so each row fills the whole width.
        products.widthProperty()
                .addListener(
                        (o, a, width) -> {
                            double gap = products.getHgap(), space = width.doubleValue() - 4;
                            int columns = (int) Math.max(1, (space + gap) / (158 + gap));
                            products.setPrefTileWidth(
                                    Math.floor((space - gap * (columns - 1)) / columns));
                        });
        ScrollPane productScroll = new ScrollPane(products);
        productScroll.setFitToWidth(true);
        productScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        Button send = ScreenUtil.primary("SEND");
        send.setGraphic(footerIcon("M3 12 L12 3 H20 V11 L11 20 Z M16 7 L16.01 7", true));
        send.setOnAction(e -> saveOrder(false));
        Button floorButton =
                new Button(
                        "Floor",
                        footerIcon(
                                "M3 3 H10 V10 H3 Z M14 3 H21 V10 H14 Z M3 14 H10 V21 H3 Z M14 14"
                                        + " H21 V21 H14 Z",
                                false));
        ScreenUtil.addSubtleHover(floorButton);
        floorButton.setOnAction(e -> saveOrder(true));
        HBox bottom =
                app.table() == null
                        ? new HBox(10, holdButton(), retrieveButton(), backButton())
                        : new HBox(10, send, floorButton);
        for (var n : bottom.getChildren()) {
            HBox.setHgrow(n, Priority.ALWAYS);
            ((Button) n).setMaxWidth(Double.MAX_VALUE);
            ((Button) n).setPrefWidth(1);
            ((Button) n).setGraphicTextGap(10);
        }
        bottom.getStyleClass().add("sales-bottom-bar");
        catalogProducts = new VBox(9, categoryBar, productScroll);
        VBox.setVgrow(productScroll, Priority.ALWAYS);
        productArea.setCenter(catalogProducts);
        VBox catalog = new VBox(9, productArea, bottom);
        catalog.setPadding(new Insets(10));
        VBox.setVgrow(productArea, Priority.ALWAYS);
        BorderPane content = new BorderPane();
        content.getStyleClass().add("app-root");
        VBox cart = buildCart();
        cart.prefWidthProperty().bind(content.widthProperty().multiply(.28));
        content.setLeft(cart);
        content.setCenter(catalog);
        HBox header = salesHeader();
        header.getStyleClass().add("sales-full-header");
        content.setTop(header);
        loadProducts();
        refreshReceipt();
        return content;
    }

    private final Button retrieve = new Button();

    /** One button of the fast sale bottom bar. */
    private Button footerButton(String text, String path, Runnable action) {
        Button button = new Button(text, footerIcon(path, false));
        ScreenUtil.addSubtleHover(button);
        button.setOnAction(e -> action.run());
        return button;
    }

    /** Fast sale: the Hold button. */
    private Button holdButton() {
        Button button =
                footerButton(
                        "Hold",
                        "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3 M10 9 V15 M14 9 V15",
                        this::hold);
        button.setId("sale-hold");
        return button;
    }

    /** Fast sale: the Retrieve button with the number of held sales. */
    private Button retrieveButton() {
        retrieve.setGraphic(footerIcon("M3 6 H21 V18 H3 Z", false));
        ScreenUtil.addSubtleHover(retrieve);
        retrieve.setOnAction(e -> showHeld());
        retrieve.setId("sale-retrieve");
        refreshRetrieve();
        return retrieve;
    }

    /** Fast sale: returns to the tables. */
    private Button backButton() {
        Button button = footerButton("Back", "M4 12 H19 M13 6 L19 12 L13 18", this::leaveFastSale);
        button.setId("sale-back");
        // The arrow goes after the word: Back ->
        button.setContentDisplay(ContentDisplay.RIGHT);
        return button;
    }

    /** Held sales, except the one already on screen. */
    private List<OrderData.HeldSale> held() {
        return app.db().orderData().heldSales().stream()
                .filter(h -> app.orderId() == null || h.id() != app.orderId())
                .toList();
    }

    /** Updates the count on the Retrieve button. */
    private void refreshRetrieve() {
        int count = held().size();
        retrieve.setText(count == 0 ? "Retrieve" : "Retrieve (" + count + ")");
        retrieve.setDisable(count == 0);
    }

    /** Puts the current sale on hold. Returns false if that was not possible. */
    private boolean hold() {
        if (app.cart().isEmpty()) {
            ScreenUtil.error("Cart is empty", "Add at least one product first.");
            return false;
        }
        try {
            app.holdSale();
            selectedItem = null;
            productArea.setCenter(catalogProducts);
            refreshReceipt();
            return true;
        } catch (Exception ex) {
            ScreenUtil.error("Could not hold sale", ex.getMessage());
            return false;
        }
    }

    /** Back: asks to hold an unpaid sale before leaving. */
    private void leaveFastSale() {
        if (app.cart().isEmpty()) {
            app.showTables();
            return;
        }
        // A retrieved sale is already held, so it only needs saving.
        if (app.orderId() != null) {
            if (hold()) app.showTables();
            return;
        }
        ScreenUtil.confirmInApp(
                "Hold this sale?",
                "It has not been paid. Hold it so you can retrieve it later.",
                "Hold",
                () -> {
                    if (hold()) app.showTables();
                });
    }

    /** Replaces the product grid with the list of held sales (retrieve or delete). */
    private void showHeld() {
        VBox list = new VBox(8);
        for (var sale : held()) {
            String when = sale.heldAt().replace('T', ' ');
            Label name =
                    new Label(
                            "Sale #"
                                    + sale.id()
                                    + " · "
                                    + (when.length() > 16 ? when.substring(0, 16) : when));
            name.getStyleClass().add("form-label");
            Label detail =
                    new Label(
                            sale.items()
                                    + (sale.items() == 1 ? " item" : " items")
                                    + (sale.customer().isBlank() ? "" : " · " + sale.customer())
                                    + " · "
                                    + money(sale.total()));
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            Button back = ScreenUtil.primary("Retrieve");
            back.getStyleClass().add("held-retrieve");
            back.setOnAction(
                    e -> {
                        try {
                            app.retrieveSale(sale.id());
                            selectedItem = null;
                            productArea.setCenter(catalogProducts);
                            refreshReceipt();
                        } catch (Exception ex) {
                            ScreenUtil.error("Could not retrieve sale", ex.getMessage());
                        }
                    });
            SVGPath bin = new SVGPath();
            bin.setContent("M3 5 H19 M7 5 V2 H15 V5 M5 5 L6 20 H16 L17 5 M9 8 V17 M13 8 V17");
            bin.getStyleClass().add("trash-icon");
            Button delete = new Button(null, bin);
            delete.getStyleClass().add("product-delete");
            delete.setAccessibleText("Delete held sale");
            delete.setOnAction(
                    e ->
                            ScreenUtil.confirmInApp(
                                    "Delete held sale?",
                                    "Sale #" + sale.id() + " will be discarded.",
                                    "Delete",
                                    () -> {
                                        app.db().orderData().cancelOpenOrder(sale.id(), 0);
                                        refreshRetrieve();
                                        if (held().isEmpty())
                                            productArea.setCenter(catalogProducts);
                                        else showHeld();
                                    }));
            HBox row = new HBox(10, new VBox(3, name, detail), gap, back, delete);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("held-row");
            list.getChildren().add(row);
        }
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button close = new Button("Close");
        close.setOnAction(e -> productArea.setCenter(catalogProducts));
        HBox top = new HBox(10, ScreenUtil.heading("Held sales"), gap, close);
        top.setAlignment(Pos.CENTER_LEFT);
        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("history-scroll");
        VBox panel = new VBox(10, top, scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        productArea.setCenter(panel);
    }

    /** Icon for the bottom buttons. */
    private Node footerIcon(String path, boolean light) {
        SVGPath icon = new SVGPath();
        icon.setContent(path);
        icon.setFill(javafx.scene.paint.Color.TRANSPARENT);
        icon.setStroke(
                light ? javafx.scene.paint.Color.WHITE : javafx.scene.paint.Color.web("#202024"));
        icon.setStrokeWidth(2);
        icon.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        StackPane frame = new StackPane(icon);
        frame.setMinSize(24, 24);
        frame.setPrefSize(24, 24);
        frame.setMaxSize(24, 24);
        return frame;
    }

    /** Top bar with the search box. */
    private HBox salesHeader() {
        search.setMaxWidth(580);
        search.setPrefWidth(480);
        return ScreenUtil.header(app, "Sales", search);
    }

    /** The left panel: customer button, order lines, totals, Pay, Discount and Clear. */
    private VBox buildCart() {
        Label title = ScreenUtil.heading(app.table() == null ? "Fast Sale" : app.table().name());
        HBox orderInfo = new HBox(title);
        orderInfo.setAlignment(Pos.CENTER_LEFT);
        orderInfo.getStyleClass().add("receipt-order-header");
        customerName.getStyleClass().add("assigned-customer");
        ScrollPane scroll = new ScrollPane(cartLines);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("receipt-scroll");
        pay = ScreenUtil.primary("Pay $0.00");
        pay.setMaxWidth(Double.MAX_VALUE);
        pay.getStyleClass().add("receipt-pay");
        pay.setOnAction(
                e -> {
                    if (app.cart().isEmpty())
                        ScreenUtil.error("Cart is empty", "Add at least one product first.");
                    else app.showCheckout();
                });
        Button discount =
                receiptAction(
                        "Discount",
                        "M3 12 L12 3 H20 V11 L11 20 Z M16 7 L16.01 7",
                        () -> DiscountDialog.show(app, selectedItem, this::refreshReceipt));
        Button clear =
                receiptAction(
                        "Clear",
                        "M4 6 H20 M9 6 V4 H15 V6 M6 6 L7 20 H17 L18 6 M10 10 V17 M14 10 V17",
                        this::clearCurrentOrder);
        Button assign =
                receiptAction(
                        "Assign",
                        "M9 11 A4 4 0 1 0 9 3 A4 4 0 1 0 9 11 M2 21 C2 16 5 13 9 13 C11 13 13 14 14"
                                + " 15 M18 12 V20 M14 16 H22",
                        this::assignCustomer);
        HBox actions = new HBox(8, discount, clear, assign);
        for (Node node : actions.getChildren()) {
            Button b = (Button) node;
            b.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(b, Priority.ALWAYS);
        }
        actions.getChildren().remove(assign);
        clear.getStyleClass().add("receipt-clear");
        assign.getStyleClass().add("receipt-assign-top");
        assign.setContentDisplay(ContentDisplay.LEFT);
        assign.setMaxWidth(Double.MAX_VALUE);
        VBox cart =
                new VBox(
                        10,
                        assign,
                        orderInfo,
                        customerName,
                        new Separator(),
                        scroll,
                        new Separator(),
                        summary,
                        pay,
                        actions);
        cart.setPadding(new Insets(20, 18, 18, 18));
        cart.setMinWidth(330);
        cart.setMaxWidth(410);
        cart.getStyleClass().add("sales-cart");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        return cart;
    }

    /** A category filter above the products. */
    private Button categoryButton(String name, int id) {
        Button b = new Button(name);
        b.setMaxWidth(Double.MAX_VALUE);
        b.getStyleClass().add("catalog-category");
        ScreenUtil.addSubtleHover(b);
        if (id == 0) b.getStyleClass().add("catalog-category-selected");
        b.setOnAction(
                e -> {
                    categoryId = id;
                    categoryBar
                            .getChildren()
                            .forEach(n -> n.getStyleClass().remove("catalog-category-selected"));
                    b.getStyleClass().add("catalog-category-selected");
                    loadProducts();
                });
        return b;
    }

    /** Fills the product grid for the chosen category and search text. */
    private void loadProducts() {
        products.getChildren().clear();
        for (Product p :
                app.db()
                        .productData()
                        .productsByCategory(
                                categoryId, search.getText() == null ? "" : search.getText())) {
            StackPane visual = productVisual(p);
            Label name = new Label(p.name());
            name.setWrapText(true);
            name.setMaxHeight(38);
            name.getStyleClass().add("product-name");
            Label price = new Label(money(p.price()));
            price.getStyleClass().add("product-price");
            VBox card = new VBox(5, visual, name, price);
            card.setPrefSize(158, 176);
            card.setMaxSize(Double.MAX_VALUE, 176);
            card.getStyleClass().add("product-card");
            boolean unavailable =
                    p.trackStock() && p.stock() <= 0 && !app.db().productData().canOversell(p.id());
            if (unavailable) {
                card.getStyleClass().add("product-card-disabled");
                card.setDisable(true);
                Label unavailableLabel = new Label("Out of stock");
                unavailableLabel.getStyleClass().add("stock-overlay");
                StackPane.setAlignment(unavailableLabel, Pos.TOP_RIGHT);
                StackPane.setMargin(unavailableLabel, new Insets(5));
                visual.getChildren().add(unavailableLabel);
                card.setCursor(javafx.scene.Cursor.DEFAULT);
            } else ScreenUtil.addSubtleHover(card);
            card.setOnMouseClicked(
                    e -> {
                        if (!unavailable) chooseProduct(p);
                    });
            products.getChildren().add(card);
        }
    }

    /** The product's picture. */
    private StackPane productVisual(Product p) {
        StackPane holder = new StackPane();
        holder.getStyleClass().add("product-visual");
        Image loaded = null;
        ProductDetails details = app.db().productData().productDetails(p.id());
        if (details != null && details.imagePath() != null && !details.imagePath().isBlank()) {
            java.io.File file = new java.io.File(details.imagePath());
            if (file.isFile())
                try {
                    loaded = new Image(file.toURI().toString(), 220, 140, true, true);
                } catch (Exception ignored) {
                }
        }
        if (loaded == null) {
            String path = imagePath(p);
            var url = SalesPage.class.getResource(path);
            if (url != null) loaded = new Image(url.toExternalForm(), 220, 140, true, true);
        }
        if (loaded != null) {
            ImageView image = new ImageView(loaded);
            image.setFitWidth(104);
            image.setFitHeight(104);
            image.setPreserveRatio(true);
            image.setSmooth(true);
            holder.getChildren().add(image);
        } else {
            Label fallback = new Label("🍽");
            fallback.getStyleClass().add("image-fallback");
            holder.getChildren().add(fallback);
        }
        return holder;
    }

    /** Default picture chosen from the category when a product has none. */
    private String imagePath(Product p) {
        String category =
                app.db().categoryData().categories(false).stream()
                        .filter(c -> c.id() == p.categoryId())
                        .map(Category::name)
                        .findFirst()
                        .orElse("Burgers")
                        .toLowerCase();
        String file =
                category.contains("pizza")
                        ? "pizza"
                        : category.contains("salad")
                                ? "salad"
                                : category.contains("drink")
                                        ? "drink"
                                        : category.contains("dessert") ? "dessert" : "burger";
        return "/images/products/" + file + ".png";
    }

    /** A product was tapped: add it, or first ask for its options. */
    private void chooseProduct(Product p) {
        List<AddOn> options = app.db().addOnData().addOnsForProduct(p.id());
        if (options.isEmpty()) {
            CartItem item = new CartItem(p, 1, List.of());
            app.cart().add(item);
            try {
                app.db().productData().validateStock(app.cart());
            } catch (Exception ex) {
                app.cart().remove(item);
                ScreenUtil.error("Cannot update cart", ex.getMessage());
                return;
            }
            selectedItem = item;
            app.persistCurrentTableOrder();
            refreshReceipt();
        } else
            productArea.setCenter(
                    new ProductOptionsPage(app, p, options)
                            .view(
                                    () -> productArea.setCenter(catalogProducts),
                                    () -> {
                                        productArea.setCenter(catalogProducts);
                                        refreshReceipt();
                                    }));
    }

    /** Redraws the order lines, customer and totals. Called after every change. */
    private void refreshReceipt() {
        cartLines.getChildren().clear();
        if (selectedItem != null && !app.cart().contains(selectedItem)) selectedItem = null;
        if (selectedItem == null && !app.cart().isEmpty())
            selectedItem = app.cart().get(app.cart().size() - 1);
        for (CartItem item : new ArrayList<>(app.cart()))
            cartLines.getChildren().add(receiptRow(item));
        customerName.setText(app.customer() == null ? "" : "Customer: " + app.customer().name());
        customerName.setManaged(!customerName.getText().isEmpty());
        customerName.setVisible(customerName.isManaged());
        refreshCurrencyTotals();
        if (app.table() == null) refreshRetrieve();
    }

    /** One order line with its quantity buttons. */
    private VBox receiptRow(CartItem item) {
        Label qty = new Label(String.valueOf(item.quantity())),
                name = new Label(item.product().name()),
                price = new Label(app.primaryMoney(item.total()));
        qty.getStyleClass().add("receipt-qty");
        name.getStyleClass().add("cart-product-name");
        price.getStyleClass().add("receipt-price");
        // Long names wrap onto a second line; the price is never cut off.
        name.setWrapText(true);
        name.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(name, Priority.ALWAYS);
        price.setMinWidth(Region.USE_PREF_SIZE);
        HBox line = new HBox(9, qty, name, price);
        line.setAlignment(Pos.TOP_LEFT);
        VBox options = new VBox(1);
        for (AddOn option : item.options()) {
            Label detail =
                    new Label(
                            "+ "
                                    + option.name()
                                    + (option.price() > 0
                                            ? "  " + app.primaryMoney(option.price())
                                            : ""));
            detail.getStyleClass().add("cart-option");
            options.getChildren().add(detail);
        }
        if (item.discount() > 0) {
            Label discount = new Label("Item discount  −" + app.primaryMoney(item.discount()));
            discount.getStyleClass().add("receipt-discount");
            options.getChildren().add(discount);
        }
        Button minus = new Button("−"), plus = new Button("+"), remove = new Button("×");
        for (Button b : new Button[] {minus, plus, remove})
            b.getStyleClass().add("receipt-mini-button");
        minus.setOnAction(
                e -> {
                    try {
                        app.db().registers().lineVoid(app.user(), item.product(), "MINUS");
                        if (item.quantity() == 1) {
                            app.cart().remove(item);
                            if (selectedItem == item) selectedItem = null;
                        } else {
                            item.setQuantity(item.quantity() - 1);
                            item.setDiscount(Math.min(item.discount(), item.subtotal()));
                        }
                        changed();
                    } catch (Exception ex) {
                        ScreenUtil.error("Cannot update cart", ex.getMessage());
                    }
                });
        plus.setOnAction(
                e -> {
                    item.setQuantity(item.quantity() + 1);
                    try {
                        app.db().productData().validateStock(app.cart());
                        changed();
                    } catch (Exception ex) {
                        item.setQuantity(item.quantity() - 1);
                        ScreenUtil.error("Cannot update cart", ex.getMessage());
                    }
                });
        remove.setOnAction(
                e -> {
                    try {
                        app.db().registers().lineVoid(app.user(), item.product(), "DELETE");
                        app.cart().remove(item);
                        if (selectedItem == item) selectedItem = null;
                        changed();
                    } catch (Exception ex) {
                        ScreenUtil.error("Cannot update cart", ex.getMessage());
                    }
                });
        HBox controls = new HBox(5, minus, plus, remove);
        controls.setVisible(item == selectedItem);
        controls.setManaged(item == selectedItem);
        VBox row = new VBox(3, line, options, controls);
        row.getStyleClass().add("receipt-row");
        if (item == selectedItem) row.getStyleClass().add("receipt-row-selected");
        row.setOnMouseClicked(
                e -> {
                    selectedItem = item;
                    refreshReceipt();
                });
        return row;
    }

    /** Totals in the enabled currencies. */
    private void refreshCurrencyTotals() {
        summary.getChildren().clear();
        CurrencySettings c = app.currencySettings();
        if (c.usdEnabled()) {
            summary.getChildren().add(summaryLine("Subtotal", app.usd(app.subtotal())));
            if (app.totalDiscount() > 0)
                summary.getChildren()
                        .add(summaryLine("Discount", "−" + app.usd(app.totalDiscount())));
            summary.getChildren().add(summaryLine("Tax", app.usd(0)));
            summary.getChildren().add(summaryLine("Total (USD)", app.usd(app.total()), true));
        } else {
            summary.getChildren().add(summaryLine("Subtotal", app.lbp(app.subtotal())));
            if (app.totalDiscount() > 0)
                summary.getChildren()
                        .add(summaryLine("Discount", "−" + app.lbp(app.totalDiscount())));
            summary.getChildren().add(summaryLine("Tax", app.lbp(0)));
        }
        if (c.lbpEnabled())
            summary.getChildren().add(summaryLine("Total (LBP)", app.lbp(app.total()), true));
        pay.setText("Pay " + app.primaryMoney(app.total()));
        pay.setDisable(app.cart().isEmpty());
    }

    /** A "label ... amount" row. */
    private HBox summaryLine(String label, String value) {
        return summaryLine(label, value, false);
    }

    /** Same, optionally in bold for the total. */
    private HBox summaryLine(String label, String value, boolean strong) {
        Label left = new Label(label), right = new Label(value);
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox line = new HBox(left, gap, right);
        if (strong) line.getStyleClass().add("receipt-total-line");
        return line;
    }

    /** After editing a line: keep the discount valid, save and redraw. */
    private void changed() {
        app.setOrderDiscount(app.orderDiscount());
        app.persistCurrentTableOrder();
        refreshReceipt();
    }

    /** The Clear button, with a confirmation. */
    private void clearCurrentOrder() {
        if (app.cart().isEmpty()) return;
        ScreenUtil.confirmInApp(
                "Are you sure you want to clear this order?",
                () -> {
                    app.clearCurrentCart();
                    selectedItem = null;
                    refreshReceipt();
                });
    }

    /** Opens the customer popup. */
    private void assignCustomer() {
        CustomerDialog.show(app, this::refreshReceipt);
    }

    /** A Discount or Clear button. */
    private Button receiptAction(String text, String svg, Runnable action) {
        SVGPath icon = new SVGPath();
        icon.setContent(svg);
        icon.getStyleClass().add("receipt-action-icon");
        Button button = new Button(text, icon);
        button.setContentDisplay(ContentDisplay.TOP);
        button.setGraphicTextGap(6);
        button.getStyleClass().add("receipt-action");
        button.setOnAction(e -> action.run());
        ScreenUtil.addSubtleHover(button);
        return button;
    }

    /** SEND (save and turn the table red) or Floor (save and go back). */
    private void saveOrder(boolean goToFloor) {
        if (app.cart().isEmpty()) {
            if (goToFloor) app.showTables();
            else ScreenUtil.error("Cart is empty", "The order is empty.");
            return;
        }
        try {
            if (app.table() == null) {
                ScreenUtil.info(
                        "Not supported yet",
                        "Sending a held Fast Sale is not supported yet. Keep this sale open and use"
                                + " Pay to save a completed ticket.");
                return;
            }
            app.persistCurrentTableOrder();
            if (goToFloor) app.showTables();
            else {
                // Remember what was sent, so the table can turn red.
                app.db().orderData().markSent(app.orderId());
                ScreenUtil.info("Order sent", "Order #" + app.orderId() + " was sent.");
            }
        } catch (Exception e) {
            ScreenUtil.error("Could not save order", e.getMessage());
        }
    }

    /** Formats a price. */
    private String money(double n) {
        return app.primaryMoney(n);
    }
}

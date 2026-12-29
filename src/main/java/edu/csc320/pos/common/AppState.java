package edu.csc320.pos.common;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.Main;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.login.LoginPage;
import edu.csc320.pos.sales.CheckoutPage;
import edu.csc320.pos.sales.SalesPage;
import edu.csc320.pos.sales.TablesPage;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.ListChangeListener;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the whole app shares while running: the database, the signed-in user, the current order
 * (cart, table, discount, customer), money formatting and switching between screens.
 */
public class AppState {
    private final Stage stage;
    private final Database database;
    private final List<CartItem> cart = new ArrayList<>();
    private User currentUser;
    private DiningTable currentTable;
    private Integer currentOrderId;
    private double orderDiscount;
    private Customer customer;
    private boolean darkMode;
    private final ReadOnlyStringWrapper currentDateTime = new ReadOnlyStringWrapper();
    private final Timeline clock;
    private static final DateTimeFormatter HEADER_TIME =
            DateTimeFormatter.ofPattern("MMM dd, HH:mm", Locale.ENGLISH);

    /** Starts the header clock. */
    public AppState(Stage stage, Database database) {
        this.stage = stage;
        this.database = database;
        updateClock();
        clock =
                new Timeline(
                        new KeyFrame(Duration.ZERO, e -> updateClock()),
                        new KeyFrame(Duration.seconds(1)));
        clock.setCycleCount(Timeline.INDEFINITE);
        clock.play();
    }

    /** The database. */
    public Database db() {
        return database;
    }

    /** The items of the current order. */
    public List<CartItem> cart() {
        return cart;
    }

    /** The signed-in user. */
    public User user() {
        return currentUser;
    }

    /** Set at sign in, cleared at logout. */
    public void setUser(User user) {
        currentUser = user;
    }

    /** The table being served, or null for a fast sale. */
    public DiningTable table() {
        return currentTable;
    }

    /** The saved order on screen, or null if not saved yet. */
    public Integer orderId() {
        return currentOrderId;
    }

    /** Starts working on a table (loading its open order) or on a new fast sale (null). */
    public void startOrder(DiningTable table) {
        currentTable = table;
        currentOrderId = table == null ? null : table.openOrderId();
        cart.clear();
        orderDiscount = 0;
        customer = null;
        if (currentOrderId != null) {
            cart.addAll(database.orderData().loadCart(currentOrderId));
            OrderState state = database.orderData().loadOrderState(currentOrderId);
            orderDiscount = state.orderDiscount();
            customer = state.customer();
        }
    }

    /** Changes which saved order is on screen. */
    public void setOrderId(Integer id) {
        currentOrderId = id;
    }

    /** Saves the current order after a change. An emptied order is deleted. */
    public void persistCurrentTableOrder() {
        if (currentTable == null && currentOrderId == null) return;
        if (cart.isEmpty() && currentOrderId != null) {
            database.orderData()
                    .cancelOpenOrder(currentOrderId, currentTable == null ? 0 : currentTable.id());
            currentOrderId = null;
        } else if (!cart.isEmpty())
            currentOrderId =
                    database.orderData()
                            .saveOpenOrder(
                                    currentUser,
                                    currentTable,
                                    cart,
                                    currentOrderId,
                                    orderDiscount,
                                    customer == null ? null : customer.id());
    }

    /** Puts the fast sale on hold and starts an empty one. */
    public void holdSale() {
        if (currentTable != null || cart.isEmpty())
            throw new IllegalStateException("There is no fast sale to hold.");
        database.orderData()
                .saveOpenOrder(
                        currentUser,
                        null,
                        cart,
                        currentOrderId,
                        orderDiscount(),
                        customer == null ? null : customer.id());
        startOrder(null);
    }

    /** Brings a held sale back, holding whatever is on screen first. */
    public void retrieveSale(int orderId) {
        if (!cart.isEmpty()) holdSale();
        else startOrder(null);
        currentOrderId = orderId;
        cart.addAll(database.orderData().loadCart(orderId));
        OrderState state = database.orderData().loadOrderState(orderId);
        orderDiscount = state.orderDiscount();
        customer = state.customer();
    }

    /** Order total before any discount. */
    public double subtotal() {
        return cart.stream().mapToDouble(CartItem::subtotal).sum();
    }

    /** Sum of the line discounts. */
    public double itemDiscounts() {
        return cart.stream().mapToDouble(CartItem::discount).sum();
    }

    /** Discount on the whole order, never more than what is left to pay. */
    public double orderDiscount() {
        return Math.min(orderDiscount, Math.max(0, subtotal() - itemDiscounts()));
    }

    /** Sets the whole-order discount. */
    public void setOrderDiscount(double value) {
        orderDiscount = Math.max(0, Math.min(value, Math.max(0, subtotal() - itemDiscounts())));
    }

    /** Line and order discounts together. */
    public double totalDiscount() {
        return itemDiscounts() + orderDiscount();
    }

    /** What the customer pays, in USD. */
    public double total() {
        return Math.max(0, subtotal() - totalDiscount());
    }

    /** Customer on this order, or null. */
    public Customer customer() {
        return customer;
    }

    /** Attaches or removes a customer. */
    public void setCustomer(Customer value) {
        customer = value;
    }

    /** Forgets the current order on screen (after paying or logging out). */
    public void clearOrder() {
        cart.clear();
        currentTable = null;
        currentOrderId = null;
        orderDiscount = 0;
        customer = null;
    }

    /** The Clear button: empties the order and deletes its saved copy. */
    public void clearCurrentCart() {
        cart.clear();
        orderDiscount = 0;
        if (currentTable != null && currentOrderId != null) {
            database.orderData().cancelOpenOrder(currentOrderId, currentTable.id());
            currentOrderId = null;
        } else if (currentOrderId != null) {
            database.orderData().cancelOpenOrder(currentOrderId, 0);
            currentOrderId = null;
        }
    }

    /** Currency choices read from settings. */
    public CurrencySettings currencySettings() {
        boolean usd = Boolean.parseBoolean(database.settings().setting("currency_usd_enabled"));
        boolean lbp = Boolean.parseBoolean(database.settings().setting("currency_lbp_enabled"));
        double rate;
        try {
            rate = Double.parseDouble(database.settings().setting("usd_lbp_rate"));
        } catch (Exception e) {
            rate = 89500;
        }
        if (!usd && !lbp) usd = true;
        return new CurrencySettings(usd, lbp, rate);
    }

    /** Formats an amount as dollars. */
    public String usd(double value) {
        return "$" + String.format(Locale.US, "%,.2f", value);
    }

    /** Converts a USD amount to Lebanese pounds and formats it. */
    public String lbp(double usdValue) {
        return String.format(Locale.US, "%,.0f LBP", usdValue * currencySettings().usdToLbp());
    }

    /** USD if enabled, otherwise LBP. */
    public String primaryMoney(double usdValue) {
        return currencySettings().usdEnabled() ? usd(usdValue) : lbp(usdValue);
    }

    /** Whether the dark theme is on. */
    public boolean darkMode() {
        return darkMode;
    }

    /** Turns the dark theme on or off. */
    public void setDarkMode(boolean dark) {
        darkMode = dark;
    }

    /** Clock text that headers bind to. */
    public ReadOnlyStringProperty currentDateTimeProperty() {
        return currentDateTime.getReadOnlyProperty();
    }

    /** Refreshes the clock text. */
    private void updateClock() {
        currentDateTime.set(LocalDateTime.now().format(HEADER_TIME));
    }

    /** Stops the clock when the app closes. */
    public void stop() {
        clock.stop();
    }

    /** Replaces the visible screen. The window is created on the first call; popups stay on top. */
    public void show(Parent root, String title) {
        Scene scene = stage.getScene();
        boolean firstPage = scene == null;
        if (firstPage) {
            StackPane appFrame = new StackPane(root);
            appFrame.getStyleClass().add("app-frame");
            scene = new Scene(appFrame, 1180, 760);
            appFrame.getChildren()
                    .addListener(
                            (ListChangeListener<javafx.scene.Node>)
                                    change ->
                                            javafx.application.Platform.runLater(
                                                    () -> ScreenUtil.clipTables(appFrame)));
            appFrame.addEventFilter(
                    MouseEvent.MOUSE_ENTERED_TARGET, e -> ScreenUtil.clipTables(appFrame));
            stage.setScene(scene);
            stage.setMinWidth(960);
            stage.setMinHeight(640);
        } else {
            var children = ((StackPane) scene.getRoot()).getChildren();
            children.removeIf(node -> !node.getStyleClass().contains("message-popup"));
            children.add(0, root);
        }
        scene.getStylesheets().setAll(Main.class.getResource("/style.css").toExternalForm());
        if (darkMode)
            scene.getStylesheets().add(Main.class.getResource("/dark.css").toExternalForm());
        Scene currentScene = scene;
        javafx.application.Platform.runLater(() -> ScreenUtil.clipTables(currentScene.getRoot()));
        stage.setTitle("Hamster — " + title);
        if (firstPage) stage.show();
    }

    /** Opens the sign-in screen. */
    public void showLogin() {
        show(new LoginPage(this).view(), "Login");
    }

    /** Opens the floors and tables screen. */
    public void showTables() {
        show(new TablesPage(this).view(), "Tables");
    }

    /** Opens the sales screen for the current order. */
    public void showSales() {
        show(new SalesPage(this).view(), "Sales");
    }

    /** Opens the payment window over the sales screen. */
    public void showCheckout() {
        new CheckoutPage(this).show((StackPane) stage.getScene().getRoot());
    }
}

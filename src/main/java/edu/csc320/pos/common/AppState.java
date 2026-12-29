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

/** Holds the current user/order and handles screen navigation. */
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

    public Database db() {
        return database;
    }

    public List<CartItem> cart() {
        return cart;
    }

    public User user() {
        return currentUser;
    }

    public void setUser(User user) {
        currentUser = user;
    }

    public DiningTable table() {
        return currentTable;
    }

    public Integer orderId() {
        return currentOrderId;
    }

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

    public void setOrderId(Integer id) {
        currentOrderId = id;
    }

    /**
     * Saves a table order as soon as it contains an item so its table shows as occupied. A fast
     * sale is saved only once it has been held.
     */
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

    /** Brings a held sale back; anything already on screen is held first so it is not lost. */
    public void retrieveSale(int orderId) {
        if (!cart.isEmpty()) holdSale();
        else startOrder(null);
        currentOrderId = orderId;
        cart.addAll(database.orderData().loadCart(orderId));
        OrderState state = database.orderData().loadOrderState(orderId);
        orderDiscount = state.orderDiscount();
        customer = state.customer();
    }

    public double subtotal() {
        return cart.stream().mapToDouble(CartItem::subtotal).sum();
    }

    public double itemDiscounts() {
        return cart.stream().mapToDouble(CartItem::discount).sum();
    }

    public double orderDiscount() {
        return Math.min(orderDiscount, Math.max(0, subtotal() - itemDiscounts()));
    }

    public void setOrderDiscount(double value) {
        orderDiscount = Math.max(0, Math.min(value, Math.max(0, subtotal() - itemDiscounts())));
    }

    public double totalDiscount() {
        return itemDiscounts() + orderDiscount();
    }

    public double total() {
        return Math.max(0, subtotal() - totalDiscount());
    }

    public Customer customer() {
        return customer;
    }

    public void setCustomer(Customer value) {
        customer = value;
    }

    public void clearOrder() {
        cart.clear();
        currentTable = null;
        currentOrderId = null;
        orderDiscount = 0;
        customer = null;
    }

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

    public String usd(double value) {
        return "$" + String.format(Locale.US, "%,.2f", value);
    }

    public String lbp(double usdValue) {
        return String.format(Locale.US, "%,.0f LBP", usdValue * currencySettings().usdToLbp());
    }

    public String primaryMoney(double usdValue) {
        return currencySettings().usdEnabled() ? usd(usdValue) : lbp(usdValue);
    }

    public boolean darkMode() {
        return darkMode;
    }

    public void setDarkMode(boolean dark) {
        darkMode = dark;
    }

    public ReadOnlyStringProperty currentDateTimeProperty() {
        return currentDateTime.getReadOnlyProperty();
    }

    private void updateClock() {
        currentDateTime.set(LocalDateTime.now().format(HEADER_TIME));
    }

    public void stop() {
        clock.stop();
    }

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

    public void showLogin() {
        show(new LoginPage(this).view(), "Login");
    }

    public void showTables() {
        show(new TablesPage(this).view(), "Tables");
    }

    public void showSales() {
        show(new SalesPage(this).view(), "Sales");
    }

    public void showCheckout() {
        new CheckoutPage(this).show((StackPane) stage.getScene().getRoot());
    }
}

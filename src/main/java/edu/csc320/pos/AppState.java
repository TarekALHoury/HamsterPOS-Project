package edu.csc320.pos;

import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import java.util.ArrayList;
import java.util.List;
import static edu.csc320.pos.Models.*;

/** Holds the current user/order and handles screen navigation. */
public class AppState {
    private final Stage stage;
    private final Database database;
    private final List<CartItem> cart = new ArrayList<>();
    private User currentUser;
    private DiningTable currentTable;
    private Integer currentOrderId;
    private boolean darkMode;

    public AppState(Stage stage, Database database) { this.stage = stage; this.database = database; }
    public Database db() { return database; }
    public List<CartItem> cart() { return cart; }
    public User user() { return currentUser; }
    public void setUser(User user) { currentUser = user; }
    public DiningTable table() { return currentTable; }
    public Integer orderId() { return currentOrderId; }
    public void startOrder(DiningTable table) {
        currentTable = table; currentOrderId = table == null ? null : table.openOrderId(); cart.clear();
        if (currentOrderId != null) cart.addAll(database.loadCart(currentOrderId));
    }
    public void setOrderId(Integer id) { currentOrderId = id; }
    /** Saves a table order as soon as it contains an item so its table shows as occupied. */
    public void persistCurrentTableOrder() {
        if (currentTable == null) return;
        if (cart.isEmpty() && currentOrderId != null) {
            database.cancelOpenOrder(currentOrderId, currentTable.id()); currentOrderId = null;
        } else if (!cart.isEmpty()) currentOrderId = database.saveOpenOrder(currentUser, currentTable, cart, currentOrderId);
    }
    public double subtotal() { return cart.stream().mapToDouble(CartItem::total).sum(); }
    public void clearOrder() { cart.clear(); currentTable = null; currentOrderId = null; }
    public boolean darkMode() { return darkMode; }
    public void setDarkMode(boolean dark) { darkMode = dark; }

    public void show(Parent root, String title) {
        StackPane appFrame=new StackPane(root);appFrame.getStyleClass().add("app-frame");
        Scene scene = new Scene(appFrame, 1180, 760);
        scene.getStylesheets().add(Main.class.getResource("/style.css").toExternalForm());
        if (darkMode) scene.getStylesheets().add(Main.class.getResource("/dark.css").toExternalForm());
        stage.setTitle("Hamster POS — " + title); stage.setScene(scene); stage.setMinWidth(960); stage.setMinHeight(640); stage.show();
    }
    public void showLogin() { show(new LoginPage(this).view(), "Login"); }
    public void showTables() { show(new TablesPage(this).view(), "Tables"); }
    public void showSales() { show(new SalesPage(this).view(), "Sales"); }
    public void showCheckout() { show(new CheckoutPage(this).view(), "Checkout"); }
}

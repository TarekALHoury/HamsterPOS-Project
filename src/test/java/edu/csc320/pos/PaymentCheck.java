package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.database.CheckoutData;
import edu.csc320.pos.database.Database;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.stage.Stage;

import java.awt.image.BufferedImage;
import java.io.File;
import java.sql.*;
import java.util.List;

import javax.imageio.ImageIO;

/** Run in a temporary working directory: creates its own seeded database. */
public class PaymentCheck {
    public static void main(String[] args) {
        Platform.startup(
                () ->
                        Platform.runLater(
                                () -> {
                                    try {
                                        run();
                                        System.out.println(
                                                "PASS: partial/mixed payments, currencies, removal,"
                                                        + " change, persistence and table release");
                                        Platform.exit();
                                    } catch (Throwable e) {
                                        e.printStackTrace();
                                        System.exit(1);
                                    }
                                }));
    }

    private static void run() throws Exception {
        Database db = new Database();
        db.initialize();
        AppState app = new AppState(new Stage(), db);
        app.setUser(db.userData().authenticate("1234"));
        try (Connection sql = DriverManager.getConnection("jdbc:sqlite:data/restaurant-pos.db")) {
            for (int mode = 0; mode < 3; mode++) {
                boolean usd = mode != 1, lbp = mode != 0;
                db.settings().saveSetting("currency_usd_enabled", String.valueOf(usd));
                db.settings().saveSetting("currency_lbp_enabled", String.valueOf(lbp));
                db.settings().saveSetting("usd_lbp_rate", "90000");
                for (int scenario = 0; scenario < 3; scenario++) {
                    app.startOrder(db.tableData().tables("Main Floor").get(0));
                    Product p = db.productData().products(true).get(0);
                    CartItem item = new CartItem(p, 1, List.of());
                    app.cart().add(item);
                    app.setOrderDiscount(1);
                    app.persistCurrentTableOrder();
                    int order = app.orderId();
                    double due = app.total();
                    app.showSales();
                    app.showCheckout();
                    Parent root =
                            javafx.stage.Window.getWindows().stream()
                                    .filter(w -> w.isShowing())
                                    .findFirst()
                                    .orElseThrow()
                                    .getScene()
                                    .getRoot();
                    root.applyCss();
                    root.layout();
                    TextField input = (TextField) root.lookup("#payment-received");
                    Button pay = (Button) root.lookup(".payment-pay");
                    Button add = (Button) find(root.lookup("#payment-overlay"), "+ Add Payment");
                    require(pay.isDisabled(), "Sale completed before payment was added");
                    double amount = due + (scenario == 1 ? 10 : 0);
                    if (mode == 2 && scenario == 0) {
                        input.setText("5.00");
                        add.fire();
                        require(pay.isDisabled(), "Partial USD cash completed sale");
                        ((Button) find(root.lookup("#payment-overlay"), "USD ↔ LBP")).fire();
                        require(
                                input.getText().equals("157,500"),
                                "Remaining LBP amount is incorrect");
                        ((Button) find(root.lookup("#payment-overlay"), "1")).fire();
                        require(
                                input.getText().equals("1"),
                                "Keypad did not replace selected amount after currency switch");
                        input.setText("157500");
                        require(
                                input.getText().equals("157,500"),
                                "Received amount lacks grouping separators");
                        add.fire();
                        require(!pay.isDisabled(), "USD plus LBP cash rejected");
                        Button remove = (Button) root.lookup(".payment-remove");
                        remove.fire();
                        require(pay.isDisabled(), "Removing a payment did not restore the balance");
                        ((Button) find(root.lookup("#payment-overlay"), "LBP ↔ USD")).fire();
                        add.fire();
                    } else if (scenario == 2) {
                        input.setText(
                                String.format(java.util.Locale.US, "%.2f", usd ? 5.0 : 450000.0));
                        add.fire();
                        require(pay.isDisabled(), "Partial cash completed sale");
                        ((ToggleButton) find(root.lookup("#payment-overlay"), "Card")).fire();
                        require(
                                !input.isVisible() || !input.getParent().isVisible(),
                                "Card asks for cash");
                        add.fire();
                    } else {
                        input.setText(
                                String.format(
                                        java.util.Locale.US,
                                        "%.2f",
                                        usd ? amount : amount * 90000));
                        add.fire();
                    }
                    require(!pay.isDisabled(), "Sufficient accumulated payments rejected");
                    if (mode == 2 && scenario == 0) {
                        snapshot(root, "payment-dual.png");
                        root.getScene().getWindow().setWidth(960);
                        root.getScene().getWindow().setHeight(640);
                        root.resize(960, 600);
                        root.applyCss();
                        root.layout();
                        snapshot(root, "payment-small.png");
                    }
                    pay.fire();
                    try (ResultSet r =
                            sql.createStatement()
                                    .executeQuery("SELECT * FROM orders WHERE id=" + order)) {
                        require(r.next(), "Missing sale");
                        require(r.getString("status").equals("COMPLETED"), "Incomplete sale");
                        require(
                                r.getString("payment_method")
                                        .equals(scenario == 2 ? "MIXED" : "CASH"),
                                "Wrong method");
                        require(
                                Math.abs(r.getDouble("payment_amount") - due) < .001,
                                "Wrong payment amount");
                        require(
                                Math.abs(r.getDouble("change_amount") - (scenario == 1 ? 10 : 0))
                                        < .001,
                                "Wrong change");
                        if (scenario != 2)
                            require(
                                    Math.abs(r.getDouble("amount_received") - amount) < .001,
                                    "Wrong received");
                        require(r.getDouble("discount") == 1, "Lost discount");
                    }
                    require(
                            db.checkoutData().salePayments(order).size()
                                    == (scenario == 2 || mode == 2 && scenario == 0 ? 2 : 1),
                            "Payment records missing");
                    require(
                            !db.tableData().tables("Main Floor").get(0).occupied(),
                            "Table not released");
                    boolean duplicate = false;
                    try {
                        db.checkoutData()
                                .completeSale(
                                        app.user(),
                                        null,
                                        List.of(item),
                                        order,
                                        due,
                                        1,
                                        null,
                                        "CARD");
                    } catch (IllegalStateException expected) {
                        duplicate = true;
                    }
                    require(duplicate, "Duplicate sale accepted");
                }
            }
        }
        Product cardProduct = db.productData().products(true).get(0);
        CartItem cardItem = new CartItem(cardProduct, 1, List.of());
        java.math.BigDecimal cardAmount =
                java.math.BigDecimal.valueOf(cardItem.total())
                        .setScale(2, java.math.RoundingMode.HALF_UP);
        int cardOrder =
                db.checkoutData()
                        .completeSale(
                                app.user(),
                                null,
                                List.of(cardItem),
                                null,
                                List.of(
                                        new CheckoutData.SalePayment(
                                                "CARD",
                                                "USD",
                                                cardAmount,
                                                cardAmount,
                                                java.math.BigDecimal.valueOf(90000))),
                                0,
                                null);
        require(
                db.checkoutData().salePayments(cardOrder).get(0).method().equals("CARD"),
                "Card-only payment missing");
        Database reopened = new Database();
        reopened.initialize();
        require(
                reopened.checkoutData().salePayments(cardOrder).size() == 1,
                "Reopened card sale lost payment records");
        try (Connection sql = DriverManager.getConnection("jdbc:sqlite:data/restaurant-pos.db");
                ResultSet r =
                        sql.createStatement()
                                .executeQuery(
                                        "SELECT id FROM orders WHERE payment_method='MIXED' ORDER"
                                                + " BY id DESC LIMIT 1")) {
            require(r.next(), "Mixed sale missing");
            List<CheckoutData.SalePayment> saved =
                    reopened.checkoutData().salePayments(r.getInt(1));
            require(saved.size() == 2, "Reopened mixed sale lost payment entries");
            require(
                    saved.stream()
                            .allMatch(
                                    p ->
                                            p.exchangeRate()
                                                            .compareTo(
                                                                    java.math.BigDecimal.valueOf(
                                                                            90000))
                                                    == 0),
                    "Historical exchange rate changed");
        }
        reopened.close();
        try (Connection sql = DriverManager.getConnection("jdbc:sqlite:data/restaurant-pos.db")) {
            int product = db.productData().products(true).get(0).id();
            sql.createStatement()
                    .executeUpdate("UPDATE products SET stock=0,track_stock=1 WHERE id=" + product);
            app.startOrder(null);
            app.showSales();
            Parent root =
                    javafx.stage.Window.getWindows().stream()
                            .filter(w -> w.isShowing())
                            .findFirst()
                            .orElseThrow()
                            .getScene()
                            .getRoot();
            root.applyCss();
            root.layout();
            Node badge = root.lookup(".stock-overlay");
            require(badge != null, "Missing out-of-stock badge");
            require(badge.getParent().getParent().isDisabled(), "Unavailable card is clickable");
            snapshot(root, "stock-card.png");
            sql.createStatement().executeUpdate("UPDATE products SET stock=10 WHERE id=" + product);
            app.showSales();
            root =
                    javafx.stage.Window.getWindows().stream()
                            .filter(w -> w.isShowing())
                            .findFirst()
                            .orElseThrow()
                            .getScene()
                            .getRoot();
            root.applyCss();
            root.layout();
            require(root.lookupAll(".stock-overlay").size() == 0, "Restocked badge remains");
            sql.createStatement()
                    .executeUpdate("UPDATE products SET stock=0,track_stock=0 WHERE id=" + product);
            app.showSales();
            root =
                    javafx.stage.Window.getWindows().stream()
                            .filter(w -> w.isShowing())
                            .findFirst()
                            .orElseThrow()
                            .getScene()
                            .getRoot();
            root.applyCss();
            root.layout();
            require(root.lookupAll(".stock-overlay").size() == 0, "Untracked product unavailable");
        }
        app.stop();
        db.close();
    }

    private static Node find(Node n, String text) {
        if (n instanceof Labeled l && text.equals(l.getText())) return n;
        if (n instanceof Parent p)
            for (Node child : p.getChildrenUnmodifiable()) {
                Node found = find(child, text);
                if (found != null) return found;
            }
        return null;
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void snapshot(Parent root, String name) throws Exception {
        WritableImage image = root.snapshot(null, null);
        int w = (int) image.getWidth(), h = (int) image.getHeight();
        int[] pixels = new int[w * h];
        image.getPixelReader()
                .getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), pixels, 0, w);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, w, h, pixels, 0, w);
        ImageIO.write(out, "png", new File(name));
    }
}

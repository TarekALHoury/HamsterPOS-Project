package edu.csc320.pos;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.database.Database;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.stage.Stage;

/** Run from a temporary directory; exercises both Sales click handlers with seeded data. */
public class ProductClickCheck {
    public static void main(String[] args) {
        Platform.startup(
                () ->
                        Platform.runLater(
                                () -> {
                                    try (Database db = new Database()) {
                                        db.initialize();
                                        Stage stage = new Stage();
                                        AppState app = new AppState(stage, db);
                                        app.setUser(db.userData().authenticate("1234"));
                                        app.startOrder(null);
                                        app.showSales();
                                        Parent root = stage.getScene().getRoot();
                                        root.applyCss();
                                        root.layout();
                                        var with =
                                                db.productData().products(true).stream()
                                                        .filter(
                                                                p ->
                                                                        !db.addOnData()
                                                                                        .addOnsForProduct(
                                                                                                p
                                                                                                        .id())
                                                                                        .isEmpty()
                                                                                && p.stock() > 0)
                                                        .findFirst()
                                                        .orElseThrow();
                                        var without =
                                                db.productData().products(true).stream()
                                                        .filter(
                                                                p ->
                                                                        db.addOnData()
                                                                                        .addOnsForProduct(
                                                                                                p
                                                                                                        .id())
                                                                                        .isEmpty()
                                                                                && p.stock() > 0)
                                                        .findFirst()
                                                        .orElseThrow();
                                        Node cart = root.lookup(".sales-cart");
                                        click(root, with.name());
                                        if (root.lookup(".custom-panel") == null)
                                            throw new AssertionError("Customization did not open");
                                        if (root.lookup(".modal-overlay") != null
                                                || root.lookup(".product-card") != null)
                                            throw new AssertionError(
                                                    "Customization must replace the product area"
                                                            + " without an overlay");
                                        if (root.lookup(".sales-cart") != cart
                                                || !app.cart().isEmpty())
                                            throw new AssertionError(
                                                    "Opening customization changed cart");
                                        root.lookupAll(".button").stream()
                                                .filter(
                                                        n ->
                                                                n
                                                                                instanceof
                                                                                javafx.scene.control
                                                                                                .Button
                                                                                        b
                                                                        && b.getText()
                                                                                .equals("Cancel"))
                                                .map(n -> (javafx.scene.control.Button) n)
                                                .findFirst()
                                                .orElseThrow()
                                                .fire();
                                        click(root, without.name());
                                        if (app.cart().size() != 1
                                                || app.cart().getFirst().product().id()
                                                        != without.id())
                                            throw new AssertionError("Plain product not added");
                                        if (root.lookup(".sales-cart") != cart)
                                            throw new AssertionError("Cart was replaced");
                                        app.stop();
                                        stage.close();
                                        System.out.println(
                                                "PASS: add-on product opens customization; plain"
                                                        + " product adds to existing cart");
                                        Platform.exit();
                                    } catch (Throwable ex) {
                                        ex.printStackTrace();
                                        System.exit(1);
                                    }
                                }));
    }

    private static void click(Parent root, String name) {
        Node card =
                root.lookupAll(".product-card").stream()
                        .filter(
                                n ->
                                        n.lookupAll(".product-name").stream()
                                                .anyMatch(
                                                        label ->
                                                                label instanceof Label l
                                                                        && l.getText()
                                                                                .equals(name)))
                        .findFirst()
                        .orElseThrow();
        card.getOnMouseClicked().handle(null);
    }
}

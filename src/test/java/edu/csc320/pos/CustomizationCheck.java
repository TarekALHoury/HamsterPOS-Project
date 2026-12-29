package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;
import static edu.csc320.pos.stock.CustomizationStore.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.sales.ProductOptionsPage;
import edu.csc320.pos.stock.AddOnsPage;
import edu.csc320.pos.stock.CustomizationStore;

import javafx.application.Application;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.util.*;

/**
 * Run from a temporary directory. Checks migration, snapshots, group editing and wizard rendering.
 */
public class CustomizationCheck {
    public static void main(String[] args) {
        Application.launch(Check.class, args);
    }

    public static class Check extends InventoryUiCheck.CheckApp {
        @Override
        public void start(Stage window) {
            stage = window;
            db = new Database();
            db.initialize();
            app = new AppState(stage, db);
            app.setUser(db.userData().authenticate("1234"));
            CustomizationStore store = new CustomizationStore(db);
            Product p = db.productData().products(false).get(0);
            store.save(
                    null,
                    new Group("Test Group", false, "Details", true),
                    List.of(new Option("Original option", 2, "Description")),
                    Set.of(p.id()));
            List<AddOn> opts =
                    db.addOnData().addOnsForProduct(p.id()).stream()
                            .filter(a -> a.groupName().equals("Test Group"))
                            .toList();
            check(opts.size() == 1, "Assignment");
            app.show(new ProductOptionsPage(app, p, opts).view(), "Customize");
            root = (StackPane) stage.getScene().getRoot();
            layout();
            Button confirm =
                    (Button)
                            root.lookupAll(".button").stream()
                                    .filter(
                                            n ->
                                                    n instanceof Button b
                                                            && b.getText()
                                                                    .startsWith("Add to cart"))
                                    .findFirst()
                                    .orElseThrow();
            check(confirm.isDisabled(), "Required multiple-choice group blocks confirmation");
            ((CheckBox) root.lookup(".check-box")).fire();
            check(!confirm.isDisabled(), "Required group accepts checkbox selection");
            CartItem item = new CartItem(p, 1, opts);
            int order =
                    db.orderData().saveOpenOrder(app.user(), null, List.of(item), null, 0, null);
            store.save(
                    "Test Group",
                    new Group("Renamed Group", true, "", false),
                    List.of(new Option("Changed option", 5, "")),
                    Set.of(p.id()));
            CartItem loaded = db.orderData().loadCart(order).get(0);
            check(
                    loaded.optionText().equals("Original option")
                            && loaded.unitPrice() == item.unitPrice(),
                    "Historical option name and price preserved");
            check(
                    db.addOnData().addOnsForProduct(p.id()).stream()
                            .anyMatch(a -> a.name().equals("Changed option")),
                    "Updated group assignment");
            store.delete("Renamed Group");
            check(
                    db.orderData().loadCart(order).get(0).optionText().equals("Original option"),
                    "Deleted groups preserve receipts");
            app.show(new AddOnsPage(app).view(), "Add-ons");
            root = (StackPane) stage.getScene().getRoot();
            later(
                    () -> {
                        shot("groups.png");
                        button("Create Group").fire();
                        layout();
                        shot("wizard-details.png");
                        List<TextField> fields =
                                root.lookupAll(".text-field").stream()
                                        .filter(n -> n instanceof TextField)
                                        .map(n -> (TextField) n)
                                        .toList();
                        fields.stream()
                                .filter(
                                        f ->
                                                f.getPromptText() == null
                                                        || f.getPromptText().isBlank())
                                .findFirst()
                                .orElseThrow()
                                .setText("Wizard group");
                        ((ToggleButton)
                                        root.lookupAll(".choice-card").stream()
                                                .filter(
                                                        n ->
                                                                "Multiple choice"
                                                                        .equals(
                                                                                ((ToggleButton) n)
                                                                                        .getAccessibleText()))
                                                .findFirst()
                                                .orElseThrow())
                                .fire();
                        button("Next").fire();
                        later(
                                () -> {
                                    layout();
                                    TextField price =
                                            (TextField)
                                                    root.lookupAll(".text-field").stream()
                                                            .filter(
                                                                    x ->
                                                                            x instanceof TextField f
                                                                                    && "0.00"
                                                                                            .equals(
                                                                                                    f
                                                                                                            .getPromptText()))
                                                            .findFirst()
                                                            .orElseThrow();
                                    check(price.getText().isEmpty(), "New price empty");
                                    price.setText("2.50");
                                    check(price.getText().equals("2.50"), "Decimal accepted");
                                    price.setText("abc");
                                    check(price.getText().equals("2.50"), "Invalid input rejected");
                                    price.clear();
                                    shot("wizard-options.png");
                                    button("Back").fire();
                                    button("Cancel").fire();
                                    check(
                                            root.lookup(".section-navigation") != null,
                                            "Shared navigation");
                                    app.stop();
                                    db.close();
                                    stage.close();
                                    System.out.println(
                                            "PASS: group migration/edit/delete, product"
                                                + " assignments, historic prices/names and wizard"
                                                + " steps");
                                });
                    });
        }
    }
}

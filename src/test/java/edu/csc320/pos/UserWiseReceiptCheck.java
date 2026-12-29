package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.register.UserWiseDetailsPage;

import javafx.application.Application;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Manual JavaFX check for the shared ticket popups in Close Cash. */
public class UserWiseReceiptCheck {
    public static void main(String[] args) {
        if (Files.exists(Path.of("data/restaurant-pos.db")))
            throw new IllegalStateException("Use an empty temporary directory.");
        Application.launch(Check.class, args);
    }

    public static class Check extends InventoryUiCheck.CheckApp {
        int saleId;

        @Override
        public void start(Stage window) {
            stage = window;
            db = new Database();
            db.initialize();
            app = new AppState(stage, db);
            app.setUser(db.userData().authenticate("1234"));
            Product product = db.productData().products(true).get(0);
            CartItem line = new CartItem(product, 1, List.of());
            saleId =
                    db.checkoutData()
                            .completeSale(
                                    app.user(),
                                    null,
                                    List.of(line),
                                    null,
                                    line.total(),
                                    0,
                                    null,
                                    "CASH");
            try {
                app.show(
                        new UserWiseDetailsPage(app).view(db.registers().activeId()),
                        "User Wise Details");
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
            root = (StackPane) stage.getScene().getRoot();
            later(this::verify);
        }

        void verify() {
            layout();
            TableView<?> table = (TableView<?>) root.lookup("#history-table");
            check(
                    table != null && table.getItems().size() == 1,
                    "User Wise table has selected register sale");
            Button receipt = (Button) table.lookup(".history-receipt-button");
            check(receipt != null, "Shared receipt icon is rendered");
            receipt.fire();
            layout();
            check(
                    root.lookup("#history-receipt-overlay") != null
                            && root.lookupAll(".label").stream()
                                    .anyMatch(
                                            n ->
                                                    ((Label) n)
                                                            .getText()
                                                            .equals("Receipt #" + saleId)),
                    "Receipt icon opens receipt directly");
            check(button("Reprint") != null, "Reprint action is available");
            button("Order Details").fire();
            layout();
            check(button("Edit Ticket") != null, "Order Details opens paid ticket actions");
            button("Refund Sale").fire();
            button("Cancel").fire();
            check(
                    db.historyData().sales("").stream()
                            .anyMatch(s -> s.id() == saleId && s.status().equals("COMPLETED")),
                    "Cancel preserves paid sale");
            button("Refund Sale").fire();
            button("Refund").fire();
            layout();
            check(
                    table.getItems().size() == 1
                            && ((SaleSummary) table.getItems().get(0)).status().equals("REFUNDED"),
                    "User Wise table refreshes after refund");
            button("Close").fire();
            app.stop();
            db.close();
            stage.close();
            System.out.println(
                    "PASS: User Wise receipt icon, shared actions, cancel and refreshed refund"
                            + " state");
        }
    }
}

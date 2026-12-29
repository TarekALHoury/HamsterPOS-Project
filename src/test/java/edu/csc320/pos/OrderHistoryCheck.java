package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.database.CheckoutData;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.history.EditSalesPage;

import javafx.application.Application;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.List;

/** Manual JavaFX integration check. Refuses to run against an existing database. */
public class OrderHistoryCheck {
    public static void main(String[] args) {
        if (Files.exists(Path.of("data/restaurant-pos.db")))
            throw new IllegalStateException("Run in an empty temporary directory.");
        Application.launch(Check.class, args);
    }

    public static class Check extends InventoryUiCheck.CheckApp {
        int paid, refunded, voided, older, legacy;

        @Override
        public void start(Stage window) {
            stage = window;
            db = new Database();
            db.initialize();
            app = new AppState(stage, db);
            app.setUser(db.userData().authenticate("1234"));
            paid = sale(0, true);
            refunded = sale(1, true);
            db.historyData().refund(refunded, "Test refund");
            voided = sale(10, true);
            db.historyData().voidSale(voided);
            older = sale(29, true);
            legacy = sale(40, false);
            app.show(new EditSalesPage(app).view(), "Order History");
            root = (StackPane) stage.getScene().getRoot();
            stage.setWidth(1320);
            stage.setHeight(900);
            later(this::filters);
        }

        int sale(int days, boolean modern) {
            Product p = db.productData().products(true).get(0);
            CartItem item =
                    new CartItem(p, 2, List.of(new AddOn(0, "Extras", "Extra cheese", 1, false)));
            item.applyFixedDiscount(1);
            Customer customer = db.customerData().addCustomer("History Customer " + days, "555");
            double total = item.total() - 1;
            int id =
                    modern
                            ? db.checkoutData()
                                    .completeSale(
                                            app.user(),
                                            db.tableData().tables("Main Floor").get(0),
                                            List.of(item),
                                            null,
                                            List.of(
                                                    new CheckoutData.SalePayment(
                                                            "CASH",
                                                            "USD",
                                                            BigDecimal.valueOf(total + 5),
                                                            BigDecimal.valueOf(total + 5),
                                                            BigDecimal.valueOf(89500))),
                                            1,
                                            customer.id())
                            : db.checkoutData()
                                    .completeSale(
                                            app.user(),
                                            null,
                                            List.of(item),
                                            null,
                                            total,
                                            1,
                                            customer.id());
            try (var s =
                    db.connection()
                            .prepareStatement("UPDATE orders SET completed_at=? WHERE id=?")) {
                s.setString(1, LocalDate.now().minusDays(days).atTime(12, 30).toString());
                s.setInt(2, id);
                s.executeUpdate();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            return id;
        }

        TilePane cards() {
            return (TilePane) root.lookup("#history-cards");
        }

        ComboBox<String> dates() {
            return (ComboBox<String>) root.lookup("#history-date-filter");
        }

        TextField search() {
            return (TextField) root.lookup("#history-search");
        }

        ToggleButton mode(String text) {
            return (ToggleButton)
                    root.lookupAll(".toggle-button").stream()
                            .filter(n -> text.equals(n.getAccessibleText()))
                            .findFirst()
                            .orElseThrow();
        }

        void expect(int count) {
            check(
                    cards() != null && cards().getChildren().size() == count,
                    "Expected "
                            + count
                            + " order cards, got "
                            + (cards() == null ? "no pane" : cards().getChildren().size())
                            + " for query="
                            + search().getText());
        }

        void open(int id) {
            var card = root.lookup("#order-card-" + id);
            check(card != null, "Order card exists");
            card.fireEvent(
                    new MouseEvent(
                            MouseEvent.MOUSE_CLICKED,
                            0,
                            0,
                            0,
                            0,
                            MouseButton.PRIMARY,
                            1,
                            false,
                            false,
                            false,
                            false,
                            false,
                            false,
                            false,
                            false,
                            false,
                            false,
                            null));
            layout();
            check(root.lookup("#history-receipt-overlay") != null, "Receipt opens");
        }

        String labels() {
            return root.lookupAll(".label").stream()
                    .filter(n -> n instanceof Label)
                    .map(n -> ((Label) n).getText())
                    .reduce("", (a, b) -> a + "\n" + b);
        }

        void filters() {
            layout();
            expect(5);
            check(
                    cards().getChildren().get(0).getId().equals("order-card-" + paid),
                    "Newest first, not highest id");
            dates().setValue("Today");
            expect(1);
            dates().setValue("Yesterday");
            expect(1);
            dates().setValue("Last 7 Days");
            expect(2);
            dates().setValue("Last 30 Days");
            expect(4);
            dates().setValue("Custom Date Range");
            ((DatePicker) root.lookup("#history-from")).setValue(LocalDate.now().minusDays(10));
            ((DatePicker) root.lookup("#history-to")).setValue(LocalDate.now().minusDays(1));
            expect(2);
            ((DatePicker) root.lookup("#history-from")).setValue(LocalDate.now().plusDays(1));
            check(labels().contains("start date must"), "Invalid date feedback");
            button("OK").fire();
            dates().setValue("All Time");
            search().setText("History Customer 29");
            expect(1);
            search().setText("#" + paid);
            expect(1);
            search().setText("Main Floor");
            expect(4);
            search().setText("Fast Sale");
            expect(1);
            search().clear();
            mode("Table view").fire();
            TableView<?> t = (TableView<?>) root.lookup("#history-table");
            check(t.getItems().size() == 5, "Table shares results");
            search().setText("History Customer 29");
            check(t.getItems().size() == 1, "Table search");
            search().clear();
            layout();
            TableRow<?> row =
                    (TableRow<?>)
                            t.lookupAll(".table-row-cell").stream()
                                    .filter(n -> n instanceof TableRow<?> r && !r.isEmpty())
                                    .findFirst()
                                    .orElseThrow();
            row.getOnMouseClicked()
                    .handle(
                            new MouseEvent(
                                    MouseEvent.MOUSE_CLICKED,
                                    5,
                                    5,
                                    5,
                                    5,
                                    MouseButton.PRIMARY,
                                    2,
                                    false,
                                    false,
                                    false,
                                    false,
                                    false,
                                    false,
                                    false,
                                    false,
                                    false,
                                    false,
                                    null));
            check(root.lookup("#history-receipt-overlay") != null, "Table row opens details");
            button("Close").fire();
            Button receiptIcon = (Button) t.lookup(".history-receipt-button");
            check(receiptIcon != null, "Table receipt icon rendered");
            receiptIcon.fire();
            check(labels().contains("Receipt #"), "Table icon opens receipt");
            button("Close").fire();
            mode("Grid view").fire();
            layout();
            shot("history-light.png");
            open(paid);
            check(
                    labels().contains("Add-ons: Extra cheese")
                            && labels().contains("Item discount:")
                            && labels().contains("Order discount")
                            && labels().contains("Cash received")
                            && labels().contains("$5.00"),
                    "Receipt includes saved lines, discounts and change");
            shot("history-receipt.png");
            button("Edit Ticket").fire();
            check(
                    root.lookup("#history-ticket-editor-overlay") != null,
                    "Paid ticket opens safe correction editor");
            button("Save Correction").fire();
            check(
                    root.lookup("#history-ticket-editor-overlay") == null
                            && root.lookup("#history-receipt-overlay") != null,
                    "Saving a same-total correction returns to Order Details");
            button("Close").fire();
            open(paid);
            button("Refund Sale").fire();
            button("Cancel").fire();
            check(
                    db.historyData().sales("").stream()
                            .filter(s -> s.id() == paid)
                            .findFirst()
                            .orElseThrow()
                            .status()
                            .equals("COMPLETED"),
                    "Cancel preserves order");
            button("Refund Sale").fire();
            button("Refund").fire();
            check(
                    labels().contains("Refunded")
                            && root.lookup("#history-receipt-overlay") != null,
                    "Refund refreshes popup");
            button("Close").fire();
            open(older);
            button("Void Sale").fire();
            button("Void").fire();
            check(
                    labels().contains("Voided") && root.lookup("#history-receipt-overlay") != null,
                    "Void refreshes popup");
            button("Close").fire();
            open(legacy);
            check(labels().contains("Cash received (USD base)"), "Legacy payment fallback");
            button("Close").fire();
            var card = (VBox) root.lookup("#order-card-" + refunded);
            ((Button) card.lookup(".history-receipt-button")).fire();
            layout();
            check(
                    labels().contains("Receipt #" + refunded) && button("Reprint") != null,
                    "Icon opens preview with reprint");
            button("Order Details").fire();
            check(
                    labels().contains("Order #" + refunded)
                            && root.lookup("#history-receipt-overlay") != null,
                    "Preview returns to read-only refunded details");
            button("Close").fire();
            app.setDarkMode(true);
            app.show(new EditSalesPage(app).view(), "Order History");
            root = (StackPane) stage.getScene().getRoot();
            later(
                    () -> {
                        shot("history-dark.png");
                        stage.setWidth(960);
                        stage.setHeight(640);
                        later(
                                () -> {
                                    layout();
                                    check(
                                            cards().getPrefTileWidth() > 250,
                                            "Responsive card width");
                                    shot("history-small.png");
                                    open(paid);
                                    shot("history-receipt-dark-small.png");
                                    app.stop();
                                    db.close();
                                    stage.close();
                                    System.out.println(
                                            "PASS: filters, views, responsive cards, receipt"
                                                + " preview, legacy payments, refund/cancel, void"
                                                + " and themes");
                                });
                    });
        }
    }
}

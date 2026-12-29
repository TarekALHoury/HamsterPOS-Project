package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.stock.InventoryPage;
import edu.csc320.pos.stock.StockPage;

import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.event.Event;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;

import javax.imageio.ImageIO;

/** Manual JavaFX integration check. Run in a temporary directory. */
public class InventoryUiCheck {
    public static void main(String[] args) {
        Application.launch(CheckApp.class, args);
    }

    public static class CheckApp extends Application {
        AppState app;
        Database db;
        Stage stage;
        StackPane root;

        void check(boolean b, String message) {
            if (!b) throw new AssertionError(message);
        }

        void later(Runnable action) {
            PauseTransition p = new PauseTransition(Duration.millis(350));
            p.setOnFinished(
                    e -> {
                        try {
                            action.run();
                        } catch (Throwable ex) {
                            ex.printStackTrace();
                            System.exit(1);
                        }
                    });
            p.play();
        }

        Button button(String text) {
            return root.lookupAll(".button").stream()
                    .filter(n -> n instanceof Button b && text.equals(b.getText()))
                    .map(n -> (Button) n)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Missing " + text));
        }

        void layout() {
            root.applyCss();
            root.layout();
        }

        void shot(String file) {
            try {
                layout();
                WritableImage image = root.snapshot(null, null);
                BufferedImage out =
                        new BufferedImage(
                                (int) image.getWidth(),
                                (int) image.getHeight(),
                                BufferedImage.TYPE_INT_ARGB);
                int[] pixels = new int[out.getWidth() * out.getHeight()];
                image.getPixelReader()
                        .getPixels(
                                0,
                                0,
                                out.getWidth(),
                                out.getHeight(),
                                PixelFormat.getIntArgbInstance(),
                                pixels,
                                0,
                                out.getWidth());
                out.setRGB(0, 0, out.getWidth(), out.getHeight(), pixels, 0, out.getWidth());
                ImageIO.write(out, "png", Path.of(file).toFile());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        @Override
        public void start(Stage stage) {
            this.stage = stage;
            db = new Database();
            db.initialize();
            app = new AppState(stage, db);
            app.setUser(db.userData().authenticate("1234"));
            app.show(new InventoryPage(app).view(), "Inventory");
            root = (StackPane) stage.getScene().getRoot();
            later(this::ticketChecks);
        }

        @SuppressWarnings("unchecked")
        void ticketChecks() {
            layout();
            TableView<ProductDetails> products =
                    (TableView<ProductDetails>) root.lookup("#inventory-products");
            TableView<CartItem> lines = (TableView<CartItem>) root.lookup("#inventory-ticket");
            check(
                    products.getItems().size() == db.productData().productDetailsList("").size(),
                    "All products visible");
            TextField search = (TextField) root.lookup("#inventory-search");
            search.setText("Caesar");
            check(
                    products.getItems().stream().allMatch(p -> p.name().contains("Caesar")),
                    "Live search");
            search.clear();
            layout();
            TableRow<ProductDetails> row =
                    (TableRow<ProductDetails>)
                            products.lookupAll(".table-row-cell").stream()
                                    .filter(n -> n instanceof TableRow<?> r && !r.isEmpty())
                                    .findFirst()
                                    .orElseThrow();
            MouseEvent click =
                    new MouseEvent(
                            MouseEvent.MOUSE_CLICKED,
                            5,
                            5,
                            5,
                            5,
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
                            null);
            row.getOnMouseClicked().handle(click);
            row.getOnMouseClicked().handle(click);
            check(
                    lines.getItems().size() == 1 && lines.getItems().get(0).quantity() == 2,
                    "Repeated clicks merge lines");
            TableColumn<CartItem, String>
                    quantity = (TableColumn<CartItem, String>) lines.getColumns().get(1),
                    price = (TableColumn<CartItem, String>) lines.getColumns().get(2);
            Event.fireEvent(
                    quantity,
                    new TableColumn.CellEditEvent<>(
                            lines,
                            new TablePosition<>(lines, 0, quantity),
                            TableColumn.editCommitEvent(),
                            "3"));
            Event.fireEvent(
                    price,
                    new TableColumn.CellEditEvent<>(
                            lines,
                            new TablePosition<>(lines, 0, price),
                            TableColumn.editCommitEvent(),
                            "2.50"));
            check(
                    lines.getItems().get(0).subtotal() == 7.5,
                    "Inline quantity and price calculations");
            lines.getSelectionModel().selectFirst();
            button("Discount").fire();
            layout();
            check(root.lookup(".discount-dialog") != null, "Shared discount shown");
            button("Apply").fire();
            shot("inventory-light.png");
            button("Hold Ticket").fire();
            check(lines.getItems().isEmpty(), "Holding clears workspace");
            button("Ticket List").fire();
            layout();
            TableView<?> held =
                    (TableView<?>)
                            root.lookupAll(".table-view").stream()
                                    .filter(n -> n != products && n != lines)
                                    .findFirst()
                                    .orElseThrow();
            held.getSelectionModel().selectFirst();
            button("Reopen").fire();
            check(lines.getItems().size() == 1, "Reopen held ticket");
            button("Settle").fire();
            layout();
            check(root.lookup("#payment-overlay") != null, "Shared payment shown");
            button("+ Add Payment").fire();
            button("Pay $7.50").fire();
            check(lines.getItems().isEmpty(), "Payment completes inventory ticket");
            button("Show History").fire();
            layout();
            shot("inventory-history.png");
            button("Close").fire();
            ((Button) root.lookup(".menu-button")).fire();
            later(
                    () -> {
                        shot("sidebar-light.png");
                        check(
                                ((Region) root.lookup(".app-sidebar"))
                                        .getBackground()
                                        .getFills()
                                        .get(0)
                                        .getFill()
                                        .equals(javafx.scene.paint.Color.WHITE),
                                "Light sidebar");
                        app.setDarkMode(true);
                        app.show(new InventoryPage(app).view(), "Inventory");
                        later(this::darkChecks);
                    });
        }

        void darkChecks() {
            shot("inventory-dark.png");
            ((Button) root.lookup(".menu-button")).fire();
            later(
                    () -> {
                        shot("sidebar-dark.png");
                        check(
                                !((Region) root.lookup(".app-sidebar"))
                                        .getBackground()
                                        .getFills()
                                        .get(0)
                                        .getFill()
                                        .equals(javafx.scene.paint.Color.WHITE),
                                "Dark sidebar");
                        stage.setMaximized(true);
                        later(
                                () -> {
                                    app.show(new StockPage(app).view(), "Stock");
                                    check(stage.isMaximized(), "Maximize preserved");
                                    stage.setMaximized(false);
                                    stage.setFullScreen(true);
                                    later(
                                            () -> {
                                                app.show(
                                                        new InventoryPage(app).view(), "Inventory");
                                                check(stage.isFullScreen(), "Fullscreen preserved");
                                                stage.setFullScreen(false);
                                                stage.setWidth(960);
                                                stage.setHeight(640);
                                                later(
                                                        () -> {
                                                            shot("inventory-small.png");
                                                            app.stop();
                                                            db.close();
                                                            stage.close();
                                                            System.out.println(
                                                                    "PASS: rendered themes, ticket"
                                                                        + " editing, search,"
                                                                        + " merging, hold/reopen,"
                                                                        + " shared"
                                                                        + " discount/payment,"
                                                                        + " history, resizing and"
                                                                        + " window state");
                                                        });
                                            });
                                });
                    });
        }
    }
}

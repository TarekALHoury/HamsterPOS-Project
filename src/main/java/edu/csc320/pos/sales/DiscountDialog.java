package edu.csc320.pos.sales;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;

/** Popup with a number pad for a percentage or fixed discount, on one line or the whole order. */
public final class DiscountDialog {
    /** Not meant to be created. */
    private DiscountDialog() {}

    /** Discount for the current sale. */
    public static void show(AppState app, CartItem selected, Runnable applied) {
        if (!(app.user() != null && app.cart() != null) || app.cart().isEmpty()) {
            ScreenUtil.error("Cart is empty", "Add an item before applying a discount.");
            return;
        }
        show(
                app,
                selected,
                () -> Math.max(0, app.subtotal() - app.itemDiscounts()),
                app::setOrderDiscount,
                () -> {
                    app.persistCurrentTableOrder();
                    applied.run();
                });
    }

    /** The general version, also used for inventory tickets. */
    public static void show(
            AppState app,
            CartItem selected,
            java.util.function.DoubleSupplier discountBase,
            java.util.function.DoubleConsumer orderDiscount,
            Runnable applied) {
        StackPane host = (StackPane) appRoot(selected, app);
        if (host == null) return;
        StackPane overlay = new StackPane();
        overlay.getStyleClass().add("modal-overlay");
        VBox card = new VBox();
        card.getStyleClass().add("discount-dialog");
        card.setMinSize(900, 534);
        card.setPrefSize(900, 534);
        card.setMaxSize(900, 534);
        card.setPadding(new Insets(28));
        Label title = ScreenUtil.heading("Item Discount");
        Label itemName = new Label(selected == null ? "Current order" : selected.product().name());
        itemName.getStyleClass().add("dialog-subtitle");
        ToggleButton item = new ToggleButton("◇  This Item"),
                order = new ToggleButton("▤  Entire Order");
        ToggleGroup scope = new ToggleGroup();
        item.setToggleGroup(scope);
        order.setToggleGroup(scope);
        item.setSelected(selected != null);
        order.setSelected(selected == null);
        item.setDisable(selected == null);
        ToggleButton percentage = new ToggleButton("%  Percentage"),
                fixed = new ToggleButton("$  Fixed Amount");
        ToggleGroup type = new ToggleGroup();
        percentage.setToggleGroup(type);
        fixed.setToggleGroup(type);
        percentage.setSelected(true);
        for (ToggleButton b : new ToggleButton[] {item, order, percentage, fixed}) {
            b.getStyleClass().add("discount-mode");
            b.setMaxWidth(Double.MAX_VALUE);
            ScreenUtil.addSubtleHover(b);
        }
        HBox scopes = new HBox(12, item, order), types = new HBox(12, percentage, fixed);
        scopes.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));
        types.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));
        Label amount = new Label("0%");
        amount.getStyleClass().add("discount-amount");
        StringBuilder input = new StringBuilder();
        GridPane keypad = new GridPane();
        keypad.setHgap(12);
        keypad.setVgap(12);
        keypad.setAlignment(Pos.CENTER);
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "."};
        for (int i = 0; i < keys.length; i++) {
            Button key = new Button(keys[i]);
            key.getStyleClass().add("discount-key");
            key.setOnAction(
                    e -> {
                        String value = key.getText();
                        if (value.equals("⌫")) {
                            if (!input.isEmpty()) input.deleteCharAt(input.length() - 1);
                        } else if (value.equals(".") && !input.toString().contains(".")) {
                            if (input.isEmpty()) input.append('0');
                            input.append('.');
                        } else if (!value.equals(".") && input.length() < 9) input.append(value);
                        updateAmount(amount, input, percentage.isSelected(), app);
                    });
            keypad.add(key, i % 3, i / 3);
        }
        percentage.setOnAction(e -> updateAmount(amount, input, true, app));
        fixed.setOnAction(e -> updateAmount(amount, input, false, app));
        Button clear = new Button("Clear"),
                cancel = new Button("Cancel"),
                apply = ScreenUtil.primary("Apply");
        clear.setOnAction(
                e -> {
                    input.setLength(0);
                    updateAmount(amount, input, percentage.isSelected(), app);
                });
        cancel.setOnAction(e -> host.getChildren().remove(overlay));
        apply.setOnAction(
                e -> {
                    try {
                        double value = input.isEmpty() ? 0 : Double.parseDouble(input.toString());
                        if (percentage.isSelected() && (value < 0 || value > 100))
                            throw new IllegalArgumentException(
                                    "Percentage must be between 0 and 100.");
                        if (value < 0)
                            throw new IllegalArgumentException("Discount cannot be negative.");
                        if (item.isSelected()) {
                            if (percentage.isSelected()) selected.applyPercentageDiscount(value);
                            else selected.applyFixedDiscount(value);
                        } else {
                            double base = discountBase.getAsDouble();
                            orderDiscount.accept(
                                    Math.min(
                                            base,
                                            percentage.isSelected()
                                                    ? base * value / 100.0
                                                    : value));
                        }
                        host.getChildren().remove(overlay);
                        applied.run();
                    } catch (Exception ex) {
                        ScreenUtil.error("Invalid discount", ex.getMessage());
                    }
                });
        HBox actions = new HBox(12, clear, cancel, apply);
        actions.getChildren()
                .forEach(
                        n -> {
                            HBox.setHgrow(n, Priority.ALWAYS);
                            ((Button) n).setMaxWidth(Double.MAX_VALUE);
                        });
        title.setStyle("-fx-font-size:32px;-fx-font-weight:bold;");
        itemName.setStyle("-fx-font-size:16px;-fx-text-fill:#65616d;-fx-font-weight:bold;");
        decorate(item, "This Item", "M3 12 L12 3 H20 V11 L11 20 Z M16 7 L16.01 7");
        decorate(
                order,
                "Entire Order",
                "M5 3 H19 V21 L16 19 L13 21 L10 19 L7 21 L5 19 Z M8 7 H16 M8 11 H16 M8 15 H14");
        decorate(
                percentage,
                "Percentage",
                "M5 19 L19 5 M8 6 A2 2 0 1 0 4 6 A2 2 0 1 0 8 6 M20 18 A2 2 0 1 0 16 18 A2 2 0 1 0"
                        + " 20 18");
        decorate(
                fixed,
                "Fixed Amount",
                "M12 2 V22 M18 6 C16 2 6 3 6 8 C6 13 18 10 18 16 C18 21 7 22 5 17");
        for (Button b : new Button[] {clear, cancel, apply}) {
            b.setPrefWidth(130);
            b.setMinHeight(76);
            b.setStyle(
                    "-fx-font-size:21px;-fx-font-weight:bold;-fx-effect:dropshadow(gaussian,rgba(0,0,0,.28),0,0,3,4);");
        }
        amount.setMaxWidth(Double.MAX_VALUE);
        amount.setMinHeight(90);
        amount.setStyle("-fx-font-size:48px;-fx-font-weight:bold;");
        VBox headings = new VBox(3, title, itemName);
        headings.setPadding(new Insets(0, 0, 8, 0));
        VBox left = new VBox(16, headings, scopes, types, amount, actions);
        left.setPrefWidth(410);
        left.setMinWidth(410);
        left.setAlignment(Pos.CENTER_LEFT);
        keypad.setHgap(14);
        keypad.setVgap(20);
        for (Node key : keypad.getChildren()) key.setStyle("-fx-font-size:36px;");
        HBox layout = new HBox(54, left, keypad);
        layout.setAlignment(Pos.CENTER);
        card.getChildren().add(layout);
        // Scale the complete content uniformly only when the window is too small.
        javafx.scene.Group fitted = new javafx.scene.Group(card);
        javafx.beans.binding.DoubleBinding scale =
                javafx.beans.binding.Bindings.createDoubleBinding(
                        () ->
                                Math.min(
                                        1,
                                        Math.min(
                                                (host.getWidth() - 40) / 900,
                                                (host.getHeight() - 40) / 534)),
                        host.widthProperty(),
                        host.heightProperty());
        card.scaleXProperty().bind(scale);
        card.scaleYProperty().bind(scale);
        overlay.getChildren().add(fitted);
        host.getChildren().add(overlay);
    }

    /** Adds an icon to a toggle button. */
    private static void decorate(ToggleButton button, String text, String path) {
        SVGPath icon = new SVGPath();
        icon.setContent(path);
        icon.setFill(Color.TRANSPARENT);
        icon.setStrokeWidth(2);
        icon.strokeProperty()
                .bind(
                        javafx.beans.binding.Bindings.when(button.selectedProperty())
                                .then(Color.WHITE)
                                .otherwise(Color.web("#202024")));
        button.setText(text);
        button.setGraphic(icon);
        button.setGraphicTextGap(9);
        button.setPrefWidth(199);
        button.setMinHeight(72);
        button.setStyle(
                "-fx-font-size:16px;-fx-font-weight:bold;-fx-background-radius:8;-fx-effect:dropshadow(gaussian,rgba(0,0,0,.28),0,0,3,4);");
    }

    /** The window layer popups are added to. */
    private static Node appRoot(CartItem ignored, AppState app) {
        for (javafx.stage.Window w : javafx.stage.Window.getWindows())
            if (w.isShowing()
                    && w.getScene() != null
                    && w.getScene().getRoot() instanceof StackPane) return w.getScene().getRoot();
        return null;
    }

    /** Shows what was typed as % or money. */
    private static void updateAmount(
            Label label, StringBuilder input, boolean percent, AppState app) {
        String value = input.isEmpty() ? "0" : input.toString();
        label.setText(percent ? value + "%" : app.primaryMoney(parse(value)));
    }

    /** Text to number, 0 if invalid. */
    private static double parse(String value) {
        try {
            return Double.parseDouble(value);
        } catch (Exception e) {
            return 0;
        }
    }
}

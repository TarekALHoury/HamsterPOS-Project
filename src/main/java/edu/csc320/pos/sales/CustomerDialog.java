package edu.csc320.pos.sales;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;

import java.util.Arrays;

/** Popup to attach a customer to the order, or create a new one. */
public final class CustomerDialog {
    /** Not meant to be created. */
    private CustomerDialog() {}

    /** Builds the popup with a searchable list and a new-customer form. */
    public static void show(AppState app, Runnable changed) {
        StackPane host = currentHost();
        if (host == null) return;
        StackPane overlay = new StackPane();
        overlay.getStyleClass().add("modal-overlay");
        VBox card = new VBox(14);
        card.getStyleClass().add("customer-card");
        card.setMaxSize(500, Region.USE_PREF_SIZE);
        Runnable close = () -> host.getChildren().remove(overlay);
        java.util.function.Consumer<Customer> choose =
                customer -> {
                    app.setCustomer(customer);
                    persist(app);
                    close.run();
                    changed.run();
                };

        // Header
        Label title = new Label("Assign customer"),
                hint = new Label("Attach a customer to this sale");
        title.getStyleClass().add("customer-title");
        hint.getStyleClass().add("dashboard-muted");
        Button cross = new Button("✕");
        cross.getStyleClass().add("customer-close");
        cross.setAccessibleText("Close");
        cross.setOnAction(e -> close.run());
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox header = new HBox(10, new VBox(2, title, hint), gap, cross);
        header.setAlignment(Pos.TOP_LEFT);

        // Pick an existing customer
        TextField search = new TextField();
        search.setId("customer-search");
        search.setPromptText("Search by name or phone");
        ListView<Customer> list = new ListView<>();
        list.getStyleClass().add("customer-list");
        list.setPrefHeight(300);
        list.setCellFactory(
                view ->
                        new ListCell<>() {
                            @Override
                            protected void updateItem(Customer customer, boolean empty) {
                                super.updateItem(customer, empty);
                                setText(null);
                                if (empty || customer == null) {
                                    setGraphic(null);
                                    return;
                                }
                                Label avatar = new Label(initials(customer.name()));
                                avatar.getStyleClass().add("customer-avatar");
                                Label name = new Label(customer.name()),
                                        phone =
                                                new Label(
                                                        customer.phone() == null
                                                                        || customer.phone()
                                                                                .isBlank()
                                                                ? "No phone number"
                                                                : customer.phone());
                                name.getStyleClass().add("customer-name");
                                phone.getStyleClass().add("customer-phone");
                                Region space = new Region();
                                HBox.setHgrow(space, Priority.ALWAYS);
                                HBox row = new HBox(12, avatar, new VBox(2, name, phone), space);
                                row.setAlignment(Pos.CENTER_LEFT);
                                row.getStyleClass().add("customer-row");
                                if (app.customer() != null
                                        && app.customer().id() == customer.id()) {
                                    Label current = new Label("Current");
                                    current.getStyleClass().add("customer-tag");
                                    row.getChildren().add(current);
                                }
                                setGraphic(row);
                                setOnMouseClicked(
                                        e -> {
                                            if (e.getClickCount() == 2) choose.accept(customer);
                                        });
                            }
                        });
        Button add = new Button("+  New customer");
        add.setId("customer-new");
        add.getStyleClass().add("customer-add");
        add.setMaxWidth(Double.MAX_VALUE);
        Label nothing = new Label("No customers found");
        nothing.getStyleClass().add("dashboard-muted");
        list.setPlaceholder(nothing);
        Button remove = new Button("Remove customer"),
                cancel = new Button("Cancel"),
                assign = ScreenUtil.primary("Assign");
        remove.getStyleClass().add("customer-remove");
        remove.setOnAction(e -> choose.accept(null));
        cancel.setOnAction(e -> close.run());
        remove.setVisible(app.customer() != null);
        assign.setId("customer-assign");
        assign.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());
        assign.setOnAction(e -> choose.accept(list.getSelectionModel().getSelectedItem()));
        Region push = new Region();
        HBox.setHgrow(push, Priority.ALWAYS);
        HBox actions = new HBox(10, remove, push, cancel, assign);
        actions.setAlignment(Pos.CENTER_LEFT);
        VBox picker = new VBox(12, search, list, add, actions);

        // Create a new customer
        TextField name = new TextField(), phone = new TextField();
        name.setId("customer-name");
        name.setPromptText("Full name");
        phone.setPromptText("Optional");
        Label nameLabel = new Label("Name"), phoneLabel = new Label("Phone number");
        nameLabel.getStyleClass().add("form-label");
        phoneLabel.getStyleClass().add("form-label");
        Button back = new Button("Back"), save = ScreenUtil.primary("Save and assign");
        save.setId("customer-save");
        Region stretch = new Region();
        HBox.setHgrow(stretch, Priority.ALWAYS);
        HBox formActions = new HBox(10, stretch, back, save);
        VBox form = new VBox(8, nameLabel, name, phoneLabel, phone, formActions);
        VBox.setMargin(formActions, new Insets(12, 0, 0, 0));
        save.disableProperty().bind(name.textProperty().isEmpty());
        save.setOnAction(
                e -> {
                    try {
                        choose.accept(
                                app.db()
                                        .customerData()
                                        .addCustomer(name.getText(), phone.getText()));
                    } catch (Exception ex) {
                        ScreenUtil.error("Could not create customer", ex.getMessage());
                    }
                });

        Runnable showPicker =
                () -> {
                    title.setText("Assign customer");
                    hint.setText("Attach a customer to this sale");
                    card.getChildren().setAll(header, picker);
                    search.requestFocus();
                };
        back.setOnAction(e -> showPicker.run());
        add.setOnAction(
                e -> {
                    // Whatever was searched for is most likely the new customer's name or number.
                    String typed = search.getText().trim();
                    boolean number = typed.matches("[+\\d][\\d\\s-]*");
                    name.setText(number ? "" : typed);
                    phone.setText(number ? typed : "");
                    title.setText("New customer");
                    hint.setText("They will be assigned to this sale");
                    card.getChildren().setAll(header, form);
                    name.requestFocus();
                });
        Runnable load =
                () -> {
                    Customer selected = list.getSelectionModel().getSelectedItem();
                    list.getItems().setAll(app.db().customerData().customers(search.getText()));
                    list.getSelectionModel().clearSelection();
                    Customer wanted = selected != null ? selected : app.customer();
                    if (wanted != null)
                        list.getItems().stream()
                                .filter(c -> c.id() == wanted.id())
                                .findFirst()
                                .ifPresent(list.getSelectionModel()::select);
                    if (!search.getText().isBlank()
                            && list.getSelectionModel().isEmpty()
                            && !list.getItems().isEmpty()) list.getSelectionModel().selectFirst();
                };
        search.textProperty().addListener((o, a, b) -> load.run());
        overlay.addEventFilter(
                KeyEvent.KEY_PRESSED,
                e -> {
                    if (e.getCode() == KeyCode.ESCAPE) {
                        e.consume();
                        close.run();
                    } else if (e.getCode() == KeyCode.ENTER && !(e.getTarget() instanceof Button)) {
                        e.consume();
                        if (card.getChildren().contains(form)) {
                            if (!save.isDisabled()) save.fire();
                        } else if (!assign.isDisabled()) assign.fire();
                    }
                });
        load.run();
        overlay.getChildren().add(card);
        host.getChildren().add(overlay);
        showPicker.run();
    }

    /** First letters of the name, for the round avatar. */
    private static String initials(String name) {
        return Arrays.stream(name.trim().split("\\s+"))
                .filter(w -> !w.isEmpty())
                .limit(2)
                .map(w -> w.substring(0, w.offsetByCodePoints(0, 1)).toUpperCase())
                .reduce("", String::concat);
    }

    /** Saves the order so the customer change is kept. */
    private static void persist(AppState app) {
        if (!app.cart().isEmpty()) app.persistCurrentTableOrder();
    }

    /** The window layer popups are added to. */
    private static StackPane currentHost() {
        for (javafx.stage.Window w : javafx.stage.Window.getWindows())
            if (w.isShowing()
                    && w.getScene() != null
                    && w.getScene().getRoot() instanceof StackPane s) return s;
        return null;
    }
}

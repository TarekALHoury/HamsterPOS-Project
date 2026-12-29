package edu.csc320.pos.maintenance;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.Models;
import edu.csc320.pos.common.ReportDateFilter;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.database.UserData;

import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;

import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;

/** The Maintenance screen: a tile for each management screen and user report. */
public final class MaintenancePage {
    private static final String PERSON =
            "M12 11 A4 4 0 1 0 12 3 A4 4 0 1 0 12 11 M4 21 C4 12 20 12 20 21";
    private static final String REPORT =
            "M5 2 H15 L20 7 V22 H5 Z M15 2 V7 H20 M9 17 V13 M12.5 17 V11 M16 17 V15";
    private final AppState app;
    private final MaintenanceStore store;
    private final StackPane host = new StackPane();

    /** Keeps the app state and maintenance data. */
    public MaintenancePage(AppState app) {
        this.app = app;
        store = new MaintenanceStore(app.db());
    }

    /** Builds the screen starting at the tiles. */
    public Parent view() {
        menu();
        return ScreenUtil.shell(app, "Maintenance", host);
    }

    /** The Manage and Reports tiles. */
    private void menu() {
        VBox body =
                new VBox(
                        12,
                        group(
                                "Manage",
                                tile(
                                        "Business settings",
                                        "#6a1b9a",
                                        "M4 21 V9 L12 3 L20 9 V21 Z M9 21 V14 H15 V21",
                                        this::settings),
                                tile("Users", "#e07b00", PERSON, this::users),
                                tile(
                                        "Roles",
                                        "#1565c0",
                                        "M12 2 L20 5 V11 C20 17 16 20 12 22 C8 20 4 17 4 11 V5 Z M9"
                                                + " 12 L11 14 L15 9",
                                        this::roles),
                                tile(
                                        "Floors & tables",
                                        "#00838f",
                                        "M3 3 H10 V10 H3 Z M14 3 H21 V10 H14 Z M3 14 H10 V21 H3 Z"
                                                + " M14 14 H21 V21 H14 Z",
                                        this::floorPlan),
                                tile(
                                        "Cancel reasons",
                                        "#ad1457",
                                        "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3 M6 6 L18 18",
                                        this::reasons)),
                        group(
                                "Reports",
                                tile("Users", "#2e7d32", REPORT, this::userReport),
                                tile("Sales by user", "#2e7d32", REPORT, this::salesByUser),
                                tile("Voids by user", "#2e7d32", REPORT, this::voidsByUser),
                                tile(
                                        "User-wise payments",
                                        "#2e7d32",
                                        REPORT,
                                        this::paymentsByUser)));
        body.setPadding(new Insets(14, 18, 18, 18));
        ScrollPane scroll = new ScrollPane(body);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("history-scroll");
        host.getChildren().setAll(scroll);
    }

    /** A titled row of tiles. */
    private Node group(String title, Button... tiles) {
        TilePane pane = new TilePane(12, 12, tiles);
        pane.setPrefColumns(5);
        pane.setTileAlignment(Pos.CENTER_LEFT);
        return new VBox(8, ScreenUtil.heading(title), new Separator(), pane);
    }

    /** One tile with its icon. */
    private Button tile(String text, String color, String path, Runnable open) {
        SVGPath icon = new SVGPath();
        icon.setContent(path);
        icon.setFill(Color.TRANSPARENT);
        icon.setStroke(Color.web(color));
        icon.setStrokeWidth(2);
        icon.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        StackPane box = new StackPane(icon);
        box.setMinSize(32, 32);
        Button button = new Button(text, box);
        button.getStyleClass().add("maintenance-tile");
        button.setGraphicTextGap(12);
        button.setWrapText(true);
        button.setOnAction(e -> open.run());
        ScreenUtil.addSubtleHover(button);
        return button;
    }

    /** Replaces the tiles with one screen that has a Back button. */
    private void screen(String title, Node content, Node... actions) {
        Button back = new Button("← Back");
        back.setId("maintenance-back");
        back.setOnAction(e -> menu());
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox top = new HBox(12, back, ScreenUtil.heading(title), gap);
        top.setAlignment(Pos.CENTER_LEFT);
        top.getChildren().addAll(actions);
        VBox body = new VBox(12, top, content);
        body.setPadding(new Insets(12, 18, 18, 18));
        VBox.setVgrow(content, Priority.ALWAYS);
        host.getChildren().setAll(body);
    }

    /** Business settings. */
    private void settings() {
        var settings = new SettingsPage(app);
        ScrollPane scroll = new ScrollPane(settings.view());
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("history-scroll");
        screen("Business settings", scroll);
        backAsks(settings::dirty, "You changed settings without saving them.");
    }

    /** Lets the settings screen reopen itself after a theme change. */
    public void openSettings() {
        settings();
    }

    /** Makes Back confirm before unsaved changes are lost. */
    private void backAsks(java.util.function.BooleanSupplier unsaved, String message) {
        // The new screen has not been laid out yet, so reach the button through the node tree.
        Button back =
                (Button)
                        ((HBox) ((VBox) host.getChildren().getFirst()).getChildren().getFirst())
                                .getChildren()
                                .getFirst();
        back.setOnAction(
                e -> {
                    if (!unsaved.getAsBoolean()) menu();
                    else
                        ScreenUtil.confirmInApp("Discard changes?", message, "Discard", this::menu);
                });
    }

    /** List of users with edit and delete. */
    private void users() {
        TableView<MaintenanceStore.Account> table = table("No users.");
        column(table, "Name", MaintenanceStore.Account::name);
        column(table, "Role", MaintenanceStore.Account::role);
        actions(
                table,
                this::userForm,
                account ->
                        confirmDelete(
                                "Remove user?",
                                account.name()
                                        + " will no longer be able to sign in. Their sales stay in"
                                        + " the reports.",
                                () -> store.deactivate(account.id(), app.user()),
                                this::users));
        load(table, () -> store.users().stream().filter(MaintenanceStore.Account::active).toList());
        screen("Users", table, add("Add user", () -> userForm(null)));
    }

    /** Add or edit a user. */
    private void userForm(MaintenanceStore.Account account) {
        TextField name = new TextField(account == null ? "" : account.name());
        PasswordField pin = new PasswordField();
        ComboBox<String> role = new ComboBox<>();
        role.getItems().addAll("Admin", "Cashier");
        role.setValue(account == null ? "Cashier" : account.role());
        // Changing your own role could lock you out, so another Admin has to do it.
        role.setDisable(account != null && account.id() == app.user().id());
        pin.setPromptText(account == null ? "4–8 digits" : "Leave empty to keep the current PIN");
        form(
                account == null ? "Add user" : "Edit user",
                () -> {
                    if (account == null) {
                        if (name.getText().isBlank())
                            throw new IllegalArgumentException("User name is required.");
                        app.db()
                                .userData()
                                .createUser(name.getText().trim(), role.getValue(), pin.getText());
                    } else {
                        app.db()
                                .userData()
                                .updateUser(
                                        account.id(),
                                        name.getText(),
                                        role.getValue(),
                                        pin.getText());
                        if (account.id() == app.user().id()) {
                            app.setUser(
                                    new Models.User(
                                            account.id(), name.getText().trim(), account.role()));
                            app.show(view(), "Maintenance");
                        }
                    }
                    users();
                },
                new Label("Name"),
                name,
                new Label("Role"),
                role,
                new Label("PIN"),
                pin);
    }

    /** Tick what a Cashier may open. */
    private void roles() {
        Set<String> allowed = app.db().userData().cashierAccess();
        GridPane grid = new GridPane();
        grid.setHgap(48);
        grid.setVgap(14);
        grid.getStyleClass().add("card");
        grid.setPadding(new Insets(18));
        grid.addRow(
                0,
                ScreenUtil.heading("Screen"),
                ScreenUtil.heading("Admin"),
                ScreenUtil.heading("Cashier"));
        Map<String, CheckBox> boxes = new LinkedHashMap<>();
        List<String> areas = new ArrayList<>(UserData.CASHIER_AREAS);
        areas.add("Maintenance");
        for (String area : areas) {
            CheckBox admin = new CheckBox(), cashier = new CheckBox();
            admin.setSelected(true);
            admin.setDisable(true);
            cashier.setSelected(allowed.contains(area));
            cashier.setAccessibleText("Cashier can open " + area);
            // Anyone in Maintenance could make themselves Admin, so it stays Admin only.
            if (area.equals("Maintenance")) cashier.setDisable(true);
            else boxes.put(area, cashier);
            grid.addRow(grid.getRowCount(), new Label(area), admin, cashier);
        }
        Button save = ScreenUtil.primary("Save roles");
        save.setOnAction(
                e -> {
                    app.db()
                            .userData()
                            .saveCashierAccess(
                                    boxes.entrySet().stream()
                                            .filter(b -> b.getValue().isSelected())
                                            .map(Map.Entry::getKey)
                                            .toList());
                    ScreenUtil.info("Saved", "Cashier access updated. Sales is always available.");
                });
        screen(
                "Roles",
                new VBox(
                        12,
                        grid,
                        new Label("Everyone can use Sales. Maintenance is for Admins only.")),
                save);
    }

    /** The floors and tables editor. */
    private void floorPlan() {
        var plan = new FloorPlanPage(app, this);
        screen("Floors & tables", plan.view());
        backAsks(plan::dirty, "You moved tables without saving the layout.");
    }

    /** Reasons offered when refunding or voiding. */
    private void reasons() {
        TableView<MaintenanceStore.Reason> table =
                table("No reasons. Refunds and voids will not ask for one.");
        column(table, "Reason", MaintenanceStore.Reason::text);
        actions(
                table,
                this::reasonForm,
                reason ->
                        confirmDelete(
                                "Delete reason?",
                                "Delete \"" + reason.text() + "\"?",
                                () -> store.deleteReason(reason.id()),
                                this::reasons));
        load(table, store::reasons);
        screen("Cancel reasons", table, add("Add reason", () -> reasonForm(null)));
    }

    /** Add or edit a reason. */
    private void reasonForm(MaintenanceStore.Reason reason) {
        TextField text = new TextField(reason == null ? "" : reason.text());
        form(
                reason == null ? "Add reason" : "Edit reason",
                () -> {
                    store.saveReason(reason == null ? 0 : reason.id(), text.getText());
                    reasons();
                },
                new Label("Reason"),
                text);
    }

    /** Report: all users. */
    private void userReport() {
        TableView<MaintenanceStore.Account> table = table("No users.");
        column(table, "Name", MaintenanceStore.Account::name);
        column(table, "Role", MaintenanceStore.Account::role);
        column(table, "Status", a -> a.active() ? "Active" : "Removed");
        load(table, store::users);
        screen("Users", table);
    }

    /** Report: sales per user. */
    private void salesByUser() {
        TableView<MaintenanceStore.UserSales> table = table("No completed sales in this period.");
        column(table, "User", MaintenanceStore.UserSales::user);
        column(table, "Sales", r -> String.valueOf(r.sales()));
        column(table, "Total", r -> app.primaryMoney(r.total()));
        column(table, "Average sale", r -> app.primaryMoney(r.average()));
        dated("Sales by user", table, store::salesByUser);
    }

    /** Report: refunds, voids and removed items. */
    private void voidsByUser() {
        TableView<MaintenanceStore.VoidEntry> table =
                table("Nothing was voided or refunded in this period.");
        column(table, "Date / time", MaintenanceStore.VoidEntry::when);
        column(table, "User", MaintenanceStore.VoidEntry::user);
        column(table, "Type", MaintenanceStore.VoidEntry::type);
        column(table, "Order / item", MaintenanceStore.VoidEntry::item);
        column(table, "Amount", r -> r.amount() == null ? "–" : app.primaryMoney(r.amount()));
        column(table, "Reason / action", r -> r.details().isBlank() ? "–" : r.details());
        dated("Voids by user", table, store::voidsByUser);
    }

    /** Report: cash and card per user. */
    private void paymentsByUser() {
        TableView<MaintenanceStore.UserPayments> table =
                table("No completed sales in this period.");
        column(table, "User", MaintenanceStore.UserPayments::user);
        column(table, "Cash", r -> app.primaryMoney(r.cash()));
        column(table, "Card", r -> app.primaryMoney(r.card()));
        column(table, "Total", r -> app.primaryMoney(r.total()));
        dated("User-wise payments", table, store::paymentsByUser);
    }

    /** A report screen with a date filter. */
    private <T> void dated(
            String title, TableView<T> table, Function<ReportDateFilter.Period, List<T>> rows) {
        Label range = new Label();
        range.getStyleClass().add("dashboard-muted");
        var today = ReportDateFilter.preset("Today", LocalDate.now());
        Consumer<ReportDateFilter.Period> refresh =
                period -> {
                    range.setText(period.label());
                    load(table, () -> rows.apply(period));
                };
        var filter = new ReportDateFilter("Today", today, f -> refresh.accept(f.period()));
        filter.getStyleClass().add("dashboard-date");
        refresh.accept(today);
        screen(title, table, range, filter);
    }

    /** An empty table with a message. */
    private <T> TableView<T> table(String empty) {
        TableView<T> table = new TableView<>();
        table.setId("maintenance-table");
        table.setPlaceholder(new Label(empty));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        return table;
    }

    /** Adds a text column. */
    private <T> void column(TableView<T> table, String title, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setCellValueFactory(v -> new SimpleStringProperty(value.apply(v.getValue())));
        table.getColumns().add(column);
    }

    /** Adds the Edit and trash buttons column. */
    private <T> void actions(TableView<T> table, Consumer<T> edit, Consumer<T> delete) {
        TableColumn<T, Void> column = new TableColumn<>("Actions");
        column.setSortable(false);
        column.setMinWidth(130);
        column.setMaxWidth(150);
        column.setCellFactory(
                c ->
                        new TableCell<>() {
                            private final Button change = new Button("Edit"), remove = new Button();
                            private final HBox box = new HBox(8, change, remove);

                            {
                                SVGPath bin = new SVGPath();
                                bin.setContent(
                                        "M3 5 H19 M7 5 V2 H15 V5 M5 5 L6 20 H16 L17 5 M9 8 V17 M13"
                                                + " 8 V17");
                                bin.getStyleClass().add("trash-icon");
                                remove.setGraphic(bin);
                                remove.getStyleClass().add("product-delete");
                                remove.setAccessibleText("Delete");
                                box.setAlignment(Pos.CENTER_LEFT);
                                change.setOnAction(e -> edit.accept(getTableRow().getItem()));
                                remove.setOnAction(e -> delete.accept(getTableRow().getItem()));
                            }

                            @Override
                            protected void updateItem(Void item, boolean empty) {
                                super.updateItem(item, empty);
                                setGraphic(empty ? null : box);
                            }
                        });
        table.getColumns().add(column);
    }

    /** Fills a table. */
    private <T> void load(TableView<T> table, java.util.function.Supplier<List<T>> rows) {
        try {
            table.getItems().setAll(rows.get());
        } catch (Exception ex) {
            ScreenUtil.error("Could not load", ex.getMessage());
        }
    }

    /** The purple "Add" button. */
    private Button add(String text, Runnable open) {
        Button button = ScreenUtil.primary(text);
        button.setId("maintenance-add");
        button.setOnAction(e -> open.run());
        return button;
    }

    /** Confirms, deletes and reloads. */
    public void confirmDelete(String heading, String text, Runnable delete, Runnable refresh) {
        ScreenUtil.confirmInApp(
                heading,
                text,
                "Delete",
                () -> {
                    try {
                        delete.run();
                        refresh.run();
                    } catch (Exception ex) {
                        ScreenUtil.error("Could not delete", ex.getMessage());
                    }
                });
    }

    /** A popup form with Cancel and Save. */
    public void form(String title, Runnable save, Node... fields) {
        StackPane overlay = new StackPane();
        overlay.getStyleClass().add("modal-overlay");
        Button cancel = new Button("Cancel"), ok = ScreenUtil.primary("Save");
        ok.setDefaultButton(true);
        cancel.setCancelButton(true);
        cancel.setOnAction(e -> host.getChildren().remove(overlay));
        ok.setOnAction(
                e -> {
                    try {
                        save.run();
                        host.getChildren().remove(overlay);
                    } catch (Exception ex) {
                        ScreenUtil.error("Could not save", ex.getMessage());
                    }
                });
        HBox buttons = new HBox(10, cancel, ok);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        VBox card = ScreenUtil.card(ScreenUtil.heading(title));
        card.getChildren().addAll(fields);
        card.getChildren().add(buttons);
        for (Node field : fields)
            if (field instanceof Region region) region.setMaxWidth(Double.MAX_VALUE);
        card.getStyleClass().add("inventory-dialog");
        card.setMaxSize(400, Region.USE_PREF_SIZE);
        overlay.getChildren().add(card);
        host.getChildren().add(overlay);
    }
}

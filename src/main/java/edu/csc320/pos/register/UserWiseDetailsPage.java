package edu.csc320.pos.register;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.history.EditSalesPage;

import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.sql.*;
import java.util.*;

/** Tickets and totals of one register, filtered by user. */
public class UserWiseDetailsPage {
    private final AppState app;
    private final RegisterStore store;
    private final VBox users = new VBox(8), stats = new VBox(8);
    private final TableView<SaleSummary> tickets;
    private final TextField number = new TextField();
    private final EditSalesPage history;
    private final StackPane host = new StackPane();
    private int register, userId;

    /** Keeps the app state. */
    public UserWiseDetailsPage(AppState app) {
        this.app = app;
        store = app.db().registers();
        history = new EditSalesPage(app);
        tickets = history.registerTable(host, this::showUser);
    }

    /** Builds the screen for a register. */
    public Parent view(int selected) {
        register = selected;
        number.setText(Integer.toString(selected));
        number.setPromptText("Register number");
        number.setPrefWidth(110);
        Button search = ScreenUtil.primary("Search");
        search.setOnAction(e -> search());
        Button back = new Button("Back to Close Cash");
        back.setOnAction(e -> app.show(new CloseCashPage(app).view(register), "Close Cash"));
        HBox lookup = new HBox(8, number, search);
        Label registerLabel = new Label("Enter a register number to view its tickets");
        registerLabel.setWrapText(true);
        registerLabel.getStyleClass().add("form-label");
        VBox left = ScreenUtil.card(back, registerLabel, lookup, new Label("Users"), users);
        left.setMinWidth(240);
        left.setPrefWidth(260);
        tickets.setMinHeight(0);
        tickets.setMaxHeight(Double.MAX_VALUE);
        VBox right = ScreenUtil.card(stats, ScreenUtil.heading("Tickets"), tickets);
        HBox.setHgrow(right, Priority.ALWAYS);
        VBox.setVgrow(tickets, Priority.ALWAYS);
        right.setMaxWidth(Double.MAX_VALUE);
        right.setMinWidth(0);
        HBox content = new HBox(16, left, right);
        content.setPadding(new Insets(18));
        content.setFillHeight(true);
        host.getChildren().setAll(ScreenUtil.shell(app, "User Wise Details", content));
        refreshUsers();
        return host;
    }

    /** Jumps to another register number. */
    private void search() {
        try {
            int value = Integer.parseInt(number.getText().trim());
            store.session(value);
            register = value;
            showUser();
        } catch (NumberFormatException ex) {
            ScreenUtil.error("Invalid register number", "Enter a valid register number.");
        } catch (IllegalArgumentException ex) {
            ScreenUtil.error("Register not found", ex.getMessage());
        }
    }

    /** Lists the users as buttons. */
    private void refreshUsers() {
        users.getChildren().clear();
        addUser(0, "All Users");
        try (Statement s = app.db().connection().createStatement();
                ResultSet r = s.executeQuery("SELECT id,name FROM users ORDER BY name")) {
            while (r.next()) addUser(r.getInt(1), r.getString(2));
        } catch (SQLException ex) {
            ScreenUtil.error("Could not load users", ex.getMessage());
        }
        showUser();
    }

    /** One user button. */
    private void addUser(int id, String name) {
        Button button = new Button(name);
        button.setUserData(id);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setOnAction(
                e -> {
                    userId = id;
                    showUser();
                });
        users.getChildren().add(button);
    }

    /** Shows the chosen user's totals and tickets. */
    private void showUser() {
        for (var node : users.getChildren()) {
            node.getStyleClass().remove("register-user-selected");
            if (Objects.equals(node.getUserData(), userId))
                node.getStyleClass().add("register-user-selected");
        }
        stats.getChildren().clear();
        tickets.getItems().clear();
        RegisterStore.Session session = store.session(register);
        double salesTotal = 0, refunds = 0;
        int salesCount = 0;
        Map<Integer, SaleSummary> summaries = new HashMap<>();
        for (SaleSummary sale : app.db().historyData().sales("")) summaries.put(sale.id(), sale);
        String salesSql =
                "SELECT o.id,o.total FROM orders o WHERE o.register_id=? AND (?=0 OR o.user_id=?)"
                        + " ORDER BY o.completed_at DESC,o.id DESC";
        try (PreparedStatement p = app.db().connection().prepareStatement(salesSql)) {
            p.setInt(1, register);
            p.setInt(2, userId);
            p.setInt(3, userId);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    int orderId = r.getInt(1);
                    salesCount++;
                    salesTotal += r.getDouble(2);
                    SaleSummary sale = summaries.get(orderId);
                    if (sale != null) tickets.getItems().add(sale);
                }
            }
            try (PreparedStatement refundQuery =
                    app.db()
                            .connection()
                            .prepareStatement(
                                    "SELECT r.amount FROM refunds r WHERE r.register_id=? AND (?=0"
                                            + " OR r.user_id=?)")) {
                refundQuery.setInt(1, register);
                refundQuery.setInt(2, userId);
                refundQuery.setInt(3, userId);
                try (ResultSet r = refundQuery.executeQuery()) {
                    while (r.next()) refunds += r.getDouble(1);
                }
            }
        } catch (Exception ex) {
            ScreenUtil.error("Could not load register details", ex.getMessage());
        }
        String name =
                userId == 0
                        ? "All Users"
                        : users.getChildren().stream()
                                .filter(n -> Objects.equals(n.getUserData(), userId))
                                .map(n -> ((Button) n).getText())
                                .findFirst()
                                .orElse("User");
        stats.getChildren()
                .addAll(
                        ScreenUtil.heading(name + " · Register " + register),
                        new Label("Opened: " + session.openedAt().replace('T', ' ')),
                        new Label("Sales: " + salesCount),
                        new Label("Total sales: " + app.primaryMoney(salesTotal)),
                        new Label("Refunds: " + app.primaryMoney(refunds)));
    }
}

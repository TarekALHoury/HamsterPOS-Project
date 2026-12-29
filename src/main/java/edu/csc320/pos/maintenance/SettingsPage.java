package edu.csc320.pos.maintenance;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.ScreenUtil;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

/** Business name, currencies, opening cash and theme; shown inside Maintenance. */
public class SettingsPage {
    private final AppState app;
    private final TextField restaurant = new TextField(),
            rate = new TextField(),
            opening = new TextField();
    private final ToggleButton usd = ScreenUtil.toggle("Show US dollars"),
            lbp = ScreenUtil.toggle("Show Lebanese pounds"),
            dark = ScreenUtil.toggle("Dark theme");
    private final Label example = new Label(), status = new Label();
    private final Button save = ScreenUtil.primary("Save changes"), discard = new Button("Discard");
    private String savedState = "";

    /** Keeps the app state. */
    public SettingsPage(AppState app) {
        this.app = app;
    }

    /** Whether there are unsaved changes. */
    public boolean dirty() {
        return !state().equals(savedState);
    }

    /** Builds the four setting sections. */
    public Parent view() {
        restaurant.setId("settings-name");
        rate.setId("settings-rate");
        opening.setId("settings-opening");
        save.setId("settings-save");
        example.getStyleClass().add("settings-example");
        example.setWrapText(true);
        status.getStyleClass().add("dashboard-muted");

        VBox business =
                section(
                        "M4 21 V9 L12 3 L20 9 V21 Z M9 21 V14 H15 V21",
                        "Business",
                        "How your restaurant appears on receipts",
                        field("Business name", restaurant));
        VBox currencies =
                section(
                        "M12 2 V22 M17 6 C15 3 7 3 7 8 C7 13 17 11 17 16 C17 21 9 21 7 18",
                        "Currencies",
                        "What is shown when taking payment",
                        switchRow("US Dollar (USD)", usd),
                        switchRow("Lebanese Pound (LBP)", lbp),
                        new Separator(),
                        field("Exchange rate", unit("1 USD =", rate, "LBP")),
                        example);
        VBox register =
                section(
                        "M3 7 H21 V21 H3 Z M7 7 V3 H17 V7 M3 15 H21 M8 11 H16",
                        "Cash register",
                        "Money in the drawer when a register opens",
                        field("Opening cash", unit("$", opening, "USD")));
        VBox appearance =
                section(
                        "M20 14 A8 8 0 1 1 10 4 A6 6 0 0 0 20 14 Z",
                        "Appearance",
                        "How the app looks on this computer",
                        switchRow("Dark theme", dark));

        VBox left = new VBox(12, business, register, appearance), right = new VBox(12, currencies);
        GridPane grid = new GridPane();
        grid.setHgap(12);
        for (int i = 0; i < 2; i++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(50);
            grid.getColumnConstraints().add(column);
        }
        grid.addRow(0, left, right);

        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox footer = new HBox(10, status, gap, discard, save);
        footer.setAlignment(Pos.CENTER_LEFT);
        VBox page = new VBox(12, grid, footer);
        page.setPadding(new Insets(2, 4, 8, 2));
        page.setMaxWidth(1100);

        discard.setOnAction(e -> load());
        save.setOnAction(e -> save());
        for (TextField text : List.of(restaurant, rate, opening))
            text.textProperty().addListener((o, a, b) -> changed());
        for (ToggleButton toggle : List.of(usd, lbp, dark))
            toggle.selectedProperty().addListener((o, a, b) -> changed());
        load();
        return page;
    }

    /** Fills the form with the saved values. */
    private void load() {
        CurrencySettings currencies = app.currencySettings();
        restaurant.setText(app.db().settings().setting("restaurant_name"));
        rate.setText(plain(app.db().settings().setting("usd_lbp_rate")));
        opening.setText(app.db().settings().setting("opening_cash"));
        usd.setSelected(currencies.usdEnabled());
        lbp.setSelected(currencies.lbpEnabled());
        dark.setSelected(app.darkMode());
        savedState = state();
        changed();
    }

    /** All form values as one text, used to detect changes. */
    private String state() {
        return String.join(
                "\n",
                restaurant.getText(),
                rate.getText(),
                opening.getText(),
                "" + usd.isSelected(),
                "" + lbp.isSelected(),
                "" + dark.isSelected());
    }

    /** Enables Save and updates the exchange example. */
    private void changed() {
        boolean dirty = dirty();
        save.setDisable(!dirty);
        discard.setDisable(!dirty);
        status.setText(dirty ? "Unsaved changes" : "");
        try {
            double value = Double.parseDouble(rate.getText().trim().replace(",", ""));
            example.setText(
                    value > 0
                            ? String.format(
                                    Locale.US, "Example: a $10.00 bill is %,.0f LBP", 10 * value)
                            : "Enter a rate above zero.");
        } catch (NumberFormatException e) {
            example.setText("Enter the rate as a number.");
        }
    }

    /** Checks and saves the settings. */
    private void save() {
        try {
            if (restaurant.getText().isBlank())
                throw new IllegalArgumentException("Business name is required.");
            if (!usd.isSelected() && !lbp.isSelected())
                throw new IllegalArgumentException("Enable at least one currency.");
            double exchange =
                    ScreenUtil.number(rate.getText().replace(",", ""), "USD/LBP exchange rate");
            if (exchange <= 0)
                throw new IllegalArgumentException("Exchange rate must be positive.");
            if (ScreenUtil.number(opening.getText(), "Opening cash") < 0)
                throw new IllegalArgumentException("Opening cash must be zero or positive.");
            app.db().settings().saveSetting("restaurant_name", restaurant.getText().trim());
            app.db()
                    .settings()
                    .saveSetting("currency_usd_enabled", String.valueOf(usd.isSelected()));
            app.db()
                    .settings()
                    .saveSetting("currency_lbp_enabled", String.valueOf(lbp.isSelected()));
            app.db().settings().saveSetting("usd_lbp_rate", plain(String.valueOf(exchange)));
            app.db().settings().saveSetting("currency", usd.isSelected() ? "USD" : "LBP");
            app.db().settings().saveSetting("opening_cash", opening.getText().trim());
            boolean theme = dark.isSelected() != app.darkMode();
            app.setDarkMode(dark.isSelected());
            // Reapply the stylesheets only when the theme changed.
            if (theme) {
                var page = new MaintenancePage(app);
                app.show(page.view(), "Maintenance");
                page.openSettings();
            } else load();
            ScreenUtil.info(
                    "Saved", "Settings saved. Currency changes show when Sales is reopened.");
        } catch (Exception ex) {
            ScreenUtil.error("Invalid settings", ex.getMessage());
        }
    }

    /** Removes a trailing ".0". */
    private static String plain(String number) {
        try {
            return new BigDecimal(number.trim()).stripTrailingZeros().toPlainString();
        } catch (Exception e) {
            return number;
        }
    }

    /** A titled settings card. */
    private VBox section(String path, String title, String subtitle, Node... content) {
        SVGPath icon = new SVGPath();
        icon.setContent(path);
        icon.setFill(Color.TRANSPARENT);
        icon.setStroke(Color.web("#9b24f5"));
        icon.setStrokeWidth(2);
        icon.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        StackPane badge = new StackPane(icon);
        badge.getStyleClass().add("settings-badge");
        Label heading = new Label(title), hint = new Label(subtitle);
        heading.getStyleClass().add("section-title");
        hint.getStyleClass().add("dashboard-muted");
        HBox top = new HBox(12, badge, new VBox(1, heading, hint));
        top.setAlignment(Pos.CENTER_LEFT);
        VBox card = new VBox(10, top);
        card.getChildren().addAll(content);
        card.getStyleClass().add("settings-card");
        return card;
    }

    /** A label above an input. */
    private VBox field(String title, Node input) {
        Label label = new Label(title);
        label.getStyleClass().add("form-label");
        if (input instanceof TextField text) text.setMaxWidth(Double.MAX_VALUE);
        return new VBox(5, label, input);
    }

    /** An input with text before and after it. */
    private HBox unit(String before, TextField input, String after) {
        HBox.setHgrow(input, Priority.ALWAYS);
        Label first = new Label(before), last = new Label(after);
        first.setMinWidth(Region.USE_PREF_SIZE);
        last.setMinWidth(Region.USE_PREF_SIZE);
        HBox row = new HBox(8, first, input, last);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** A label with a switch. */
    private HBox switchRow(String title, ToggleButton toggle) {
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox row = new HBox(12, new Label(title), gap, toggle);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }
}

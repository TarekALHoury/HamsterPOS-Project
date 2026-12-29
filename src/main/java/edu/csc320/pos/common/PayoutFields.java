package edu.csc320.pos.common;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.math.BigDecimal;
import java.util.Locale;

/** Two boxes where the cashier enters the dollars and pounds handed back to the customer. */
public final class PayoutFields extends VBox {
    private final Label heading = new Label(), status = new Label();
    private final TextField usd = new TextField(), lbp = new TextField();
    private final Button allUsd = new Button("All USD"), allLbp = new Button("All LBP");
    private final BooleanProperty valid = new SimpleBooleanProperty(true);
    private final String title;
    private BigDecimal due = BigDecimal.ZERO, rate = BigDecimal.ONE;

    /** A currency that is switched off in settings cannot be typed or chosen. */
    public PayoutFields(String title, boolean usdEnabled, boolean lbpEnabled) {
        super(4);
        this.title = title;
        usd.setId("payout-usd");
        lbp.setId("payout-lbp");
        usd.setPromptText("0.00");
        lbp.setPromptText("0");
        usd.setPrefColumnCount(6);
        lbp.setPrefColumnCount(8);
        usd.setDisable(!usdEnabled);
        allUsd.setDisable(!usdEnabled);
        lbp.setDisable(!lbpEnabled);
        allLbp.setDisable(!lbpEnabled);
        allUsd.setOnAction(e -> fill(CashPayout.allUsd(due)));
        allLbp.setOnAction(e -> fill(CashPayout.allLbp(due, rate)));
        usd.textProperty().addListener((o, a, b) -> check());
        lbp.textProperty().addListener((o, a, b) -> check());
        HBox inputs = new HBox(6, new Label("$"), usd, lbp, new Label("LBP"));
        inputs.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(usd, Priority.ALWAYS);
        HBox.setHgrow(lbp, Priority.ALWAYS);
        status.setWrapText(true);
        HBox shortcuts = new HBox(6, allUsd, allLbp, status);
        shortcuts.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(heading, inputs, shortcuts);
    }

    /** Sets the amount to hand back. The boxes are cleared when it changes. */
    public void setDue(BigDecimal dueUsd, BigDecimal usdToLbp) {
        if (due.compareTo(dueUsd) == 0 && rate.compareTo(usdToLbp) == 0) return;
        due = dueUsd;
        rate = usdToLbp;
        heading.setText(
                String.format(
                        Locale.US, "%s: $%,.2f (1 USD = %,.0f LBP)", title, dueUsd, usdToLbp));
        usd.clear();
        lbp.clear();
        check();
    }

    private void fill(CashPayout payout) {
        usd.setText(payout.usd().signum() == 0 ? "" : payout.usd().toPlainString());
        lbp.setText(payout.lbp().signum() == 0 ? "" : payout.lbp().toPlainString());
    }

    private void check() {
        try {
            CashPayout payout = CashPayout.parse(usd.getText(), lbp.getText());
            boolean matches = payout.matches(due, rate);
            double difference = payout.differenceLbp(due, rate).doubleValue();
            status.setText(
                    matches
                            ? "Matches: " + payout.describe()
                            : String.format(
                                    Locale.US,
                                    "%s by %,.0f LBP",
                                    difference < 0 ? "Short" : "Over",
                                    Math.abs(difference)));
            valid.set(matches);
        } catch (IllegalArgumentException e) {
            status.setText(e.getMessage());
            valid.set(false);
        }
    }

    /** True when the two boxes add up to the amount due. */
    public BooleanProperty validProperty() {
        return valid;
    }

    /** What was typed. Only call this when valid. */
    public CashPayout value() {
        return CashPayout.parse(usd.getText(), lbp.getText());
    }
}

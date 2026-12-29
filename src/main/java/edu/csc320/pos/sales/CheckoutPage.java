package edu.csc320.pos.sales;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.common.CashPayout;
import edu.csc320.pos.common.PayoutFields;
import edu.csc320.pos.common.ScreenUtil;
import edu.csc320.pos.database.CheckoutData;
import edu.csc320.pos.database.PayoutData;

import javafx.beans.binding.Bindings;
import javafx.geometry.*;
import javafx.scene.Group;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The payment window: amounts in USD or LBP, cash or card, split payments, change and the receipt.
 * Also used to pay inventory purchases.
 */
public class CheckoutPage {
    private final AppState app;
    private final CurrencySettings currency;
    private final TextField received = new TextField();
    private final VBox change = new VBox(4);
    private final Button pay = new Button(), print = new Button();
    private final Button addPayment = new Button("+ Add Payment"),
            currencyButton = new Button("USD ↔ LBP");
    private final VBox paymentLines = new VBox(8);
    private final Label balanceTitle = new Label("Remaining Due"), receivedTitle = new Label();
    private final List<CheckoutData.SalePayment> payments = new ArrayList<>();
    private GridPane quick;
    private boolean inputLbp;
    private boolean replaceOnNextKey;
    private boolean cardPayment, completing;
    private PayoutFields changeGiven;
    private StackPane host, overlay;
    private Double inventoryTotal;
    private String paymentContext = "Sale Payment";
    private java.util.function.Consumer<Boolean> registerSelection;

    /** Marks this payment as for stock (money in or out) rather than a sale. */
    public CheckoutPage stockContext(
            boolean outgoing, java.util.function.Consumer<Boolean> selection) {
        paymentContext = "Stock Payment " + (outgoing ? "OUT" : "IN");
        registerSelection = selection;
        return this;
    }

    private java.util.function.BiConsumer<List<CheckoutData.SalePayment>, Boolean>
            inventoryCompleted;

    /** Payment for the current order. */
    public CheckoutPage(AppState app) {
        this.app = app;
        currency = app.currencySettings();
    }

    /** Payment for an inventory ticket with its own total and follow-up action. */
    public CheckoutPage(
            AppState app,
            double total,
            java.util.function.BiConsumer<List<CheckoutData.SalePayment>, Boolean> completed) {
        this(app);
        inventoryTotal = total;
        inventoryCompleted = completed;
    }

    /** Amount to pay, in USD. */
    private double total() {
        return inventoryTotal == null ? app.total() : inventoryTotal;
    }

    /** Opens the window on top of the current screen. */
    public void show(StackPane host) {
        if ((inventoryTotal == null && app.cart().isEmpty())
                || host.lookup("#payment-overlay") != null) return;
        this.host = host;
        overlay = new StackPane();
        overlay.setId("payment-overlay");
        overlay.getStyleClass().add("modal-overlay");
        VBox modal = new VBox(22);
        modal.getStyleClass().add("payment-dialog");
        modal.setMinSize(1050, 740);
        modal.setPrefSize(1050, 740);
        modal.setMaxSize(1050, 740);
        Label heading = new Label(paymentContext);
        heading.getStyleClass().add("payment-heading");
        Button close = new Button("×");
        close.setOnAction(e -> dismiss());
        close.setStyle("-fx-font-size:28;-fx-background-color:transparent;");
        StackPane title = new StackPane(heading, close);
        StackPane.setAlignment(close, Pos.CENTER_RIGHT);
        ToggleButton cash = new ToggleButton("Cash"), card = new ToggleButton("Card");
        ToggleGroup methods = new ToggleGroup();
        cash.setToggleGroup(methods);
        card.setToggleGroup(methods);
        cash.setSelected(true);
        for (ToggleButton b : new ToggleButton[] {cash, card}) {
            b.getStyleClass().add("payment-method");
            b.setMinSize(135, 76);
            ScreenUtil.addSubtleHover(b);
        }
        VBox methodList = new VBox(14, cash, card);
        if (registerSelection != null) {
            CheckBox register = new CheckBox("Use current\ncash register");
            register.setWrapText(true);
            register.setMaxWidth(135);
            register.setOnAction(e -> registerSelection.accept(register.isSelected()));
            methodList.getChildren().add(register);
        }
        changeGiven =
                new PayoutFields("Change handed out", currency.usdEnabled(), currency.lbpEnabled());
        changeGiven.validProperty().addListener((o, a, b) -> refresh());
        VBox due = amounts(total());
        HBox dueRow = row("Amount Due", due);
        dueRow.getStyleClass().add("payment-total");
        HBox changeRow = row(balanceTitle, change);
        changeRow.getStyleClass().add("payment-total");
        // Many split payments scroll, so they never push the Pay buttons off the window.
        ScrollPane enteredPayments = new ScrollPane(paymentLines);
        enteredPayments.setFitToWidth(true);
        enteredPayments.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        enteredPayments.getStyleClass().add("payments-scroll");
        enteredPayments.setMinHeight(40);
        enteredPayments.setPrefHeight(40);
        VBox.setVgrow(enteredPayments, Priority.ALWAYS);
        VBox summary =
                new VBox(
                        12,
                        dueRow,
                        new Separator(),
                        enteredPayments,
                        new Separator(),
                        changeRow,
                        changeGiven);
        summary.getStyleClass().add("payment-summary");
        VBox.setVgrow(summary, Priority.ALWAYS);
        quick = new GridPane();
        quick.setHgap(10);
        quick.setVgap(10);
        quick.setMaxWidth(Double.MAX_VALUE);
        for (int i = 0; i < 3; i++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(100.0 / 3);
            column.setHgrow(Priority.ALWAYS);
            column.setFillWidth(true);
            quick.getColumnConstraints().add(column);
        }
        inputLbp = !currency.usdEnabled();
        buildQuickButtons();
        VBox center = new VBox(14, summary, quick);
        center.setPrefWidth(400);
        HBox.setHgrow(center, Priority.ALWAYS);
        received.setId("payment-received");
        received.setPromptText("0");
        received.setStyle("-fx-font-size:27;-fx-alignment:center-right;");
        received.setTextFormatter(
                new TextFormatter<String>(
                        change -> {
                            String raw = change.getControlNewText().replace(",", "");
                            if (!raw.matches("[0-9]{0,12}(\\.[0-9]{0,2})?")) return null;
                            String formatted = "";
                            if (!raw.isEmpty()) {
                                String[] parts = raw.split("\\.", -1);
                                formatted =
                                        String.format(
                                                Locale.US,
                                                "%,d",
                                                new java.math.BigInteger(
                                                        parts[0].isEmpty() ? "0" : parts[0]));
                                if (raw.contains(".")) formatted += "." + parts[1];
                            }
                            change.setRange(0, change.getControlText().length());
                            change.setText(formatted);
                            change.setCaretPosition(formatted.length());
                            change.setAnchor(formatted.length());
                            return change;
                        }));
        Button clear = new Button("Clear");
        clear.setOnAction(
                e -> {
                    replaceOnNextKey = false;
                    received.clear();
                });
        HBox editing = new HBox(10, clear);
        GridPane keypad = new GridPane();
        keypad.setHgap(15);
        keypad.setVgap(13);
        keypad.setAlignment(Pos.CENTER);
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "backspace", "0", "."};
        for (int i = 0; i < keys.length; i++) {
            String key = keys[i];
            Button b = new Button(key);
            b.getStyleClass().add("payment-key");
            b.setFocusTraversable(false);
            if (key.equals("backspace")) {
                b.setText("");
                SVGPath icon = new SVGPath();
                icon.setContent("M9 3 H23 V21 H9 L1 12 Z M12 8 L19 16 M19 8 L12 16");
                icon.setStyle("-fx-fill:transparent;-fx-stroke:white;-fx-stroke-width:2;");
                b.setGraphic(icon);
                b.setAccessibleText("Backspace");
            }
            b.setOnAction(
                    e -> {
                        String value = received.getText();
                        if (key.equals("backspace")) {
                            replaceOnNextKey = false;
                            received.setText(
                                    value.isEmpty() ? "" : value.substring(0, value.length() - 1));
                        } else if (key.equals(".")) {
                            if (!value.contains(".") || replaceOnNextKey)
                                received.setText(
                                        replaceOnNextKey
                                                        || received.getSelectedText().equals(value)
                                                        || value.isEmpty()
                                                ? "0."
                                                : value + ".");
                            replaceOnNextKey = false;
                        } else {
                            received.setText(
                                    (replaceOnNextKey || received.getSelectedText().equals(value)
                                                    ? ""
                                                    : value)
                                            + key);
                            replaceOnNextKey = false;
                        }
                    });
            keypad.add(b, i % 3, i / 3);
        }
        VBox cashInput = new VBox(10, receivedTitle, received, editing, keypad);
        cashInput.setAlignment(Pos.TOP_CENTER);
        Label cardNotice = new Label("Card payment\nReady to complete");
        cardNotice.setWrapText(true);
        cardNotice.setStyle("-fx-font-size:24;-fx-text-alignment:center;-fx-text-fill:#7020b0;");
        cardNotice.setVisible(false);
        StackPane entryArea = new StackPane(cashInput, cardNotice);
        VBox.setVgrow(entryArea, Priority.ALWAYS);
        currencyButton.getStyleClass().add("payment-currency");
        currencyButton.setVisible(currency.usdEnabled() && currency.lbpEnabled());
        currencyButton.managedProperty().bind(currencyButton.visibleProperty());
        currencyButton.setOnAction(
                e -> {
                    inputLbp = !inputLbp;
                    buildQuickButtons();
                    setDefaultAmount();
                    received.requestFocus();
                    received.selectAll();
                    replaceOnNextKey = true;
                    refresh();
                });
        addPayment.getStyleClass().add("payment-add");
        addPayment.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(addPayment, Priority.ALWAYS);
        addPayment.setOnAction(e -> addPayment());
        HBox paymentActions = new HBox(8, currencyButton, addPayment);
        VBox input = new VBox(8, entryArea, paymentActions);
        input.getStyleClass().add("payment-input");
        input.setPrefWidth(340);
        HBox sections = new HBox(20, methodList, center, input);
        VBox.setVgrow(sections, Priority.ALWAYS);
        pay.getStyleClass().add("payment-pay");
        print.getStyleClass().add("payment-print");
        for (Button b : new Button[] {pay, print}) {
            b.setMaxWidth(Double.MAX_VALUE);
            b.setPrefHeight(64);
            HBox.setHgrow(b, Priority.ALWAYS);
            ScreenUtil.addSubtleHover(b);
        }
        pay.setOnAction(e -> complete(false));
        print.setOnAction(e -> complete(true));
        quick.managedProperty().bind(quick.visibleProperty());
        Runnable select =
                () -> {
                    cardPayment = card.isSelected();
                    cashInput.setVisible(!cardPayment);
                    cashInput.setDisable(cardPayment);
                    cardNotice.setVisible(cardPayment);
                    quick.setVisible(!cardPayment);
                    setDefaultAmount();
                    refresh();
                };
        cash.setOnAction(
                e -> {
                    cash.setSelected(true);
                    select.run();
                });
        card.setOnAction(
                e -> {
                    card.setSelected(true);
                    select.run();
                });
        received.textProperty().addListener((o, a, b) -> refresh());
        modal.getChildren().addAll(title, sections, new HBox(14, pay, print));
        Group fitted = new Group(modal);
        var scale =
                Bindings.createDoubleBinding(
                        () ->
                                Math.min(
                                        1,
                                        Math.min(
                                                (host.getWidth() - 32) / 1050,
                                                (host.getHeight() - 32) / 740)),
                        host.widthProperty(),
                        host.heightProperty());
        modal.scaleXProperty().bind(scale);
        modal.scaleYProperty().bind(scale);
        overlay.getChildren().add(fitted);
        host.getChildren().add(overlay);
        overlay.setOnKeyPressed(
                e -> {
                    switch (e.getCode()) {
                        case ESCAPE -> dismiss();
                        case ENTER -> {
                            if (!pay.isDisabled()) complete(false);
                        }
                        default -> {
                            return;
                        }
                    }
                    e.consume();
                });
        setDefaultAmount();
        refresh();
        received.requestFocus();
    }

    /** LBP per US dollar. */
    private BigDecimal rate() {
        return BigDecimal.valueOf(currency.usdToLbp());
    }

    /** Total rounded to cents. */
    private BigDecimal due() {
        return BigDecimal.valueOf(total()).setScale(2, RoundingMode.HALF_UP);
    }

    /** Sum of the payments added so far, in USD. */
    private BigDecimal paid() {
        return payments.stream()
                .map(CheckoutData.SalePayment::baseAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The number typed in the amount box. */
    private BigDecimal entered() {
        String text = received.getText().replace(",", "");
        if (text.isBlank() || text.equals(".")) return BigDecimal.ZERO;
        return new BigDecimal(text);
    }

    /** Converts the typed amount to USD. */
    private BigDecimal base(BigDecimal amount) {
        return inputLbp
                ? amount.divide(rate(), 12, RoundingMode.HALF_UP)
                : amount.setScale(2, RoundingMode.HALF_UP);
    }

    /** Fills the box with what is still owed. */
    private void setDefaultAmount() {
        BigDecimal left = due().subtract(paid()).max(BigDecimal.ZERO);
        BigDecimal value =
                inputLbp ? left.multiply(rate()).setScale(0, RoundingMode.HALF_UP) : left;
        received.setText(value.toPlainString());
    }

    /** Banknote shortcut buttons for the chosen currency. */
    private void buildQuickButtons() {
        quick.getChildren().clear();
        int[] values =
                inputLbp
                        ? new int[] {50000, 100000, 200000, 500000, 1000000, 2000000}
                        : new int[] {1, 5, 10, 20, 50, 100};
        for (int i = 0; i < values.length; i++) {
            int value = values[i];
            Button b =
                    new Button(inputLbp ? String.format(Locale.US, "%,d LBP", value) : "$" + value);
            b.getStyleClass().add("payment-quick");
            b.setMaxWidth(Double.MAX_VALUE);
            b.setPrefHeight(48);
            b.setOnAction(
                    e -> {
                        replaceOnNextKey = false;
                        received.setText(Integer.toString(value));
                    });
            quick.add(b, i % 3, i / 3);
            GridPane.setFillWidth(b, true);
        }
    }

    /** Adds one payment line. Card cannot exceed the balance. */
    private void addPayment() {
        BigDecimal amount = base(entered());
        if (amount.signum() <= 0) return;
        if (cardPayment && paid().add(amount).compareTo(due()) > 0) {
            ScreenUtil.error(
                    "Card amount too high", "Card payment cannot exceed the remaining balance.");
            return;
        }
        payments.add(
                new CheckoutData.SalePayment(
                        cardPayment ? "CARD" : "CASH",
                        inputLbp ? "LBP" : "USD",
                        entered(),
                        amount,
                        rate()));
        setDefaultAmount();
        refresh();
    }

    /** Lists the payments with remove buttons. */
    private void renderPayments() {
        paymentLines.getChildren().clear();
        for (CheckoutData.SalePayment payment : new ArrayList<>(payments)) {
            String text =
                    (payment.method().equals("CASH") ? "Cash" : "Card")
                            + " — "
                            + payment.currency();
            Label amount =
                    new Label(
                            payment.currency().equals("USD")
                                    ? app.usd(payment.amount().doubleValue())
                                    : String.format(Locale.US, "%,.0f LBP", payment.amount()));
            Button remove = new Button("×");
            remove.getStyleClass().add("payment-remove");
            remove.setOnAction(
                    e -> {
                        payments.remove(payment);
                        setDefaultAmount();
                        refresh();
                    });
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            HBox line = new HBox(8, new Label(text), gap, amount, remove);
            line.setAlignment(Pos.CENTER_LEFT);
            line.getStyleClass().add("payment-entered");
            paymentLines.getChildren().add(line);
        }
    }

    /** An amount shown in the enabled currencies. */
    private VBox amounts(double value) {
        VBox box = new VBox(4);
        box.setAlignment(Pos.CENTER_RIGHT);
        if (currency.usdEnabled()) box.getChildren().add(new Label(app.usd(value)));
        if (currency.lbpEnabled()) box.getChildren().add(new Label(app.lbp(value)));
        return box;
    }

    /** A "title ... value" row. */
    private HBox row(String title, javafx.scene.Node value) {
        return row(new Label(title), value);
    }

    /** Same with any control as the title. */
    private HBox row(javafx.scene.Node title, javafx.scene.Node value) {
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox row = new HBox(12, title, gap, value);
        row.setAlignment(Pos.TOP_LEFT);
        return row;
    }

    /** Updates balance, change and which buttons are enabled. */
    private void refresh() {
        BigDecimal total = paid(), balance = due().subtract(total);
        receivedTitle.setText("Received (" + (inputLbp ? "LBP" : "USD") + ")");
        currencyButton.setText(inputLbp ? "LBP ↔ USD" : "USD ↔ LBP");
        balanceTitle.setText(balance.signum() < 0 ? "Change Due" : "Remaining Due");
        change.getChildren().setAll(amounts(balance.abs().doubleValue()));
        renderPayments();
        // Sales with cash change must say which currency was handed back.
        boolean owesChange =
                inventoryCompleted == null && CashPayout.needed(balance.negate(), rate());
        changeGiven.setVisible(owesChange);
        changeGiven.setManaged(owesChange);
        if (owesChange) changeGiven.setDue(balance.negate(), rate());
        addPayment.setDisable(
                completing
                        || entered().signum() <= 0
                        || (cardPayment
                                && base(entered()).compareTo(balance.max(BigDecimal.ZERO)) > 0));
        pay.setText("Pay " + app.primaryMoney(total()));
        print.setText("Print & Pay " + app.primaryMoney(total()));
        pay.setDisable(
                completing
                        || (payments.isEmpty() && !(inventoryTotal != null && due().signum() == 0))
                        || balance.signum() > 0
                        || (owesChange && !changeGiven.validProperty().get()));
        print.setDisable(pay.isDisabled());
    }

    /** Closes the window unless a payment is being saved. */
    private void dismiss() {
        if (!completing) host.getChildren().remove(overlay);
    }

    /** Saves the sale (or inventory ticket) once, then shows the receipt if asked. */
    private void complete(boolean receiptRequested) {
        if (completing) return;
        completing = true;
        refresh();
        try {
            if (inventoryCompleted != null) {
                inventoryCompleted.accept(List.copyOf(payments), receiptRequested);
                host.getChildren().remove(overlay);
                return;
            }
            BigDecimal cashChange = paid().subtract(due()).max(BigDecimal.ZERO);
            CashPayout handedBack =
                    CashPayout.needed(cashChange, rate()) ? changeGiven.value() : null;
            int id =
                    app.db()
                            .checkoutData()
                            .completeSale(
                                    app.user(),
                                    app.table(),
                                    app.cart(),
                                    app.orderId(),
                                    List.copyOf(payments),
                                    app.orderDiscount(),
                                    app.customer() == null ? null : app.customer().id(),
                                    handedBack);
            VBox receipt = receiptRequested ? receipt(id, cashChange.doubleValue()) : null;
            host.getChildren().remove(overlay);
            app.clearOrder();
            if (receiptRequested) app.show(ScreenUtil.shell(app, "Receipt", receipt), "Receipt");
            else app.showTables();
        } catch (Exception ex) {
            completing = false;
            refresh();
            ScreenUtil.error("Payment failed", ex.getMessage());
        }
    }

    /** The receipt shown after payment. */
    private VBox receipt(int id, double cashChange) {
        VBox receipt =
                ScreenUtil.card(
                        ScreenUtil.heading("Payment complete"),
                        new Label(app.db().settings().setting("restaurant_name")),
                        new Label("Receipt #" + id),
                        new Separator());
        if (app.customer() != null)
            receipt.getChildren().add(new Label("Customer: " + app.customer().name()));
        for (CartItem item : app.cart())
            receipt.getChildren()
                    .add(
                            new Label(
                                    item.quantity()
                                            + " × "
                                            + item.product().name()
                                            + "   "
                                            + app.primaryMoney(item.total())));
        if (app.totalDiscount() > 0)
            receipt.getChildren()
                    .add(new Label("Discount: " + app.primaryMoney(app.totalDiscount())));
        receipt.getChildren()
                .addAll(
                        new Separator(),
                        row("Total", amounts(app.total())),
                        row("Change", amounts(cashChange)));
        var given = app.db().payoutData().find(id, PayoutData.Kind.CHANGE);
        if (given != null)
            receipt.getChildren()
                    .add(row("Change handed out", new Label(given.payout().describe())));
        Button done = ScreenUtil.primary("Return to tables");
        done.setOnAction(e -> app.showTables());
        receipt.getChildren().add(done);
        receipt.setMaxWidth(600);
        return receipt;
    }
}

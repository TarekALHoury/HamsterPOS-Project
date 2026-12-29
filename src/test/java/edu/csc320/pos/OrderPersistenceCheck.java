package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.database.Database;

import java.util.List;

/** Isolated end-to-end check for receipt discounts, customer assignment, and currencies. */
public final class OrderPersistenceCheck {
    public static void main(String[] args) {
        Database db = new Database();
        db.initialize();
        User user = db.userData().authenticate("1234");
        DiningTable table = db.tableData().tables("Main Floor").get(0);
        Product product = db.productData().products(true).get(0);
        Customer customer = db.customerData().addCustomer("Persistence Customer", "555-0100");
        CartItem item = new CartItem(product, 2, List.of());
        item.applyFixedDiscount(2);
        int id = db.orderData().saveOpenOrder(user, table, List.of(item), null, 1, customer.id());
        db.close();
        db = new Database();
        db.initialize();
        List<CartItem> restored = db.orderData().loadCart(id);
        OrderState state = db.orderData().loadOrderState(id);
        require(
                restored.size() == 1 && Math.abs(restored.get(0).discount() - 2) < .001,
                "Item discount did not persist");
        require(
                Math.abs(state.orderDiscount() - 1) < .001
                        && state.customer() != null
                        && state.customer().name().equals("Persistence Customer"),
                "Order discount/customer did not persist");
        double due = restored.get(0).total() - state.orderDiscount();
        db.checkoutData()
                .completeSale(
                        user,
                        table,
                        restored,
                        id,
                        due,
                        state.orderDiscount(),
                        state.customer().id());
        SaleSummary sale =
                db.historyData().sales("Persistence Customer").stream()
                        .filter(s -> s.id() == id)
                        .findFirst()
                        .orElseThrow();
        require(
                Math.abs(sale.total() - due) < .001
                        && sale.customer().equals("Persistence Customer"),
                "Completed sale did not retain total/customer");
        require(
                Math.abs(db.historyData().saleLines(id).get(0).discount() - 2) < .001,
                "Sales history did not retain item discount");
        db.settings().saveSetting("currency_usd_enabled", "false");
        db.settings().saveSetting("currency_lbp_enabled", "true");
        db.settings().saveSetting("usd_lbp_rate", "89500");
        require(
                !Boolean.parseBoolean(db.settings().setting("currency_usd_enabled"))
                        && Boolean.parseBoolean(db.settings().setting("currency_lbp_enabled"))
                        && db.settings().setting("usd_lbp_rate").equals("89500"),
                "Currency configuration did not persist");
        db.close();
        System.out.println(
                "Discount, customer, completed-sale history, and currency persistence passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}

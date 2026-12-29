package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.ReportDateFilter;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.reports.SalesProfitStore;

import java.nio.file.*;
import java.time.LocalDate;
import java.util.List;

/** Run from an empty temporary directory: profit figures, discounts and saved costs. */
public final class SalesProfitCheck {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 0.001;
    }

    public static void main(String[] args) {
        if (Files.exists(Path.of("data/restaurant-pos.db")))
            throw new IllegalStateException("Use an empty temporary directory.");
        try (Database db = new Database()) {
            db.initialize();
            User user = db.userData().authenticate("1234");
            var d = db.productData().productDetailsList("").getFirst();
            int id =
                    db.productData()
                            .saveProduct(
                                    new ProductDetails(
                                            d.id(),
                                            d.categoryId(),
                                            d.name(),
                                            d.description(),
                                            "111",
                                            10,
                                            4,
                                            d.trackStock(),
                                            20,
                                            true,
                                            d.imagePath()));
            Product product =
                    db.productData().products(true).stream()
                            .filter(p -> p.id() == id)
                            .findFirst()
                            .orElseThrow();
            // Two units at $10 with $2 off the line and $3 off the order.
            db.checkoutData()
                    .completeSale(
                            user,
                            null,
                            List.of(new CartItem(product, 2, List.of(), null, 2)),
                            null,
                            15,
                            3,
                            null,
                            "CASH");
            var store = new SalesProfitStore(db);
            var period = new ReportDateFilter.Period(LocalDate.now(), LocalDate.now());
            var row = store.rows(period).getFirst();
            check(row.barcode().equals("111") && row.units() == 2, "Barcode and units");
            check(
                    near(row.expectedSales(), 20)
                            && near(row.actualSales(), 15)
                            && near(row.discounts(), 5),
                    "Sales");
            check(
                    near(row.cogs(), 8)
                            && near(row.expectedProfit(), 12)
                            && near(row.actualProfit(), 7),
                    "Profit");
            db.productData()
                    .saveProduct(
                            new ProductDetails(
                                    id,
                                    d.categoryId(),
                                    d.name(),
                                    d.description(),
                                    "111",
                                    10,
                                    9,
                                    d.trackStock(),
                                    18,
                                    true,
                                    d.imagePath()));
            check(
                    near(store.rows(period).getFirst().cogs(), 8),
                    "A later cost change keeps old profit");
        }
        System.out.println("PASS: sales profit figures and saved cost");
    }
}

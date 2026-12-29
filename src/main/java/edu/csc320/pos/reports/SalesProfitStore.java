package edu.csc320.pos.reports;

import edu.csc320.pos.common.ReportDateFilter;
import edu.csc320.pos.database.Database;

import java.sql.*;
import java.util.*;

/** Sales and profit per product for completed orders, in USD. */
public final class SalesProfitStore {
    /** Profit figures of one product. */
    public record Row(
            String barcode,
            String name,
            int units,
            double expectedSales,
            double actualSales,
            double cogs) {
        /** Full price minus what was charged. */
        public double discounts() {
            return expectedSales - actualSales;
        }

        /** Profit if nothing had been discounted. */
        public double expectedProfit() {
            return expectedSales - cogs;
        }

        /** Real profit. */
        public double actualProfit() {
            return actualSales - cogs;
        }

        /** Profit as a percentage of sales. */
        public double margin() {
            return actualSales > 0 ? actualProfit() / actualSales * 100 : 0;
        }
    }

    private final Database db;

    /** Works on the shared database connection. */
    public SalesProfitStore(Database db) {
        this.db = db;
    }

    /** Sales and cost per product for completed orders in the date range. */
    public List<Row> rows(ReportDateFilter.Period period) {
        // An order-level discount is shared between its lines in proportion to their value.
        String lines = "(SELECT COALESCE(SUM(discount),0) FROM order_items WHERE order_id=o.id)";
        String share =
                "CASE WHEN o.subtotal-"
                        + lines
                        + ">0 THEN o.total/(o.subtotal-"
                        + lines
                        + ") ELSE 0 END";
        String sql =
                "SELECT"
                    + " MAX(COALESCE(p.barcode,'')),i.product_name,SUM(i.quantity),SUM(i.quantity*i.unit_price),"
                    + "SUM((i.quantity*i.unit_price-i.discount)*"
                        + share
                        + "),SUM(i.quantity*COALESCE(i.unit_cost,p.cost_price,0)) FROM order_items"
                        + " i JOIN orders o ON o.id=i.order_id LEFT JOIN products p ON"
                        + " p.id=i.product_id WHERE o.status='COMPLETED' AND "
                        + period.sql("o.completed_at")
                        + " GROUP BY i.product_id,i.product_name ORDER BY 5 DESC";
        List<Row> rows = new ArrayList<>();
        try (var s = db.connection().createStatement();
                var r = s.executeQuery(sql)) {
            while (r.next())
                rows.add(
                        new Row(
                                r.getString(1),
                                r.getString(2),
                                r.getInt(3),
                                r.getDouble(4),
                                r.getDouble(5),
                                r.getDouble(6)));
            return rows;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load sales profit.", e);
        }
    }
}

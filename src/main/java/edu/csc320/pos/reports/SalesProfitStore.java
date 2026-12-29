package edu.csc320.pos.reports;

import edu.csc320.pos.common.ReportDateFilter;
import edu.csc320.pos.database.AddOnData;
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

    /** What one add-on sold. */
    public record AddOnRow(
            String name, int units, double charges, double actualSales, boolean estimated) {}

    private final Database db;

    /** Works on the shared database connection. */
    public SalesProfitStore(Database db) {
        this.db = db;
    }

    /** How often each add-on sold and what it brought in, for completed orders. */
    public List<AddOnRow> addOns(ReportDateFilter.Period period) {
        String sql =
                "SELECT i.quantity,i.unit_price,i.discount,i.options,i.option_prices,"
                        + "o.total,o.subtotal-(SELECT COALESCE(SUM(discount),0) FROM order_items"
                        + " WHERE order_id=o.id) FROM order_items i JOIN orders o ON"
                        + " o.id=i.order_id WHERE o.status='COMPLETED' AND "
                        + period.sql("o.completed_at");
        Map<String, AddOnRow> rows = new HashMap<>();
        try (var s = db.connection().createStatement();
                var r = s.executeQuery(sql)) {
            while (r.next()) {
                int quantity = r.getInt(1);
                double gross = quantity * r.getDouble(2);
                // The share of the price left after the line and order discounts.
                double kept =
                        gross > 0 && r.getDouble(7) > 0
                                ? (gross - r.getDouble(3)) / gross * r.getDouble(6) / r.getDouble(7)
                                : 0;
                for (var addOn :
                        AddOnData.charges(db.connection(), r.getString(4), r.getString(5))) {
                    double charged = addOn.price() * quantity;
                    rows.merge(
                            addOn.name(),
                            new AddOnRow(
                                    addOn.name(),
                                    quantity,
                                    charged,
                                    charged * kept,
                                    addOn.estimated()),
                            (a, b) ->
                                    new AddOnRow(
                                            a.name(),
                                            a.units() + b.units(),
                                            a.charges() + b.charges(),
                                            a.actualSales() + b.actualSales(),
                                            a.estimated() || b.estimated()));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load add-on sales.", e);
        }
        return rows.values().stream()
                .sorted(Comparator.comparingDouble(AddOnRow::charges).reversed())
                .toList();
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

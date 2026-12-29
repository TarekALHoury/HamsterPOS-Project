package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;

/** Today's cash totals and the old end-of-day close. */
public final class CashData {
    private final Database db;

    /** Works on the shared database connection. */
    public CashData(Database db) {
        this.db = db;
    }

    /** Money paid or received today for inventory purchases and returns. */
    public double stockPaymentsToday(String direction, boolean registerCash) {
        String sql =
                "SELECT COALESCE(SUM("
                        + (registerCash ? "net_cash" : "total")
                        + "),0) FROM inventory_settlements WHERE direction=? AND"
                        + " substr(settled_at,1,10)=?"
                        + (registerCash ? " AND register_id='MAIN'" : "");
        try (PreparedStatement p = db.connection().prepareStatement(sql)) {
            p.setString(1, direction);
            p.setString(2, LocalDate.now().toString());
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getDouble(1) : 0;
            }
        } catch (SQLException e) {
            throw db.failure(e);
        }
    }

    /** Total of today's completed sales. */
    public double completedSalesToday() {
        return db.scalar(
                "SELECT COALESCE(SUM(total),0) FROM orders WHERE status='COMPLETED' AND"
                        + " date(completed_at)=date('now','localtime')");
    }

    /** Total refunded today. */
    public double refundsToday() {
        return db.scalar(
                "SELECT COALESCE(SUM(amount),0) FROM refunds WHERE"
                        + " date(created_at)=date('now','localtime')");
    }

    /** Old one-per-day cash closing. The Close Cash screen uses register sessions instead. */
    public boolean closeCash(User user, double opening) {
        String date = LocalDate.now().toString();
        double sales = completedSalesToday(), refunds = refundsToday();
        try {
            db.execute(
                    "INSERT INTO"
                        + " cash_closes(close_date,closed_at,user_id,opening_cash,sales,refunds,expected_cash,stock_cash_in,stock_cash_out)"
                        + " VALUES(?,?,?,?,?,?,?,?,?)",
                    date,
                    db.now(),
                    user.id(),
                    opening,
                    sales,
                    refunds,
                    opening
                            + sales
                            - refunds
                            + stockPaymentsToday("IN", true)
                            - stockPaymentsToday("OUT", true),
                    stockPaymentsToday("IN", true),
                    stockPaymentsToday("OUT", true));
            return true;
        } catch (RuntimeException e) {
            if (e.getCause() instanceof SQLException sql && sql.getMessage().contains("UNIQUE"))
                return false;
            throw e;
        }
    }
}

package edu.csc320.pos.database;

import edu.csc320.pos.common.CashPayout;

import java.math.BigDecimal;
import java.sql.*;

/**
 * The currencies actually handed out as change or refund. A ticket with no row here has an unknown
 * payout currency (older tickets). The register totals do not use this table.
 */
public final class PayoutData {
    /** Which kind of payout. A void that returns money is stored as REFUND. */
    public enum Kind {
        CHANGE,
        REFUND
    }

    /** A saved payout and the exchange rate it was checked against. */
    public record Recorded(CashPayout payout, BigDecimal rate) {}

    private final Database db;

    /** Works on the shared database connection. */
    public PayoutData(Database db) {
        this.db = db;
    }

    /** The rate saved with the ticket's payments, or null if none was saved. */
    public BigDecimal savedRate(int orderId) {
        var payments = db.checkoutData().salePayments(orderId);
        return payments.isEmpty() ? null : payments.get(0).exchangeRate();
    }

    /**
     * Checks a payout adds up and saves it. Call it inside the sale or refund transaction, so a
     * rejected payout undoes everything.
     */
    public void record(
            int orderId, Kind kind, CashPayout payout, BigDecimal dueUsd, BigDecimal rate)
            throws SQLException {
        payout.validate(dueUsd, rate);
        try (var p =
                db.connection()
                        .prepareStatement(
                                "INSERT INTO cash_payouts(order_id,kind,usd,lbp,rate)"
                                        + " VALUES(?,?,?,?,?)")) {
            p.setInt(1, orderId);
            p.setString(2, kind.name());
            p.setString(3, payout.usd().toPlainString());
            p.setString(4, payout.lbp().toPlainString());
            p.setString(5, rate.toPlainString());
            p.executeUpdate();
        }
    }

    /** The saved payout, or null if the currency handed out is unknown. */
    public Recorded find(int orderId, Kind kind) {
        try (var p =
                db.connection()
                        .prepareStatement(
                                "SELECT usd,lbp,rate FROM cash_payouts WHERE order_id=? AND"
                                        + " kind=?")) {
            p.setInt(1, orderId);
            p.setString(2, kind.name());
            try (var r = p.executeQuery()) {
                return r.next()
                        ? new Recorded(
                                new CashPayout(
                                        new BigDecimal(r.getString(1)),
                                        new BigDecimal(r.getString(2))),
                                new BigDecimal(r.getString(3)))
                        : null;
            }
        } catch (SQLException e) {
            throw db.failure(e);
        }
    }
}

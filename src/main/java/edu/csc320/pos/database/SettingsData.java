package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import java.sql.*;
import java.util.*;

/** Settings saved as key/value pairs: currency, exchange rate, business name. */
public final class SettingsData {
    private final Database db;

    public SettingsData(Database db) {
        this.db = db;
    }

    public String setting(String key) {
        try (PreparedStatement p =
                db.connection().prepareStatement("SELECT value FROM settings WHERE key=?")) {
            p.setString(1, key);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getString(1) : "";
            }
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    public void saveSetting(String key, String value) {
        if (key.equals("opening_cash")) {
            double amount = Double.parseDouble(value);
            if (!Double.isFinite(amount) || amount < 0)
                throw new IllegalArgumentException("Opening cash must be zero or positive.");
        }
        db.execute(
                "INSERT INTO settings(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET"
                        + " value=excluded.value",
                key,
                value);
    }
}

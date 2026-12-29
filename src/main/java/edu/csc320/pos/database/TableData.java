package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import java.sql.*;
import java.util.*;

/** Restaurant tables and floors, as the Sales screen needs them. */
public final class TableData {
    private final Database db;

    /** Works on the shared database connection. */
    public TableData(Database db) {
        this.db = db;
    }

    /** The tables of one floor (empty text = every floor), with their open order if any. */
    public List<DiningTable> tables(String floor) {
        List<DiningTable> out = new ArrayList<>();
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT * FROM dining_tables WHERE active=1 AND (?='' OR floor=?)"
                                        + " ORDER BY id")) {
            p.setString(1, floor);
            p.setString(2, floor);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Integer order = (Integer) r.getObject("open_order_id");
                    out.add(
                            new DiningTable(
                                    r.getInt("id"),
                                    r.getString("floor"),
                                    r.getString("name"),
                                    r.getInt("seats"),
                                    r.getBoolean("occupied"),
                                    order));
                }
            }
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Floor names in alphabetical order. */
    public List<String> floors() {
        List<String> out = new ArrayList<>();
        try (Statement s = db.connection().createStatement();
                ResultSet r = s.executeQuery("SELECT name FROM floors ORDER BY name")) {
            while (r.next()) out.add(r.getString(1));
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Adds a table, creating its floor if needed. */
    public void addTable(String floor, String name, int seats) {
        db.execute("INSERT OR IGNORE INTO floors(name) VALUES(?)", floor);
        db.execute("INSERT INTO dining_tables(floor,name,seats) VALUES(?,?,?)", floor, name, seats);
    }
}

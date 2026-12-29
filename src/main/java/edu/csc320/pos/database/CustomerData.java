package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import java.sql.*;
import java.util.*;

/** Customers that can be attached to a sale. */
public final class CustomerData {
    private final Database db;

    /** Works on the shared database connection. */
    public CustomerData(Database db) {
        this.db = db;
    }

    /** Customers whose name or phone contains the search text. */
    public List<Customer> customers(String search) {
        List<Customer> out = new ArrayList<>();
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT id,name,phone FROM customers WHERE active=1 AND"
                                        + " (lower(name) LIKE ? OR phone LIKE ?) ORDER BY name")) {
            String q = "%" + (search == null ? "" : search.toLowerCase()) + "%";
            p.setString(1, q);
            p.setString(2, q);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) out.add(new Customer(r.getInt(1), r.getString(2), r.getString(3)));
            }
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Creates a customer and returns it. */
    public Customer addCustomer(String name, String phone) {
        if (name == null || name.isBlank())
            throw new IllegalArgumentException("Customer name is required.");
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "INSERT INTO customers(name,phone) VALUES(?,?)",
                                Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1, name.trim());
            p.setString(2, phone == null ? "" : phone.trim());
            p.executeUpdate();
            try (ResultSet r = p.getGeneratedKeys()) {
                if (r.next())
                    return new Customer(
                            r.getInt(1), name.trim(), phone == null ? "" : phone.trim());
            }
            throw new SQLException("No customer id");
        } catch (Exception e) {
            throw db.failure(e);
        }
    }
}

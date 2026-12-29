package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import java.sql.*;
import java.util.*;

/** Starting data put into a brand-new database: demo user, menu, tables and settings. */
public final class SeedData {
    private final Database db;

    /** Keeps the database that the starting data is written into. */
    public SeedData(Database db) {
        this.db = db;
    }

    /**
     * Fills an empty database (demo Admin with PIN 1234, categories, menu, add-ons, 20 tables,
     * default settings). Each part is added only once, so your own changes are never overwritten.
     */
    public void seedData() throws Exception {
        if (count("users") == 0) db.userData().createUser("Demo Cashier", "Admin", "1234");
        if (count("categories") == 0) {
            String[] categories = {"Burgers", "Pizza", "Salads", "Drinks", "Desserts"};
            for (String name : categories) db.categoryData().addCategory(name);
            db.productData()
                    .addProduct(
                            db.categoryData().categoryId("Burgers"), "Classic Burger", 8.50, 30);
            db.productData()
                    .addProduct(
                            db.categoryData().categoryId("Burgers"),
                            "Cedar Chicken Burger",
                            9.25,
                            24);
            db.productData()
                    .addProduct(
                            db.categoryData().categoryId("Pizza"), "Margherita Pizza", 10.00, 18);
            db.productData()
                    .addProduct(
                            db.categoryData().categoryId("Pizza"), "Pepperoni Pizza", 12.50, 15);
            db.productData()
                    .addProduct(db.categoryData().categoryId("Salads"), "Fattoush", 6.50, 20);
            db.productData()
                    .addProduct(db.categoryData().categoryId("Salads"), "Caesar Salad", 7.75, 16);
            db.productData()
                    .addProduct(db.categoryData().categoryId("Drinks"), "Fresh Lemonade", 3.25, 40);
            db.productData()
                    .addProduct(
                            db.categoryData().categoryId("Drinks"), "Sparkling Water", 2.00, 50);
            db.productData()
                    .addProduct(
                            db.categoryData().categoryId("Desserts"), "Chocolate Cake", 5.50, 10);
            db.productData()
                    .addProduct(db.categoryData().categoryId("Desserts"), "Cheesecake", 5.75, 8);
        }
        if (count("addons") == 0) {
            int large = db.addOnData().addAddOn("Size", "Large", 2.0, true);
            int regular = db.addOnData().addAddOn("Size", "Regular", 0, true);
            int cheese = db.addOnData().addAddOn("Extras", "Extra cheese", 1.0, false);
            int bacon = db.addOnData().addAddOn("Extras", "Bacon", 1.5, false);
            for (Product p : db.productData().products(false))
                if (p.categoryId() == db.categoryData().categoryId("Burgers")
                        || p.categoryId() == db.categoryData().categoryId("Pizza")) {
                    db.addOnData().assignAddOn(p.id(), regular);
                    db.addOnData().assignAddOn(p.id(), large);
                    db.addOnData().assignAddOn(p.id(), cheese);
                    if (p.categoryId() == db.categoryData().categoryId("Burgers"))
                        db.addOnData().assignAddOn(p.id(), bacon);
                }
        }
        int tableCount = count("dining_tables");
        // Seed tables only once, so tables deleted in Maintenance stay deleted.
        if (tableCount == 0
                && db.scalar("SELECT COUNT(*) FROM settings WHERE key='tables_seeded'") == 0) {
            for (int i = 1; i <= 20; i++)
                db.tableData()
                        .addTable(
                                i <= 10 ? "Main Floor" : "Terrace",
                                "Table " + i,
                                i % 5 == 0 ? 6 : 4);
        }
        setDefault("tables_seeded", "true");
        // Positions used to be fine grid cells; they are now card slots, so arrange those floors
        // afresh.
        if (db.scalar("SELECT COUNT(*) FROM settings WHERE key='layout_slots'") == 0) {
            db.execute("UPDATE dining_tables SET pos_x=NULL,pos_y=NULL");
            setDefault("layout_slots", "true");
        }
        db.execute(
                "INSERT OR IGNORE INTO floors(name) SELECT DISTINCT floor FROM dining_tables WHERE"
                        + " active=1");
        if (db.scalar("SELECT COUNT(*) FROM settings WHERE key='reasons_seeded'") == 0) {
            for (String reason :
                    List.of(
                            "Customer changed their mind",
                            "Wrong item entered",
                            "Quality issue",
                            "Duplicate order"))
                db.execute("INSERT INTO cancel_reasons(name) VALUES(?)", reason);
            setDefault("reasons_seeded", "true");
        }
        // There must always be someone who can open Maintenance.
        db.execute(
                "UPDATE users SET role='Admin' WHERE id=(SELECT MIN(id) FROM users WHERE active=1)"
                        + " AND NOT EXISTS(SELECT 1 FROM users WHERE active=1 AND role='Admin')");
        setDefault("currency", "USD");
        setDefault("currency_usd_enabled", "true");
        setDefault("currency_lbp_enabled", "true");
        setDefault("usd_lbp_rate", "89500");
        setDefault("restaurant_name", "Hamster");
        setDefault("opening_cash", "100.00");
        db.execute(
                "UPDATE settings SET value='Hamster' WHERE key='restaurant_name' AND value IN"
                        + " ('Cedar Table','Hamster POS','HAMSTER POS')");
        db.execute(
                "UPDATE products SET name='Hamster Chicken Burger' WHERE name='Cedar Chicken"
                        + " Burger'");
    }

    /** Number of rows in a table, used to tell whether it is still empty. */
    private int count(String table) throws SQLException {
        try (Statement s = db.connection().createStatement();
                ResultSet r = s.executeQuery("SELECT COUNT(*) FROM " + table)) {
            return r.next() ? r.getInt(1) : 0;
        }
    }

    /** Saves a setting only if it does not exist yet. */
    private void setDefault(String key, String value) throws SQLException {
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "INSERT OR IGNORE INTO settings(key,value) VALUES(?,?)")) {
            p.setString(1, key);
            p.setString(2, value);
            p.executeUpdate();
        }
    }
}

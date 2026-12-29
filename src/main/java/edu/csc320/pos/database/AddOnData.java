package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import java.sql.*;
import java.util.*;

/** Add-ons (extra cheese, sizes...) and which products offer them. */
public final class AddOnData {
    private final Database db;

    /** Works on the shared database connection. */
    public AddOnData(Database db) {
        this.db = db;
    }

    /** One add-on on a sold line. Estimated means its price was not saved with the sale. */
    public record Charge(String name, double price, boolean estimated) {}

    /**
     * Pairs the saved add-on names with their saved prices. Sales made before prices were saved use
     * the add-on's current price.
     */
    public static List<Charge> charges(Connection connection, String names, String prices)
            throws SQLException {
        List<Charge> out = new ArrayList<>();
        if (names == null || names.isBlank()) return out;
        String[] name = names.split(", ");
        String[] price = prices == null || prices.isBlank() ? new String[0] : prices.split(";");
        for (int i = 0; i < name.length; i++) {
            if (price.length == name.length) {
                out.add(new Charge(name[i], Double.parseDouble(price[i]), false));
                continue;
            }
            try (var p =
                    connection.prepareStatement(
                            "SELECT price FROM addons WHERE name=? ORDER BY active DESC,id DESC"
                                    + " LIMIT 1")) {
                p.setString(1, name[i]);
                try (var r = p.executeQuery()) {
                    out.add(new Charge(name[i], r.next() ? r.getDouble(1) : 0, true));
                }
            }
        }
        return out;
    }

    /** The add-ons offered when this product is chosen. */
    public List<AddOn> addOnsForProduct(int productId) {
        List<AddOn> out = new ArrayList<>();
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT a.* FROM addons a JOIN product_addons pa ON"
                                    + " pa.addon_id=a.id WHERE pa.product_id=? AND a.active=1 ORDER"
                                    + " BY group_name,name")) {
            p.setInt(1, productId);
            try (ResultSet r = p.executeQuery()) {
                while (r.next())
                    out.add(
                            new AddOn(
                                    r.getInt("id"),
                                    r.getString("group_name"),
                                    r.getString("name"),
                                    r.getDouble("price"),
                                    r.getBoolean("required")));
            }
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Every active add-on. */
    public List<AddOn> allAddOns() {
        List<AddOn> out = new ArrayList<>();
        try (Statement s = db.connection().createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT * FROM addons WHERE active=1 ORDER BY group_name,name")) {
            while (r.next())
                out.add(
                        new AddOn(
                                r.getInt("id"),
                                r.getString("group_name"),
                                r.getString("name"),
                                r.getDouble("price"),
                                r.getBoolean("required")));
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Creates an add-on and returns its id. */
    public int addAddOn(String group, String name, double price, boolean required) {
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "INSERT INTO addons(group_name,name,price,required)"
                                        + " VALUES(?,?,?,?)",
                                Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1, group);
            p.setString(2, name);
            p.setDouble(3, price);
            p.setInt(4, required ? 1 : 0);
            p.executeUpdate();
            try (ResultSet r = p.getGeneratedKeys()) {
                return r.next() ? r.getInt(1) : 0;
            }
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Offers an add-on with a product. */
    public void assignAddOn(int productId, int addOnId) {
        db.execute(
                "INSERT OR IGNORE INTO product_addons(product_id,addon_id) VALUES(?,?)",
                productId,
                addOnId);
    }

    /** Names of the option groups, such as Size or Extras. */
    public List<String> addOnGroups() {
        List<String> out = new ArrayList<>();
        try (Statement s = db.connection().createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT DISTINCT group_name FROM addons WHERE active=1 ORDER BY"
                                        + " group_name")) {
            while (r.next()) out.add(r.getString(1));
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Which groups a product currently offers. */
    public Set<String> assignedAddOnGroups(int productId) {
        Set<String> out = new LinkedHashSet<>();
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT DISTINCT a.group_name FROM addons a JOIN product_addons pa"
                                        + " ON pa.addon_id=a.id WHERE pa.product_id=?")) {
            p.setInt(1, productId);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) out.add(r.getString(1));
            }
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Replaces the groups a product offers, all in one transaction. */
    public void setProductAddOnGroups(int productId, Set<String> groups) {
        try {
            db.connection().setAutoCommit(false);
            db.execute("DELETE FROM product_addons WHERE product_id=?", productId);
            try (PreparedStatement p =
                    db.connection()
                            .prepareStatement(
                                    "INSERT INTO product_addons(product_id,addon_id) SELECT ?,id"
                                            + " FROM addons WHERE group_name=? AND active=1")) {
                for (String group : groups) {
                    p.setInt(1, productId);
                    p.setString(2, group);
                    p.addBatch();
                }
                p.executeBatch();
            }
            db.connection().commit();
        } catch (Exception e) {
            db.rollback();
            throw db.failure(e);
        } finally {
            db.autoCommit();
        }
    }
}

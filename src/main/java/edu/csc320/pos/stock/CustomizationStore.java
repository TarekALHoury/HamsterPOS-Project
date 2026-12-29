package edu.csc320.pos.stock;

import edu.csc320.pos.database.Database;

import java.sql.*;
import java.util.*;

/** Saves and loads option groups (single or multiple choice, required or not) and their options. */
public final class CustomizationStore {
    /** A group of options and its rules. */
    public record Group(String name, boolean single, String description, boolean required) {}

    /** One option: name, extra price and description. */
    public record Option(String name, double price, String description) {}

    private final Database db;
    private final Connection c;

    /** Works on the shared database connection. */
    public CustomizationStore(Database db) {
        this.db = db;
        c = db.connection();
    }

    /** Runs an SQL change with ? values. */
    private void execute(String sql, Object... values) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) p.setObject(i + 1, values[i]);
            p.executeUpdate();
        }
    }

    /** Creates the option group tables. */
    public void initialize() throws SQLException {
        execute(
                "CREATE TABLE IF NOT EXISTS customization_groups(name TEXT PRIMARY"
                        + " KEY,single_choice INTEGER NOT NULL,description TEXT NOT NULL DEFAULT"
                        + " '',required INTEGER NOT NULL)");
        execute(
                "CREATE TABLE IF NOT EXISTS option_descriptions(option_id INTEGER PRIMARY KEY"
                        + " REFERENCES addons(id),description TEXT NOT NULL)");
        execute(
                "INSERT OR IGNORE INTO customization_groups SELECT"
                    + " group_name,MAX(required),'',MAX(required) FROM addons WHERE active=1 GROUP"
                    + " BY group_name");
    }

    /** All groups. */
    public List<Group> groups() {
        try {
            List<Group> result = new ArrayList<>();
            try (Statement s = c.createStatement();
                    ResultSet r =
                            s.executeQuery("SELECT * FROM customization_groups ORDER BY name")) {
                while (r.next())
                    result.add(
                            new Group(
                                    r.getString(1),
                                    r.getBoolean(2),
                                    r.getString(3),
                                    r.getBoolean(4)));
            }
            return result;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** One group by name, with default rules if it has none saved. */
    public Group group(String name) {
        return groups().stream()
                .filter(g -> g.name().equals(name))
                .findFirst()
                .orElse(new Group(name, false, "", false));
    }

    /** The options of a group. */
    public List<Option> options(String name) {
        try {
            List<Option> result = new ArrayList<>();
            try (PreparedStatement p =
                    c.prepareStatement(
                            "SELECT a.name,a.price,COALESCE(d.description,'') FROM addons a LEFT"
                                    + " JOIN option_descriptions d ON d.option_id=a.id WHERE"
                                    + " a.group_name=? AND a.active=1 ORDER BY a.id")) {
                p.setString(1, name);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next())
                        result.add(new Option(r.getString(1), r.getDouble(2), r.getString(3)));
                }
            }
            return result;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Creates or updates a group, its options and its products in one transaction. */
    public void save(String original, Group group, List<Option> options, Set<Integer> products) {
        if (group.name().isBlank() || options.isEmpty())
            throw new IllegalArgumentException("Enter a group name and at least one option.");
        Set<String> names = new HashSet<>();
        for (Option o : options)
            if (o.name().isBlank()
                    || !names.add(o.name().toLowerCase())
                    || !Double.isFinite(o.price())
                    || o.price() < 0)
                throw new IllegalArgumentException(
                        "Option names must be unique and prices nonnegative.");
        if (groups().stream()
                .anyMatch(
                        g -> g.name().equalsIgnoreCase(group.name()) && !g.name().equals(original)))
            throw new IllegalArgumentException("A group with this name already exists.");
        try {
            c.setAutoCommit(false);
            if (original != null) {
                execute(
                        "DELETE FROM product_addons WHERE addon_id IN (SELECT id FROM addons WHERE"
                                + " group_name=?)",
                        original);
                execute("UPDATE addons SET active=0 WHERE group_name=?", original);
                execute("DELETE FROM customization_groups WHERE name=?", original);
            }
            execute(
                    "INSERT INTO customization_groups VALUES(?,?,?,?)",
                    group.name(),
                    group.single(),
                    group.description(),
                    group.required());
            for (Option o : options) {
                int id =
                        db.addOnData()
                                .addAddOn(group.name(), o.name(), o.price(), group.required());
                execute("INSERT INTO option_descriptions VALUES(?,?)", id, o.description());
                for (int product : products) db.addOnData().assignAddOn(product, id);
            }
            c.commit();
        } catch (Exception e) {
            try {
                c.rollback();
            } catch (SQLException ignored) {
            }
            throw new IllegalArgumentException(e.getMessage(), e);
        } finally {
            try {
                c.setAutoCommit(true);
            } catch (SQLException ignored) {
            }
        }
    }

    /** Which products offer a group. */
    public Set<Integer> assigned(String group) {
        Set<Integer> ids = new HashSet<>();
        for (var p : db.productData().products(false))
            if (db.addOnData().assignedAddOnGroups(p.id()).contains(group)) ids.add(p.id());
        return ids;
    }

    /** Removes a group from products and hides its options. */
    public void delete(String name) {
        try {
            c.setAutoCommit(false);
            execute(
                    "DELETE FROM product_addons WHERE addon_id IN (SELECT id FROM addons WHERE"
                            + " group_name=?)",
                    name);
            execute("UPDATE addons SET active=0 WHERE group_name=?", name);
            execute("DELETE FROM customization_groups WHERE name=?", name);
            c.commit();
        } catch (SQLException e) {
            try {
                c.rollback();
            } catch (SQLException ignored) {
            }
            throw new IllegalStateException(e);
        } finally {
            try {
                c.setAutoCommit(true);
            } catch (SQLException ignored) {
            }
        }
    }
}

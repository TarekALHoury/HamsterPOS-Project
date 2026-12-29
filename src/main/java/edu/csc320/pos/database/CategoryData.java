package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import java.sql.*;
import java.util.*;

/** Product categories. */
public final class CategoryData {
    private final Database db;

    /** Works on the shared database connection. */
    public CategoryData(Database db) {
        this.db = db;
    }

    /** Looks up a category id by its name (0 if not found). */
    public int categoryId(String name) throws SQLException {
        try (PreparedStatement p =
                db.connection().prepareStatement("SELECT id FROM categories WHERE name=?")) {
            p.setString(1, name);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getInt(1) : 0;
            }
        }
    }

    /** All categories in display order; activeOnly hides disabled ones. */
    public List<Category> categories(boolean activeOnly) {
        List<Category> out = new ArrayList<>();
        String sql =
                "SELECT * FROM categories"
                        + (activeOnly ? " WHERE active=1" : "")
                        + " ORDER BY display_order,name";
        try (Statement s = db.connection().createStatement();
                ResultSet r = s.executeQuery(sql)) {
            while (r.next())
                out.add(
                        new Category(
                                r.getInt("id"),
                                r.getString("name"),
                                r.getBoolean("active"),
                                r.getInt("display_order")));
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Adds a category at the end of the list. */
    public void addCategory(String name) {
        saveCategory(null, name, nextCategoryOrder());
    }

    /** Changes the name and keeps the position. */
    public void renameCategory(int id, String name) {
        Category current =
                categories(false).stream().filter(c -> c.id() == id).findFirst().orElseThrow();
        saveCategory(id, name, current.displayOrder());
    }

    /** Adds (id null) or updates a category, checking that the name and position are valid. */
    public void saveCategory(Integer id, String name, int order) {
        if (name == null || name.isBlank())
            throw new IllegalArgumentException("Category name is required.");
        if (order < 1)
            throw new IllegalArgumentException("Display order must be a positive integer.");
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT COUNT(*) FROM categories WHERE display_order=? AND (? IS"
                                        + " NULL OR id<>?)")) {
            p.setInt(1, order);
            if (id == null) {
                p.setNull(2, Types.INTEGER);
                p.setNull(3, Types.INTEGER);
            } else {
                p.setInt(2, id);
                p.setInt(3, id);
            }
            try (ResultSet r = p.executeQuery()) {
                if (r.next() && r.getInt(1) > 0)
                    throw new IllegalArgumentException(
                            "Display order " + order + " is already used.");
            }
            if (id == null)
                db.execute(
                        "INSERT INTO categories(name,display_order) VALUES(?,?)",
                        name.trim(),
                        order);
            else
                db.execute(
                        "UPDATE categories SET name=?,display_order=? WHERE id=?",
                        name.trim(),
                        order,
                        id);
        } catch (SQLException e) {
            throw db.failure(e);
        }
    }

    /** The position after the last category. */
    public int nextCategoryOrder() {
        try (Statement s = db.connection().createStatement();
                ResultSet r =
                        s.executeQuery("SELECT COALESCE(MAX(display_order),0)+1 FROM categories")) {
            return r.next() ? r.getInt(1) : 1;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Deletes a category, but only when no product uses it. */
    public void deleteCategory(int id) {
        try (PreparedStatement check =
                db.connection()
                        .prepareStatement("SELECT COUNT(*) FROM products WHERE category_id=?")) {
            check.setInt(1, id);
            try (ResultSet r = check.executeQuery()) {
                if (r.next() && r.getInt(1) > 0)
                    throw new IllegalStateException(
                            "This category contains products and cannot be deleted.");
            }
            db.execute("DELETE FROM categories WHERE id=?", id);
        } catch (SQLException e) {
            throw db.failure(e);
        }
    }
}

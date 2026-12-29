package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

/** Products and their stock. */
public final class ProductData {
    private final Database db;

    /** Works on the shared database connection. */
    public ProductData(Database db) {
        this.db = db;
    }

    /** Removes a product and its add-on links. A product with sales history cannot be deleted. */
    public void deleteProduct(int id) {
        try {
            db.connection().setAutoCommit(false);
            db.execute("DELETE FROM product_addons WHERE product_id=?", id);
            // Current quantities per location are not history; history rows still block the delete.
            db.execute("DELETE FROM location_stock WHERE product_id=?", id);
            db.execute("DELETE FROM products WHERE id=?", id);
            db.connection().commit();
        } catch (Exception e) {
            db.rollback();
            throw new IllegalStateException(
                    "Could not delete this product. Products referenced by sales or stock history"
                            + " must be kept; you can mark them inactive instead.",
                    e);
        } finally {
            db.autoCommit();
        }
    }

    /** All products as short Product records. */
    public List<Product> products(boolean activeOnly) {
        List<Product> out = new ArrayList<>();
        String sql =
                "SELECT * FROM products" + (activeOnly ? " WHERE active=1" : "") + " ORDER BY name";
        try (Statement s = db.connection().createStatement();
                ResultSet r = s.executeQuery(sql)) {
            while (r.next()) out.add(product(r));
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Active products for the Sales grid, filtered by category (0 = all) and search text. */
    public List<Product> productsByCategory(int categoryId, String search) {
        List<Product> out = new ArrayList<>();
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT * FROM products WHERE active=1 AND (?=0 OR category_id=?)"
                                        + " AND lower(name) LIKE ? ORDER BY name")) {
            p.setInt(1, categoryId);
            p.setInt(2, categoryId);
            p.setString(3, "%" + search.toLowerCase() + "%");
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) out.add(product(r));
            }
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Builds a Product from one database row. */
    public Product product(ResultSet r) throws SQLException {
        return new Product(
                r.getInt("id"),
                r.getInt("category_id"),
                r.getString("name"),
                r.getDouble("price"),
                r.getInt("stock"),
                r.getInt("low_stock_at"),
                r.getBoolean("active"),
                r.getBoolean("track_stock"));
    }

    /** Quick insert used for the starting menu. */
    public void addProduct(int categoryId, String name, double price, int stock) {
        db.execute(
                "INSERT INTO products(category_id,name,price,stock) VALUES(?,?,?,?)",
                categoryId,
                name.trim(),
                price,
                stock);
    }

    /** Updates the basic fields. Not used by any screen at the moment. */
    public void updateProduct(Product p) {
        db.execute(
                "UPDATE products SET category_id=?,name=?,price=?,active=? WHERE id=?",
                p.categoryId(),
                p.name(),
                p.price(),
                p.active() ? 1 : 0,
                p.id());
    }

    /** Products with all their fields, searched by name or barcode (Products screen). */
    public List<ProductDetails> productDetailsList(String search) {
        List<ProductDetails> out = new ArrayList<>();
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT * FROM products WHERE lower(name) LIKE ? OR lower(barcode)"
                                        + " LIKE ? ORDER BY name")) {
            String q = "%" + (search == null ? "" : search.toLowerCase()) + "%";
            p.setString(1, q);
            p.setString(2, q);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) out.add(productDetails(r));
            }
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** One product with all its fields, or null. */
    public ProductDetails productDetails(int id) {
        try (PreparedStatement p =
                db.connection().prepareStatement("SELECT * FROM products WHERE id=?")) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? productDetails(r) : null;
            }
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Builds a ProductDetails from one database row. */
    private ProductDetails productDetails(ResultSet r) throws SQLException {
        return new ProductDetails(
                r.getInt("id"),
                r.getInt("category_id"),
                r.getString("name"),
                r.getString("description"),
                r.getString("barcode"),
                r.getDouble("price"),
                r.getDouble("cost_price"),
                r.getBoolean("track_stock"),
                r.getInt("stock"),
                r.getBoolean("active"),
                r.getString("image_path"));
    }

    /** Adds (id 0) or updates a product from the Products form and returns its id. */
    public int saveProduct(ProductDetails d) {
        if (d.name() == null || d.name().isBlank())
            throw new IllegalArgumentException("Product name is required.");
        if (d.price() < 0 || d.costPrice() < 0)
            throw new IllegalArgumentException("Prices cannot be negative.");
        try {
            if (d.id() == 0) {
                try (PreparedStatement p =
                        db.connection()
                                .prepareStatement(
                                        "INSERT INTO"
                                            + " products(category_id,name,description,barcode,price,cost_price,track_stock,stock,active,image_path)"
                                            + " VALUES(?,?,?,?,?,?,?,?,?,?)",
                                        Statement.RETURN_GENERATED_KEYS)) {
                    setProductDetails(p, d, false);
                    p.executeUpdate();
                    try (ResultSet r = p.getGeneratedKeys()) {
                        return r.next() ? r.getInt(1) : 0;
                    }
                }
            }
            try (PreparedStatement p =
                    db.connection()
                            .prepareStatement(
                                    "UPDATE products SET"
                                        + " category_id=?,name=?,description=?,barcode=?,price=?,cost_price=?,track_stock=?,stock=?,active=?,image_path=?"
                                        + " WHERE id=?")) {
                setProductDetails(p, d, true);
                p.executeUpdate();
                return d.id();
            }
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Puts the form values into the ? marks of the insert or update statement. */
    private void setProductDetails(PreparedStatement p, ProductDetails d, boolean includeId)
            throws SQLException {
        p.setInt(1, d.categoryId());
        p.setString(2, d.name().trim());
        p.setString(3, d.description() == null ? "" : d.description().trim());
        p.setString(4, d.barcode() == null ? "" : d.barcode().trim());
        p.setDouble(5, d.price());
        p.setDouble(6, d.costPrice());
        p.setInt(7, d.trackStock() ? 1 : 0);
        p.setInt(8, d.stock());
        p.setInt(9, d.active() ? 1 : 0);
        p.setString(10, d.imagePath() == null ? "" : d.imagePath());
        if (includeId) p.setInt(11, d.id());
    }

    /** Adds or removes stock and records why. Not used by any screen at the moment. */
    public void adjustStock(int productId, int change, String reason) {
        try {
            db.connection().setAutoCommit(false);
            db.execute("UPDATE products SET stock=MAX(0,stock+?) WHERE id=?", change, productId);
            db.execute(
                    "INSERT INTO inventory_movements(product_id,change_amount,reason,created_at)"
                            + " VALUES(?,?,?,?)",
                    productId,
                    change,
                    reason,
                    db.now());
            db.connection().commit();
        } catch (Exception e) {
            db.rollback();
            throw db.failure(e);
        } finally {
            db.autoCommit();
        }
    }

    /** The stock history of all products, newest first. */
    public List<StockMovement> movements() {
        List<StockMovement> out = new ArrayList<>();
        try (Statement s = db.connection().createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT m.created_at,p.name,m.change_amount,m.reason FROM"
                                    + " inventory_movements m JOIN products p ON p.id=m.product_id"
                                    + " ORDER BY m.id DESC LIMIT 100")) {
            while (r.next())
                out.add(
                        new StockMovement(
                                LocalDateTime.parse(r.getString(1), Database.TIME),
                                r.getString(2),
                                r.getInt(3),
                                r.getString(4)));
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Stops a sale that needs more than is in stock, unless the product may be oversold. */
    public void validateStock(List<CartItem> cart) {
        Map<Integer, Integer> quantities = new HashMap<>();
        for (CartItem item : cart)
            quantities.merge(item.product().id(), item.quantity(), Integer::sum);
        for (var entry : quantities.entrySet()) {
            ProductDetails product = productDetails(entry.getKey());
            if (product == null || !product.active())
                throw new IllegalArgumentException("Product is no longer available.");
            if (product.trackStock()
                    && entry.getValue() > product.stock()
                    && !canOversell(entry.getKey()))
                throw new IllegalArgumentException(
                        product.name()
                                + ": only "
                                + product.stock()
                                + " in stock; requested "
                                + entry.getValue()
                                + ". Reduce the quantity.");
        }
    }

    /**
     * Whether a product may be sold below zero: Allow, Block, or follow the "Oversell all" switch.
     */
    public boolean canOversell(int productId) {
        try (PreparedStatement p =
                db.connection().prepareStatement("SELECT oversell FROM products WHERE id=?")) {
            p.setInt(1, productId);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) return false;
                return switch (r.getString(1)) {
                    case "ALLOW" -> true;
                    case "BLOCK" -> false;
                    default -> "true".equals(db.settings().setting("oversell_all"));
                };
            }
        } catch (SQLException e) {
            throw db.failure(e);
        }
    }
}

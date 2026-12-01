package edu.csc320.pos;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Simple data objects shared by the screens and database layer. */
public final class Models {
    private Models() {}

    public record User(int id, String name, String role) { @Override public String toString() { return name; } }
    public record Category(int id, String name, boolean active, int displayOrder) {
        public Category(int id,String name,boolean active){this(id,name,active,0);}
        @Override public String toString() { return name; }
    }
    public record Product(int id, int categoryId, String name, double price, int stock, int lowStockAt, boolean active, boolean trackStock) {
        public Product(int id,int categoryId,String name,double price,int stock,int lowStockAt,boolean active){this(id,categoryId,name,price,stock,lowStockAt,active,true);}
        @Override public String toString() { return name; }
    }
    public record ProductDetails(int id,int categoryId,String name,String description,String barcode,double price,double costPrice,boolean trackStock,int stock,boolean active,String imagePath) {}
    public record DiningTable(int id, String floor, String name, int seats, boolean occupied, Integer openOrderId) {}
    public record AddOn(int id, String groupName, String name, double price, boolean required) { @Override public String toString() { return name; } }
    public record SaleSummary(int id, LocalDateTime time, String cashier, String tableName, double total, String status) {}
    public record SaleLine(String product, int quantity, double unitPrice, String options) {
        public double total() { return quantity * unitPrice; }
    }
    public record ProductSales(String product, int quantity, double total) {}
    public record StockMovement(LocalDateTime time, String product, int change, String reason) {}

    public static final class CartItem {
        private final Product product;
        private int quantity;
        private final List<AddOn> options;
        private final Double savedUnitPrice;

        public CartItem(Product product, int quantity, List<AddOn> options) {
            this(product, quantity, options, null);
        }
        public CartItem(Product product, int quantity, List<AddOn> options, Double savedUnitPrice) {
            this.product = product; this.quantity = quantity; this.options = new ArrayList<>(options); this.savedUnitPrice = savedUnitPrice;
        }
        public Product product() { return product; }
        public int quantity() { return quantity; }
        public void setQuantity(int value) { quantity = Math.max(1, value); }
        public List<AddOn> options() { return List.copyOf(options); }
        public double unitPrice() { return savedUnitPrice == null ? product.price() + options.stream().mapToDouble(AddOn::price).sum() : savedUnitPrice; }
        public double total() { return unitPrice() * quantity; }
        public String optionText() { return options.stream().map(AddOn::name).reduce((a, b) -> a + ", " + b).orElse(""); }
    }
}

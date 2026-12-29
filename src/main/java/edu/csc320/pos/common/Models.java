package edu.csc320.pos.common;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Simple data objects shared by the screens and database layer. */
public final class Models {
    private Models() {}

    public record User(int id, String name, String role) {
        @Override
        public String toString() {
            return name;
        }
    }

    public record Category(int id, String name, boolean active, int displayOrder) {
        public Category(int id, String name, boolean active) {
            this(id, name, active, 0);
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public record Product(
            int id,
            int categoryId,
            String name,
            double price,
            int stock,
            int lowStockAt,
            boolean active,
            boolean trackStock) {
        public Product(
                int id,
                int categoryId,
                String name,
                double price,
                int stock,
                int lowStockAt,
                boolean active) {
            this(id, categoryId, name, price, stock, lowStockAt, active, true);
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public record ProductDetails(
            int id,
            int categoryId,
            String name,
            String description,
            String barcode,
            double price,
            double costPrice,
            boolean trackStock,
            int stock,
            boolean active,
            String imagePath) {}

    public record DiningTable(
            int id, String floor, String name, int seats, boolean occupied, Integer openOrderId) {}

    public record AddOn(int id, String groupName, String name, double price, boolean required) {
        @Override
        public String toString() {
            return name;
        }
    }

    public record Customer(int id, String name, String phone) {
        @Override
        public String toString() {
            return phone == null || phone.isBlank() ? name : name + " — " + phone;
        }
    }

    public record OrderState(double orderDiscount, Customer customer) {}

    public record CurrencySettings(boolean usdEnabled, boolean lbpEnabled, double usdToLbp) {}

    public record SaleSummary(
            int id,
            LocalDateTime time,
            String cashier,
            String tableName,
            String customer,
            double total,
            String status,
            String floor) {
        public SaleSummary(
                int id,
                LocalDateTime time,
                String cashier,
                String tableName,
                String customer,
                double total,
                String status) {
            this(id, time, cashier, tableName, customer, total, status, "");
        }
    }

    public record SaleLine(
            String product, int quantity, double unitPrice, String options, double discount) {
        public double total() {
            return Math.max(0, quantity * unitPrice - discount);
        }
    }

    public record ProductSales(String product, int quantity, double total) {}

    public record StockMovement(LocalDateTime time, String product, int change, String reason) {}

    public static final class CartItem {
        private final Product product;
        private int quantity;
        private final List<AddOn> options;
        private final Double savedUnitPrice;
        private double discount;

        public CartItem(Product product, int quantity, List<AddOn> options) {
            this(product, quantity, options, null, 0);
        }

        public CartItem(Product product, int quantity, List<AddOn> options, Double savedUnitPrice) {
            this(product, quantity, options, savedUnitPrice, 0);
        }

        public CartItem(
                Product product,
                int quantity,
                List<AddOn> options,
                Double savedUnitPrice,
                double discount) {
            this.product = product;
            this.quantity = quantity;
            this.options = new ArrayList<>(options);
            this.savedUnitPrice = savedUnitPrice;
            setDiscount(discount);
        }

        public Product product() {
            return product;
        }

        public int quantity() {
            return quantity;
        }

        public void setQuantity(int value) {
            quantity = Math.max(1, value);
        }

        public List<AddOn> options() {
            return List.copyOf(options);
        }

        public double unitPrice() {
            return savedUnitPrice == null
                    ? product.price() + options.stream().mapToDouble(AddOn::price).sum()
                    : savedUnitPrice;
        }

        public double subtotal() {
            return unitPrice() * quantity;
        }

        public double discount() {
            return discount;
        }

        public void setDiscount(double value) {
            discount = Math.max(0, Math.min(value, subtotal()));
        }

        public void applyPercentageDiscount(double percent) {
            if (percent < 0 || percent > 100)
                throw new IllegalArgumentException("Percentage must be between 0 and 100.");
            setDiscount(subtotal() * percent / 100.0);
        }

        public void applyFixedDiscount(double amount) {
            if (amount < 0) throw new IllegalArgumentException("Discount cannot be negative.");
            setDiscount(amount);
        }

        public double total() {
            return Math.max(0, subtotal() - discount);
        }

        public String optionText() {
            return options.stream().map(AddOn::name).reduce((a, b) -> a + ", " + b).orElse("");
        }
    }
}

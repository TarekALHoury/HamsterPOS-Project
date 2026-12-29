package edu.csc320.pos.common;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Small data objects (records) passed between the screens and the database. */
public final class Models {
    /** Not meant to be created: it only groups the records. */
    private Models() {}

    /** A signed-in person and their role (Admin or Cashier). */
    public record User(int id, String name, String role) {
        /** Text shown for this object in lists and drop-downs. */
        @Override
        public String toString() {
            return name;
        }
    }

    /** A product category. */
    public record Category(int id, String name, boolean active, int displayOrder) {
        /** Shortcut without a display position. */
        public Category(int id, String name, boolean active) {
            this(id, name, active, 0);
        }

        /** Shows the name. */
        @Override
        public String toString() {
            return name;
        }
    }

    /** A product as the Sales screen needs it. */
    public record Product(
            int id,
            int categoryId,
            String name,
            double price,
            int stock,
            int lowStockAt,
            boolean active,
            boolean trackStock) {
        /** Shortcut for a product that tracks stock. */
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

        /** Shows the name. */
        @Override
        public String toString() {
            return name;
        }
    }

    /** Every field of a product, used by the Products form. */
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

    /** A table and the id of its open order, if any. */
    public record DiningTable(
            int id, String floor, String name, int seats, boolean occupied, Integer openOrderId) {}

    /** An extra or option with its price. */
    public record AddOn(int id, String groupName, String name, double price, boolean required) {
        /** Shows the name. */
        @Override
        public String toString() {
            return name;
        }
    }

    /** A customer that can be attached to a sale. */
    public record Customer(int id, String name, String phone) {
        /** Shows the name and phone. */
        @Override
        public String toString() {
            return phone == null || phone.isBlank() ? name : name + " — " + phone;
        }
    }

    /** Order discount and customer of an open order. */
    public record OrderState(double orderDiscount, Customer customer) {}

    /** Which currencies are shown and the USD to LBP rate. */
    public record CurrencySettings(boolean usdEnabled, boolean lbpEnabled, double usdToLbp) {}

    /** One ticket in the history list. */
    public record SaleSummary(
            int id,
            LocalDateTime time,
            String cashier,
            String tableName,
            String customer,
            double total,
            String status,
            String floor) {
        /** Shortcut without a floor. */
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

    /** One line of a receipt. */
    public record SaleLine(
            String product, int quantity, double unitPrice, String options, double discount) {
        /** Line total after its discount. */
        public double total() {
            return Math.max(0, quantity * unitPrice - discount);
        }
    }

    /** Sales figures for one product. */
    public record ProductSales(String product, int quantity, double total) {}

    /** One change of stock and its reason. */
    public record StockMovement(LocalDateTime time, String product, int change, String reason) {}

    /**
     * One line of the order being built: a product, quantity, chosen options and discount. All
     * prices are in USD.
     */
    public static final class CartItem {
        private final Product product;
        private int quantity;
        private final List<AddOn> options;
        private final Double savedUnitPrice;
        private double discount;

        /** A new line. */
        public CartItem(Product product, int quantity, List<AddOn> options) {
            this(product, quantity, options, null, 0);
        }

        /** A line loaded with the price it was saved at. */
        public CartItem(Product product, int quantity, List<AddOn> options, Double savedUnitPrice) {
            this(product, quantity, options, savedUnitPrice, 0);
        }

        /** A line with every value. */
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

        /** The product on this line. */
        public Product product() {
            return product;
        }

        /** How many. */
        public int quantity() {
            return quantity;
        }

        /** Changes the quantity (at least 1). */
        public void setQuantity(int value) {
            quantity = Math.max(1, value);
        }

        /** The chosen add-ons (a copy, so it cannot be changed from outside). */
        public List<AddOn> options() {
            return List.copyOf(options);
        }

        /** Saved price if there is one, otherwise product price plus options. */
        public double unitPrice() {
            return savedUnitPrice == null
                    ? product.price() + options.stream().mapToDouble(AddOn::price).sum()
                    : savedUnitPrice;
        }

        /** Price times quantity. */
        public double subtotal() {
            return unitPrice() * quantity;
        }

        /** Discount on this line. */
        public double discount() {
            return discount;
        }

        /** Keeps the discount between 0 and the subtotal. */
        public void setDiscount(double value) {
            discount = Math.max(0, Math.min(value, subtotal()));
        }

        /** Discount as a percentage. */
        public void applyPercentageDiscount(double percent) {
            if (percent < 0 || percent > 100)
                throw new IllegalArgumentException("Percentage must be between 0 and 100.");
            setDiscount(subtotal() * percent / 100.0);
        }

        /** Discount as an amount. */
        public void applyFixedDiscount(double amount) {
            if (amount < 0) throw new IllegalArgumentException("Discount cannot be negative.");
            setDiscount(amount);
        }

        /** What the line costs after its discount. */
        public double total() {
            return Math.max(0, subtotal() - discount);
        }

        /** Option prices in the same order as the names, as stored. */
        public String optionPrices() {
            return options.stream()
                    .map(o -> Double.toString(o.price()))
                    .reduce((a, b) -> a + ";" + b)
                    .orElse("");
        }

        /** Option names joined with commas, as stored and printed. */
        public String optionText() {
            return options.stream().map(AddOn::name).reduce((a, b) -> a + ", " + b).orElse("");
        }
    }
}

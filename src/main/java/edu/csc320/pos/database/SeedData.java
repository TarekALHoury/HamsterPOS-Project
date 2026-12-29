package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.stock.CustomizationStore;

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
        if (count("categories") == 0 && count("products") == 0) seedMenu();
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
    }

    /** The starting menu: categories, products and the option groups offered with them. */
    private void seedMenu() throws Exception {
        String[] categories = {"Burgers", "Pizza", "Salads", "Drinks", "Desserts"};
        for (String name : categories) db.categoryData().addCategory(name);
        product(
                "Burgers",
                "Classic Beef Burger",
                8.50,
                40,
                "Beef patty, lettuce, tomato, onion and house sauce");
        product("Burgers", "Cheeseburger", 9.50, 40, "Beef patty with melted cheddar and pickles");
        product(
                "Burgers",
                "Mushroom Swiss Burger",
                10.50,
                30,
                "Beef patty, Swiss cheese and sauteed mushrooms");
        product(
                "Burgers",
                "Crispy Chicken Burger",
                9.00,
                35,
                "Fried chicken breast, coleslaw and garlic mayo");
        product("Pizza", "Margherita Pizza", 10.00, 30, "Tomato sauce, mozzarella and basil");
        product(
                "Pizza",
                "Pepperoni Pizza",
                12.50,
                30,
                "Tomato sauce, mozzarella and beef pepperoni");
        product("Pizza", "Vegetarian Pizza", 11.50, 25, "Peppers, mushrooms, olives and onion");
        product(
                "Pizza",
                "BBQ Chicken Pizza",
                13.00,
                25,
                "Chicken, barbecue sauce, onion and mozzarella");
        product(
                "Salads",
                "Fattoush",
                6.50,
                30,
                "Fresh vegetables, toasted bread and sumac dressing");
        product("Salads", "Tabbouleh", 6.00, 30, "Parsley, tomato, bulgur, lemon and olive oil");
        product(
                "Salads",
                "Caesar Salad",
                7.75,
                25,
                "Romaine, parmesan, croutons and Caesar dressing");
        product("Salads", "Greek Salad", 7.50, 25, "Tomato, cucumber, olives and feta");
        product("Drinks", "Fresh Lemonade", 3.25, 80, "Squeezed to order");
        product("Drinks", "Soft Drink", 2.00, 120, "Chilled can");
        product("Drinks", "Still Water", 1.00, 120, "500 ml bottle");
        product("Drinks", "Sparkling Water", 2.00, 80, "330 ml bottle");
        product("Drinks", "Turkish Coffee", 2.50, 100, "Traditional coffee with cardamom");
        product("Desserts", "Chocolate Cake", 5.50, 20, "Warm chocolate slice");
        product("Desserts", "Cheesecake", 5.75, 20, "Creamy baked cheesecake");
        product("Desserts", "Knafeh", 6.00, 25, "Cheese pastry with orange blossom syrup");
        CustomizationStore options = new CustomizationStore(db);
        options.initialize();
        group(
                options,
                new CustomizationStore.Group("Make it a meal", true, "Add one side", false),
                List.of(
                        "Classic Beef Burger",
                        "Cheeseburger",
                        "Mushroom Swiss Burger",
                        "Crispy Chicken Burger"),
                new CustomizationStore.Option("French fries", 2.50, ""),
                new CustomizationStore.Option("Potato wedges", 3.00, ""),
                new CustomizationStore.Option("Coleslaw", 2.00, ""));
        group(
                options,
                new CustomizationStore.Group(
                        "Burger extras", false, "Add as many as you like", false),
                List.of(
                        "Classic Beef Burger",
                        "Cheeseburger",
                        "Mushroom Swiss Burger",
                        "Crispy Chicken Burger"),
                new CustomizationStore.Option("Extra cheese", 1.00, ""),
                new CustomizationStore.Option("Beef bacon", 1.50, ""),
                new CustomizationStore.Option("Fried egg", 1.00, ""),
                new CustomizationStore.Option("Mushrooms", 1.25, ""),
                new CustomizationStore.Option("Extra patty", 3.50, ""));
        group(
                options,
                new CustomizationStore.Group("Leave out", false, "Remove from the burger", false),
                List.of(
                        "Classic Beef Burger",
                        "Cheeseburger",
                        "Mushroom Swiss Burger",
                        "Crispy Chicken Burger"),
                new CustomizationStore.Option("No onion", 0.00, ""),
                new CustomizationStore.Option("No tomato", 0.00, ""),
                new CustomizationStore.Option("No pickles", 0.00, ""),
                new CustomizationStore.Option("No sauce", 0.00, ""));
        group(
                options,
                new CustomizationStore.Group("Pizza size", true, "Choose a size", true),
                List.of(
                        "Margherita Pizza",
                        "Pepperoni Pizza",
                        "Vegetarian Pizza",
                        "BBQ Chicken Pizza"),
                new CustomizationStore.Option("Medium", 0.00, ""),
                new CustomizationStore.Option("Large", 4.00, ""),
                new CustomizationStore.Option("Family", 8.00, ""));
        group(
                options,
                new CustomizationStore.Group("Pizza toppings", false, "Add toppings", false),
                List.of(
                        "Margherita Pizza",
                        "Pepperoni Pizza",
                        "Vegetarian Pizza",
                        "BBQ Chicken Pizza"),
                new CustomizationStore.Option("Extra mozzarella", 1.50, ""),
                new CustomizationStore.Option("Mushroom topping", 1.00, ""),
                new CustomizationStore.Option("Black olives", 0.75, ""),
                new CustomizationStore.Option("Green peppers", 0.75, ""),
                new CustomizationStore.Option("Extra pepperoni", 2.00, ""));
        group(
                options,
                new CustomizationStore.Group("Salad additions", false, "Make it bigger", false),
                List.of("Fattoush", "Tabbouleh", "Caesar Salad", "Greek Salad"),
                new CustomizationStore.Option("Grilled chicken", 3.00, ""),
                new CustomizationStore.Option("Halloumi", 2.50, ""),
                new CustomizationStore.Option("Feta cheese", 1.50, ""),
                new CustomizationStore.Option("Extra dressing", 0.50, ""));
        group(
                options,
                new CustomizationStore.Group("Drink size", true, "Choose a size", true),
                List.of("Fresh Lemonade"),
                new CustomizationStore.Option("Regular", 0.00, ""),
                new CustomizationStore.Option("Large cup", 1.00, ""));
        group(
                options,
                new CustomizationStore.Group("Flavor", true, "Choose a flavor", true),
                List.of("Soft Drink"),
                new CustomizationStore.Option("Cola", 0.00, ""),
                new CustomizationStore.Option("Diet Cola", 0.00, ""),
                new CustomizationStore.Option("Lemon-Lime", 0.00, ""),
                new CustomizationStore.Option("Orange", 0.00, ""));
        group(
                options,
                new CustomizationStore.Group("Coffee sugar", true, "How sweet?", true),
                List.of("Turkish Coffee"),
                new CustomizationStore.Option("No sugar", 0.00, ""),
                new CustomizationStore.Option("Medium sweet", 0.00, ""),
                new CustomizationStore.Option("Sweet", 0.00, ""));
        group(
                options,
                new CustomizationStore.Group(
                        "Dessert extras", false, "Add something on top", false),
                List.of("Chocolate Cake", "Cheesecake", "Knafeh"),
                new CustomizationStore.Option("Ice cream scoop", 1.50, ""),
                new CustomizationStore.Option("Whipped cream", 0.50, ""),
                new CustomizationStore.Option("Chocolate sauce", 0.50, ""),
                new CustomizationStore.Option("Crushed pistachios", 1.00, ""));
    }

    /** Adds one product. Its cost is taken as 35% of the price, for the profit report. */
    private void product(String category, String name, double price, int stock, String about)
            throws SQLException {
        db.productData().addProduct(db.categoryData().categoryId(category), name, price, stock);
        db.execute(
                "UPDATE products SET description=?,cost_price=? WHERE name=?",
                about,
                Math.round(price * 35) / 100.0,
                name);
    }

    /** Creates an option group and offers it with the named products. */
    private void group(
            CustomizationStore store,
            CustomizationStore.Group group,
            List<String> products,
            CustomizationStore.Option... options) {
        Set<Integer> ids = new HashSet<>();
        for (Product p : db.productData().products(false))
            if (products.contains(p.name())) ids.add(p.id());
        store.save(null, group, List.of(options), ids);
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

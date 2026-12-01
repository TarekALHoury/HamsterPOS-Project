package edu.csc320.pos;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static edu.csc320.pos.Models.*;

/** SQLite data layer. Every user value is sent through a prepared statement. */
public class Database implements AutoCloseable {
    private Connection connection;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    public void initialize() {
        try {
            Files.createDirectories(Path.of("data"));
            connection = DriverManager.getConnection("jdbc:sqlite:data/restaurant-pos.db");
            try (Statement s = connection.createStatement()) {
                s.execute("PRAGMA foreign_keys=ON"); s.execute("PRAGMA journal_mode=WAL");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS users(id INTEGER PRIMARY KEY, name TEXT NOT NULL, role TEXT NOT NULL, pin_hash TEXT NOT NULL, salt TEXT NOT NULL, active INTEGER DEFAULT 1)");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS categories(id INTEGER PRIMARY KEY, name TEXT UNIQUE NOT NULL, active INTEGER DEFAULT 1)");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS products(id INTEGER PRIMARY KEY, category_id INTEGER REFERENCES categories(id), name TEXT NOT NULL, price REAL NOT NULL CHECK(price>=0), stock INTEGER DEFAULT 0, low_stock_at INTEGER DEFAULT 5, active INTEGER DEFAULT 1)");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS addons(id INTEGER PRIMARY KEY, group_name TEXT NOT NULL, name TEXT NOT NULL, price REAL DEFAULT 0, required INTEGER DEFAULT 0, active INTEGER DEFAULT 1)");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS product_addons(product_id INTEGER REFERENCES products(id), addon_id INTEGER REFERENCES addons(id), PRIMARY KEY(product_id,addon_id))");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS dining_tables(id INTEGER PRIMARY KEY, floor TEXT NOT NULL, name TEXT NOT NULL, seats INTEGER NOT NULL, occupied INTEGER DEFAULT 0, open_order_id INTEGER)");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS orders(id INTEGER PRIMARY KEY, user_id INTEGER REFERENCES users(id), table_id INTEGER REFERENCES dining_tables(id), created_at TEXT NOT NULL, completed_at TEXT, subtotal REAL DEFAULT 0, total REAL DEFAULT 0, amount_received REAL, status TEXT DEFAULT 'OPEN')");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS order_items(id INTEGER PRIMARY KEY, order_id INTEGER REFERENCES orders(id), product_id INTEGER REFERENCES products(id), product_name TEXT NOT NULL, quantity INTEGER NOT NULL, unit_price REAL NOT NULL, options TEXT DEFAULT '')");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS refunds(id INTEGER PRIMARY KEY, order_id INTEGER REFERENCES orders(id), amount REAL NOT NULL, created_at TEXT NOT NULL, reason TEXT)");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS inventory_movements(id INTEGER PRIMARY KEY, product_id INTEGER REFERENCES products(id), change_amount INTEGER NOT NULL, reason TEXT NOT NULL, created_at TEXT NOT NULL)");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS cash_closes(id INTEGER PRIMARY KEY, close_date TEXT UNIQUE NOT NULL, closed_at TEXT NOT NULL, user_id INTEGER, opening_cash REAL, sales REAL, refunds REAL, expected_cash REAL)");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS settings(key TEXT PRIMARY KEY, value TEXT NOT NULL)");
            }
            addColumnIfMissing("categories","display_order","INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing("products","description","TEXT NOT NULL DEFAULT ''");
            addColumnIfMissing("products","barcode","TEXT NOT NULL DEFAULT ''");
            addColumnIfMissing("products","cost_price","REAL NOT NULL DEFAULT 0");
            addColumnIfMissing("products","track_stock","INTEGER NOT NULL DEFAULT 1");
            addColumnIfMissing("products","image_path","TEXT NOT NULL DEFAULT ''");
            try(Statement s=connection.createStatement()){s.executeUpdate("UPDATE categories SET display_order=id WHERE display_order=0");}
            seedData();
        } catch (Exception e) { throw new IllegalStateException("Could not initialize the local database", e); }
    }

    private void addColumnIfMissing(String table,String column,String definition)throws SQLException{
        boolean found=false;try(Statement s=connection.createStatement();ResultSet r=s.executeQuery("PRAGMA table_info("+table+")")){while(r.next())if(r.getString("name").equals(column)){found=true;break;}}
        if(!found)try(Statement s=connection.createStatement()){s.executeUpdate("ALTER TABLE "+table+" ADD COLUMN "+column+" "+definition);}
    }

    private void seedData() throws Exception {
        if (count("users") == 0) createUser("Demo Cashier", "Cashier", "1234");
        if (count("categories") == 0) {
            String[] categories = {"Burgers", "Pizza", "Salads", "Drinks", "Desserts"};
            for (String name : categories) addCategory(name);
            addProduct(categoryId("Burgers"), "Classic Burger", 8.50, 30);
            addProduct(categoryId("Burgers"), "Cedar Chicken Burger", 9.25, 24);
            addProduct(categoryId("Pizza"), "Margherita Pizza", 10.00, 18);
            addProduct(categoryId("Pizza"), "Pepperoni Pizza", 12.50, 15);
            addProduct(categoryId("Salads"), "Fattoush", 6.50, 20);
            addProduct(categoryId("Salads"), "Caesar Salad", 7.75, 16);
            addProduct(categoryId("Drinks"), "Fresh Lemonade", 3.25, 40);
            addProduct(categoryId("Drinks"), "Sparkling Water", 2.00, 50);
            addProduct(categoryId("Desserts"), "Chocolate Cake", 5.50, 10);
            addProduct(categoryId("Desserts"), "Cheesecake", 5.75, 8);
        }
        if (count("addons") == 0) {
            int large = addAddOn("Size", "Large", 2.0, true);
            int regular = addAddOn("Size", "Regular", 0, true);
            int cheese = addAddOn("Extras", "Extra cheese", 1.0, false);
            int bacon = addAddOn("Extras", "Bacon", 1.5, false);
            for (Product p : products(false)) if (p.categoryId() == categoryId("Burgers") || p.categoryId() == categoryId("Pizza")) {
                assignAddOn(p.id(), regular); assignAddOn(p.id(), large); assignAddOn(p.id(), cheese);
                if (p.categoryId() == categoryId("Burgers")) assignAddOn(p.id(), bacon);
            }
        }
        int tableCount = count("dining_tables");
        if (tableCount < 16) {
            for (int i=tableCount+1;i<=16;i++) addTable(i<=10 ? "Main Floor" : "Terrace", "Table " + i, i%5==0 ? 6 : 4);
        }
        setDefault("currency", "USD"); setDefault("restaurant_name", "Hamster POS"); setDefault("opening_cash", "100.00");
        execute("UPDATE settings SET value='Hamster POS' WHERE key='restaurant_name' AND value='Cedar Table'");
        execute("UPDATE products SET name='Hamster Chicken Burger' WHERE name='Cedar Chicken Burger'");
    }

    private int count(String table) throws SQLException { try (Statement s=connection.createStatement(); ResultSet r=s.executeQuery("SELECT COUNT(*) FROM "+table)) { return r.next()?r.getInt(1):0; } }
    private int categoryId(String name) throws SQLException { try (PreparedStatement p=connection.prepareStatement("SELECT id FROM categories WHERE name=?")){p.setString(1,name);try(ResultSet r=p.executeQuery()){return r.next()?r.getInt(1):0;}} }
    private void setDefault(String key, String value) throws SQLException { try(PreparedStatement p=connection.prepareStatement("INSERT OR IGNORE INTO settings(key,value) VALUES(?,?)")){p.setString(1,key);p.setString(2,value);p.executeUpdate();} }

    public User authenticate(String pin) {
        try (PreparedStatement p=connection.prepareStatement("SELECT id,name,role,pin_hash,salt FROM users WHERE active=1")) {
            try(ResultSet r=p.executeQuery()){while(r.next()) if (hash(pin, Base64.getDecoder().decode(r.getString("salt"))).equals(r.getString("pin_hash"))) return new User(r.getInt("id"),r.getString("name"),r.getString("role"));}
            return null;
        } catch(Exception e){throw failure(e);}
    }
    public void createUser(String name,String role,String pin) {
        if(!pin.matches("\\d{4,8}")) throw new IllegalArgumentException("PIN must contain 4 to 8 digits.");
        try { byte[] salt=new byte[16];new SecureRandom().nextBytes(salt);try(PreparedStatement p=connection.prepareStatement("INSERT INTO users(name,role,pin_hash,salt) VALUES(?,?,?,?)")){p.setString(1,name);p.setString(2,role);p.setString(3,hash(pin,salt));p.setString(4,Base64.getEncoder().encodeToString(salt));p.executeUpdate();} } catch(Exception e){throw failure(e);}
    }
    private String hash(String pin, byte[] salt) throws Exception { PBEKeySpec spec=new PBEKeySpec(pin.toCharArray(),salt,65_536,256);return Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded()); }

    public List<Category> categories(boolean activeOnly){List<Category> out=new ArrayList<>();String sql="SELECT * FROM categories"+(activeOnly?" WHERE active=1":"")+" ORDER BY display_order,name";try(Statement s=connection.createStatement();ResultSet r=s.executeQuery(sql)){while(r.next())out.add(new Category(r.getInt("id"),r.getString("name"),r.getBoolean("active"),r.getInt("display_order")));return out;}catch(Exception e){throw failure(e);}}
    public void addCategory(String name){saveCategory(null,name,nextCategoryOrder());}
    public void renameCategory(int id,String name){Category current=categories(false).stream().filter(c->c.id()==id).findFirst().orElseThrow();saveCategory(id,name,current.displayOrder());}
    public void saveCategory(Integer id,String name,int order){if(name==null||name.isBlank())throw new IllegalArgumentException("Category name is required.");if(order<1)throw new IllegalArgumentException("Display order must be a positive integer.");try(PreparedStatement p=connection.prepareStatement("SELECT COUNT(*) FROM categories WHERE display_order=? AND (? IS NULL OR id<>?)")){p.setInt(1,order);if(id==null){p.setNull(2,Types.INTEGER);p.setNull(3,Types.INTEGER);}else{p.setInt(2,id);p.setInt(3,id);}try(ResultSet r=p.executeQuery()){if(r.next()&&r.getInt(1)>0)throw new IllegalArgumentException("Display order "+order+" is already used.");}if(id==null)execute("INSERT INTO categories(name,display_order) VALUES(?,?)",name.trim(),order);else execute("UPDATE categories SET name=?,display_order=? WHERE id=?",name.trim(),order,id);}catch(SQLException e){throw failure(e);}}
    public int nextCategoryOrder(){try(Statement s=connection.createStatement();ResultSet r=s.executeQuery("SELECT COALESCE(MAX(display_order),0)+1 FROM categories")){return r.next()?r.getInt(1):1;}catch(Exception e){throw failure(e);}}
    public void deleteCategory(int id){try(PreparedStatement check=connection.prepareStatement("SELECT COUNT(*) FROM products WHERE category_id=?")){check.setInt(1,id);try(ResultSet r=check.executeQuery()){if(r.next()&&r.getInt(1)>0)throw new IllegalStateException("This category contains products and cannot be deleted.");}execute("DELETE FROM categories WHERE id=?",id);}catch(SQLException e){throw failure(e);}}

    public List<Product> products(boolean activeOnly){List<Product> out=new ArrayList<>();String sql="SELECT * FROM products"+(activeOnly?" WHERE active=1":"")+" ORDER BY name";try(Statement s=connection.createStatement();ResultSet r=s.executeQuery(sql)){while(r.next())out.add(product(r));return out;}catch(Exception e){throw failure(e);}}
    public List<Product> productsByCategory(int categoryId,String search){List<Product> out=new ArrayList<>();try(PreparedStatement p=connection.prepareStatement("SELECT * FROM products WHERE active=1 AND (?=0 OR category_id=?) AND lower(name) LIKE ? ORDER BY name")){p.setInt(1,categoryId);p.setInt(2,categoryId);p.setString(3,"%"+search.toLowerCase()+"%");try(ResultSet r=p.executeQuery()){while(r.next())out.add(product(r));}return out;}catch(Exception e){throw failure(e);}}
    private Product product(ResultSet r)throws SQLException{return new Product(r.getInt("id"),r.getInt("category_id"),r.getString("name"),r.getDouble("price"),r.getInt("stock"),r.getInt("low_stock_at"),r.getBoolean("active"),r.getBoolean("track_stock"));}
    public void addProduct(int categoryId,String name,double price,int stock){execute("INSERT INTO products(category_id,name,price,stock) VALUES(?,?,?,?)",categoryId,name.trim(),price,stock);}
    public void updateProduct(Product p){execute("UPDATE products SET category_id=?,name=?,price=?,active=? WHERE id=?",p.categoryId(),p.name(),p.price(),p.active()?1:0,p.id());}
    public List<ProductDetails> productDetailsList(String search){List<ProductDetails> out=new ArrayList<>();try(PreparedStatement p=connection.prepareStatement("SELECT * FROM products WHERE lower(name) LIKE ? OR lower(barcode) LIKE ? ORDER BY name")){String q="%"+(search==null?"":search.toLowerCase())+"%";p.setString(1,q);p.setString(2,q);try(ResultSet r=p.executeQuery()){while(r.next())out.add(productDetails(r));}return out;}catch(Exception e){throw failure(e);}}
    public ProductDetails productDetails(int id){try(PreparedStatement p=connection.prepareStatement("SELECT * FROM products WHERE id=?")){p.setInt(1,id);try(ResultSet r=p.executeQuery()){return r.next()?productDetails(r):null;}}catch(Exception e){throw failure(e);}}
    private ProductDetails productDetails(ResultSet r)throws SQLException{return new ProductDetails(r.getInt("id"),r.getInt("category_id"),r.getString("name"),r.getString("description"),r.getString("barcode"),r.getDouble("price"),r.getDouble("cost_price"),r.getBoolean("track_stock"),r.getInt("stock"),r.getBoolean("active"),r.getString("image_path"));}
    public int saveProduct(ProductDetails d){if(d.name()==null||d.name().isBlank())throw new IllegalArgumentException("Product name is required.");if(d.price()<0||d.costPrice()<0)throw new IllegalArgumentException("Prices cannot be negative.");try{if(d.id()==0){try(PreparedStatement p=connection.prepareStatement("INSERT INTO products(category_id,name,description,barcode,price,cost_price,track_stock,stock,active,image_path) VALUES(?,?,?,?,?,?,?,?,?,?)",Statement.RETURN_GENERATED_KEYS)){setProductDetails(p,d,false);p.executeUpdate();try(ResultSet r=p.getGeneratedKeys()){return r.next()?r.getInt(1):0;}}}try(PreparedStatement p=connection.prepareStatement("UPDATE products SET category_id=?,name=?,description=?,barcode=?,price=?,cost_price=?,track_stock=?,stock=?,active=?,image_path=? WHERE id=?")){setProductDetails(p,d,true);p.executeUpdate();return d.id();}}catch(Exception e){throw failure(e);}}
    private void setProductDetails(PreparedStatement p,ProductDetails d,boolean includeId)throws SQLException{p.setInt(1,d.categoryId());p.setString(2,d.name().trim());p.setString(3,d.description()==null?"":d.description().trim());p.setString(4,d.barcode()==null?"":d.barcode().trim());p.setDouble(5,d.price());p.setDouble(6,d.costPrice());p.setInt(7,d.trackStock()?1:0);p.setInt(8,d.stock());p.setInt(9,d.active()?1:0);p.setString(10,d.imagePath()==null?"":d.imagePath());if(includeId)p.setInt(11,d.id());}

    public List<AddOn> addOnsForProduct(int productId){List<AddOn> out=new ArrayList<>();try(PreparedStatement p=connection.prepareStatement("SELECT a.* FROM addons a JOIN product_addons pa ON pa.addon_id=a.id WHERE pa.product_id=? AND a.active=1 ORDER BY group_name,name")){p.setInt(1,productId);try(ResultSet r=p.executeQuery()){while(r.next())out.add(new AddOn(r.getInt("id"),r.getString("group_name"),r.getString("name"),r.getDouble("price"),r.getBoolean("required")));}return out;}catch(Exception e){throw failure(e);}}
    public List<AddOn> allAddOns(){List<AddOn> out=new ArrayList<>();try(Statement s=connection.createStatement();ResultSet r=s.executeQuery("SELECT * FROM addons WHERE active=1 ORDER BY group_name,name")){while(r.next())out.add(new AddOn(r.getInt("id"),r.getString("group_name"),r.getString("name"),r.getDouble("price"),r.getBoolean("required")));return out;}catch(Exception e){throw failure(e);}}
    public int addAddOn(String group,String name,double price,boolean required){try(PreparedStatement p=connection.prepareStatement("INSERT INTO addons(group_name,name,price,required) VALUES(?,?,?,?)",Statement.RETURN_GENERATED_KEYS)){p.setString(1,group);p.setString(2,name);p.setDouble(3,price);p.setInt(4,required?1:0);p.executeUpdate();try(ResultSet r=p.getGeneratedKeys()){return r.next()?r.getInt(1):0;}}catch(Exception e){throw failure(e);}}
    public void assignAddOn(int productId,int addOnId){execute("INSERT OR IGNORE INTO product_addons(product_id,addon_id) VALUES(?,?)",productId,addOnId);}
    public List<String> addOnGroups(){List<String> out=new ArrayList<>();try(Statement s=connection.createStatement();ResultSet r=s.executeQuery("SELECT DISTINCT group_name FROM addons WHERE active=1 ORDER BY group_name")){while(r.next())out.add(r.getString(1));return out;}catch(Exception e){throw failure(e);}}
    public Set<String> assignedAddOnGroups(int productId){Set<String> out=new LinkedHashSet<>();try(PreparedStatement p=connection.prepareStatement("SELECT DISTINCT a.group_name FROM addons a JOIN product_addons pa ON pa.addon_id=a.id WHERE pa.product_id=?")){p.setInt(1,productId);try(ResultSet r=p.executeQuery()){while(r.next())out.add(r.getString(1));}return out;}catch(Exception e){throw failure(e);}}
    public void setProductAddOnGroups(int productId,Set<String> groups){try{connection.setAutoCommit(false);execute("DELETE FROM product_addons WHERE product_id=?",productId);try(PreparedStatement p=connection.prepareStatement("INSERT INTO product_addons(product_id,addon_id) SELECT ?,id FROM addons WHERE group_name=? AND active=1")){for(String group:groups){p.setInt(1,productId);p.setString(2,group);p.addBatch();}p.executeBatch();}connection.commit();}catch(Exception e){rollback();throw failure(e);}finally{autoCommit();}}

    public List<DiningTable> tables(String floor){List<DiningTable> out=new ArrayList<>();try(PreparedStatement p=connection.prepareStatement("SELECT * FROM dining_tables WHERE (?='' OR floor=?) ORDER BY id")){p.setString(1,floor);p.setString(2,floor);try(ResultSet r=p.executeQuery()){while(r.next()){Integer order=(Integer)r.getObject("open_order_id");out.add(new DiningTable(r.getInt("id"),r.getString("floor"),r.getString("name"),r.getInt("seats"),r.getBoolean("occupied"),order));}}return out;}catch(Exception e){throw failure(e);}}
    public List<String> floors(){List<String> out=new ArrayList<>();try(Statement s=connection.createStatement();ResultSet r=s.executeQuery("SELECT DISTINCT floor FROM dining_tables ORDER BY floor")){while(r.next())out.add(r.getString(1));return out;}catch(Exception e){throw failure(e);}}
    public void addTable(String floor,String name,int seats){execute("INSERT INTO dining_tables(floor,name,seats) VALUES(?,?,?)",floor,name,seats);}

    public int saveOpenOrder(User user,DiningTable table,List<CartItem> cart,Integer orderId){
        if(cart.isEmpty())throw new IllegalStateException("The order is empty.");
        try{connection.setAutoCommit(false);int id=orderId==null?insertOrder(user,table):orderId;execute("DELETE FROM order_items WHERE order_id=?",id);insertLines(id,cart);execute("UPDATE orders SET subtotal=?,total=? WHERE id=?",total(cart),total(cart),id);if(table!=null)execute("UPDATE dining_tables SET occupied=1,open_order_id=? WHERE id=?",id,table.id());connection.commit();return id;}catch(Exception e){rollback();throw failure(e);}finally{autoCommit();}
    }
    private int insertOrder(User user,DiningTable table)throws SQLException{try(PreparedStatement p=connection.prepareStatement("INSERT INTO orders(user_id,table_id,created_at) VALUES(?,?,?)",Statement.RETURN_GENERATED_KEYS)){p.setInt(1,user.id());if(table==null)p.setNull(2,Types.INTEGER);else p.setInt(2,table.id());p.setString(3,now());p.executeUpdate();try(ResultSet r=p.getGeneratedKeys()){if(r.next())return r.getInt(1);}throw new SQLException("No order id");}}
    private void insertLines(int id,List<CartItem> cart)throws SQLException{try(PreparedStatement p=connection.prepareStatement("INSERT INTO order_items(order_id,product_id,product_name,quantity,unit_price,options) VALUES(?,?,?,?,?,?)")){for(CartItem i:cart){p.setInt(1,id);p.setInt(2,i.product().id());p.setString(3,i.product().name());p.setInt(4,i.quantity());p.setDouble(5,i.unitPrice());p.setString(6,i.optionText());p.addBatch();}p.executeBatch();}}
    public List<CartItem> loadCart(int orderId){List<CartItem> out=new ArrayList<>();Map<String,AddOn> known=new HashMap<>();for(AddOn a:allAddOns())known.put(a.name(),a);try(PreparedStatement p=connection.prepareStatement("SELECT oi.*,p.category_id,p.price,p.stock,p.low_stock_at,p.active,p.track_stock FROM order_items oi JOIN products p ON p.id=oi.product_id WHERE order_id=?")){p.setInt(1,orderId);try(ResultSet r=p.executeQuery()){while(r.next()){Product product=new Product(r.getInt("product_id"),r.getInt("category_id"),r.getString("product_name"),r.getDouble("price"),r.getInt("stock"),r.getInt("low_stock_at"),r.getBoolean("active"),r.getBoolean("track_stock"));List<AddOn> selected=new ArrayList<>();String optionText=r.getString("options");if(optionText!=null&&!optionText.isBlank())for(String name:optionText.split(", ")){AddOn a=known.get(name);if(a!=null)selected.add(a);}out.add(new CartItem(product,r.getInt("quantity"),selected,r.getDouble("unit_price")));}}return out;}catch(Exception e){throw failure(e);}}
    public void cancelOpenOrder(int orderId,int tableId){try{connection.setAutoCommit(false);execute("DELETE FROM order_items WHERE order_id=?",orderId);execute("DELETE FROM orders WHERE id=? AND status='OPEN'",orderId);execute("UPDATE dining_tables SET occupied=0,open_order_id=NULL WHERE id=?",tableId);connection.commit();}catch(Exception e){rollback();throw failure(e);}finally{autoCommit();}}
    public int completeSale(User user,DiningTable table,List<CartItem> cart,Integer orderId,double received){
        double total=total(cart);if(received+0.0001<total)throw new IllegalArgumentException("Amount received is less than the total.");
        try{connection.setAutoCommit(false);int id=orderId==null?insertOrder(user,table):orderId;if(orderId!=null)execute("DELETE FROM order_items WHERE order_id=?",id);insertLines(id,cart);execute("UPDATE orders SET subtotal=?,total=?,amount_received=?,completed_at=?,status='COMPLETED' WHERE id=?",total,total,received,now(),id);for(CartItem i:cart)if(i.product().trackStock()){execute("UPDATE products SET stock=stock-? WHERE id=?",i.quantity(),i.product().id());execute("INSERT INTO inventory_movements(product_id,change_amount,reason,created_at) VALUES(?,?,?,?)",i.product().id(),-i.quantity(),"Sale #"+id,now());}if(table!=null)execute("UPDATE dining_tables SET occupied=0,open_order_id=NULL WHERE id=?",table.id());connection.commit();return id;}catch(Exception e){rollback();throw failure(e);}finally{autoCommit();}
    }
    private double total(List<CartItem> c){return c.stream().mapToDouble(CartItem::total).sum();}

    public List<SaleSummary> sales(String search){List<SaleSummary> out=new ArrayList<>();String q="%"+search.toLowerCase()+"%";try(PreparedStatement p=connection.prepareStatement("SELECT o.id,o.completed_at,u.name cashier,COALESCE(t.name,'Fast Sale') table_name,o.total,o.status FROM orders o JOIN users u ON u.id=o.user_id LEFT JOIN dining_tables t ON t.id=o.table_id WHERE o.status<>'OPEN' AND (CAST(o.id AS TEXT) LIKE ? OR lower(COALESCE(t.name,'')) LIKE ?) ORDER BY o.id DESC")){p.setString(1,q);p.setString(2,q);try(ResultSet r=p.executeQuery()){while(r.next())out.add(new SaleSummary(r.getInt(1),LocalDateTime.parse(r.getString(2),TIME),r.getString(3),r.getString(4),r.getDouble(5),r.getString(6)));}return out;}catch(Exception e){throw failure(e);}}
    public List<SaleLine> saleLines(int orderId){List<SaleLine> out=new ArrayList<>();try(PreparedStatement p=connection.prepareStatement("SELECT product_name,quantity,unit_price,options FROM order_items WHERE order_id=?")){p.setInt(1,orderId);try(ResultSet r=p.executeQuery()){while(r.next())out.add(new SaleLine(r.getString(1),r.getInt(2),r.getDouble(3),r.getString(4)));}return out;}catch(Exception e){throw failure(e);}}
    public void refund(int orderId,String reason){try{connection.setAutoCommit(false);double amount;try(PreparedStatement p=connection.prepareStatement("SELECT total,status FROM orders WHERE id=?")){p.setInt(1,orderId);try(ResultSet r=p.executeQuery()){if(!r.next()||!r.getString("status").equals("COMPLETED"))throw new IllegalStateException("Only completed sales can be refunded.");amount=r.getDouble("total");}}execute("INSERT INTO refunds(order_id,amount,created_at,reason) VALUES(?,?,?,?)",orderId,amount,now(),reason);execute("UPDATE orders SET status='REFUNDED' WHERE id=?",orderId);connection.commit();}catch(Exception e){rollback();throw failure(e);}finally{autoCommit();}}
    public void voidSale(int orderId){execute("UPDATE orders SET status='VOIDED' WHERE id=? AND status='COMPLETED'",orderId);}

    public void adjustStock(int productId,int change,String reason){try{connection.setAutoCommit(false);execute("UPDATE products SET stock=MAX(0,stock+?) WHERE id=?",change,productId);execute("INSERT INTO inventory_movements(product_id,change_amount,reason,created_at) VALUES(?,?,?,?)",productId,change,reason,now());connection.commit();}catch(Exception e){rollback();throw failure(e);}finally{autoCommit();}}
    public List<StockMovement> movements(){List<StockMovement> out=new ArrayList<>();try(Statement s=connection.createStatement();ResultSet r=s.executeQuery("SELECT m.created_at,p.name,m.change_amount,m.reason FROM inventory_movements m JOIN products p ON p.id=m.product_id ORDER BY m.id DESC LIMIT 100")){while(r.next())out.add(new StockMovement(LocalDateTime.parse(r.getString(1),TIME),r.getString(2),r.getInt(3),r.getString(4)));return out;}catch(Exception e){throw failure(e);}}
    public List<ProductSales> productSales(){List<ProductSales> out=new ArrayList<>();try(Statement s=connection.createStatement();ResultSet r=s.executeQuery("SELECT oi.product_name,SUM(oi.quantity),SUM(oi.quantity*oi.unit_price) FROM order_items oi JOIN orders o ON o.id=oi.order_id WHERE o.status='COMPLETED' GROUP BY oi.product_name ORDER BY 3 DESC")){while(r.next())out.add(new ProductSales(r.getString(1),r.getInt(2),r.getDouble(3)));return out;}catch(Exception e){throw failure(e);}}
    public double completedSalesToday(){return scalar("SELECT COALESCE(SUM(total),0) FROM orders WHERE status='COMPLETED' AND date(completed_at)=date('now','localtime')");}
    public double refundsToday(){return scalar("SELECT COALESCE(SUM(amount),0) FROM refunds WHERE date(created_at)=date('now','localtime')");}
    private double scalar(String sql){try(Statement s=connection.createStatement();ResultSet r=s.executeQuery(sql)){return r.next()?r.getDouble(1):0;}catch(Exception e){throw failure(e);}}
    public boolean closeCash(User user,double opening){String date=LocalDate.now().toString();double sales=completedSalesToday(),refunds=refundsToday();try{execute("INSERT INTO cash_closes(close_date,closed_at,user_id,opening_cash,sales,refunds,expected_cash) VALUES(?,?,?,?,?,?,?)",date,now(),user.id(),opening,sales,refunds,opening+sales-refunds);return true;}catch(RuntimeException e){if(e.getCause() instanceof SQLException sql&&sql.getMessage().contains("UNIQUE"))return false;throw e;}}
    public String setting(String key){try(PreparedStatement p=connection.prepareStatement("SELECT value FROM settings WHERE key=?")){p.setString(1,key);try(ResultSet r=p.executeQuery()){return r.next()?r.getString(1):"";}}catch(Exception e){throw failure(e);}}
    public void saveSetting(String key,String value){execute("INSERT INTO settings(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value",key,value);}

    private void execute(String sql,Object... values){try(PreparedStatement p=connection.prepareStatement(sql)){for(int i=0;i<values.length;i++)p.setObject(i+1,values[i]);p.executeUpdate();}catch(Exception e){throw failure(e);}}
    private String now(){return LocalDateTime.now().withNano(0).format(TIME);}
    private RuntimeException failure(Exception e){return e instanceof RuntimeException r?r:new IllegalStateException("Database operation failed: "+e.getMessage(),e);}
    private void rollback(){try{connection.rollback();}catch(SQLException ignored){}}
    private void autoCommit(){try{connection.setAutoCommit(true);}catch(SQLException ignored){}}
    @Override public void close(){try{if(connection!=null)connection.close();}catch(SQLException ignored){}}
}

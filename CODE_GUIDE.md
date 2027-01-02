# Hamster POS: Code Guide

Which file to open for each feature, and how the parts connect.
Every file, class and method also has a short comment explaining what it does.

## Folders

All code is in `src/main/java/edu/csc320/pos/`.

| Folder | What is in it |
|---|---|
| `Main.java` | Starts the program |
| `Launcher.java` | Press Run on this file to start the app from the editor |
| `common/` | Used by every screen: app state, data records, header, popups, side menu |
| `database/` | Everything that reads or writes the SQLite database, one file per topic |
| `login/` | PIN sign-in |
| `sales/` | Tables, the sales screen, product options, payment |
| `history/` | Order history: corrections, refunds, voids |
| `register/` | Close cash and the report per user |
| `stock/` | Categories, products, add-ons, inventory |
| `reports/` | Dashboard, sales profit, transactions, current stock |
| `maintenance/` | Business settings, users, roles, floor plan, cancel reasons, user reports |

Looks (colors, sizes, spacing) are in `src/main/resources/css/`:

| File | Styles |
|---|---|
| `common.css` | Shared: header, sidebar, buttons, popups, tables, inputs |
| `login.css` | Sign-in screen |
| `sales.css` | Sales, tables, payment, discount and customer popups |
| `register.css` | Close Cash |
| `history.css` | Order history and receipts |
| `stock.css` | Inventory, add-on groups, current stock |
| `reports.css` | Reports, dashboard, transactions, sales profit |
| `maintenance.css` | Products, categories, floor plan, settings |
| `dark.css` | Dark theme, loaded last |

The load order is set in `ScreenUtil.stylesheets`.

## How the files are named

- `...Page.java` is a screen: buttons, tables, forms.
- `...Data.java` and `...Store.java` hold the SQL for that screen or topic.
- `...Dialog.java` is a popup.

A page never needs to know how the data is saved. It calls a Data or Store class, for example:

```java
app.db().productData().products(true)
```

`app` is `AppState`, `db()` is the database, `productData()` is the product part of it.

## The two files to understand first

- **`common/AppState.java`** is the app's memory while it runs: who is signed in, the current table, the cart, the customer and the discount. It also switches screens (`showLogin`, `showTables`, `showSales`, `showCheckout`).
- **`database/Database.java`** opens `data/restaurant-pos.db` and creates most tables. Each `...Data` class is reached through it.

## How a sale goes through the code

1. `Main.start` opens the database and shows `LoginPage`.
2. `LoginPage.login` checks the PIN with `UserData.authenticate`, then shows the tables.
3. `TablesPage`: clicking a table calls `AppState.startOrder(table)`, which loads its open order into the cart. Fast sale calls `startOrder(null)`.
4. `SalesPage`: adding a product changes the cart. A product with options opens `ProductOptionsPage`.
5. `AppState.persistCurrentTableOrder` saves a table's order through `OrderData.saveOpenOrder`.
6. **SEND** runs `SalesPage.saveOrder`, which calls `OrderData.markSent`. This is what turns the table red.
7. **Pay** opens `CheckoutPage`, which calls `CheckoutData.completeSale`.
8. The finished sale then appears in order history and in the reports.

A fast sale has no table. It can be put on hold (`AppState.holdSale`) and brought back (`AppState.retrieveSale`).

## To change X, open Y

| To change... | Open |
|---|---|
| Sign-in screen or PIN rules | `login/LoginPage.java`, `database/UserData.java` |
| Table cards and floors on the sales side | `sales/TablesPage.java`, `sales/FloorLayout.java` |
| Product grid, cart, SEND, hold and retrieve | `sales/SalesPage.java` |
| Options and add-ons popup | `sales/ProductOptionsPage.java`, `sales/CustomizationOptionCard.java` |
| Payment and receipt | `sales/CheckoutPage.java`, `database/CheckoutData.java` |
| Customer popup | `sales/CustomerDialog.java`, `database/CustomerData.java` |
| Change and refund currencies (USD/LBP) | `common/CashPayout.java`, `common/PayoutFields.java`, `database/PayoutData.java` |
| Discount popup | `sales/DiscountDialog.java` |
| Totals and discount math on screen | `common/AppState.java`, `common/Models.java` |
| Edit, refund or void an old sale | `history/EditSalesPage.java`, `history/OrderReversalStore.java` |
| Close cash | `register/CloseCashPage.java`, `register/RegisterStore.java` |
| Products | `stock/ProductsPage.java`, `database/ProductData.java` |
| Categories | `stock/CategoriesPage.java`, `database/CategoryData.java` |
| Add-on and option groups | `stock/AddOnsPage.java`, `stock/CustomizationStore.java` |
| Purchases, returns, transfers | `stock/InventoryPage.java`, `stock/InventoryStore.java` |
| A report | the matching `...Page.java` and `...Store.java` in `reports/` |
| Users, roles, reasons, user reports | `maintenance/MaintenancePage.java`, `maintenance/MaintenanceStore.java` |
| Moving tables on the floor plan | `maintenance/FloorPlanPage.java` |
| Business name, currencies, theme | `maintenance/SettingsPage.java`, `database/SettingsData.java` |
| Side menu and what each role sees | `common/AppSidebar.java`, `database/UserData.java` |
| Error and confirm popups | `common/ScreenUtil.java` |
| Sample data for a new database | `database/SeedData.java` |

## Main database tables

| Table | Holds |
|---|---|
| `users` | Names, roles, hashed PINs |
| `categories`, `products` | The menu and its stock |
| `dining_tables` | Tables and their position on the floor |
| `orders`, `order_items` | Every order and its lines |
| `sale_payments` | How each sale was paid |
| `order_reversals` | Refunds and voids |
| `ticket_revisions`, `ticket_revision_lines` | Corrections of paid tickets |
| `current_order_items` (view) | Each order's lines after any correction. Reports read this |
| `cash_payouts` | USD and LBP actually handed out as change or refund |
| `customers` | Saved customers |
| `inventory_movements` | Each stock change |
| `settings` | Business settings |

## Running

```bash
mvn javafx:run    # start the app
```

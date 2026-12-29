# Hamster POS — Complete Project Summary

## 1. What the application is

Hamster POS is a desktop restaurant point-of-sale system built for a CSC320 university project. It models the daily work of a restaurant cashier and manager in one JavaFX application.

The application is designed for restaurants that need to manage tables, take customer orders, sell products, apply discounts, accept payments, track stock, manage products and add-ons, review historical orders, close cash registers, and inspect reports.

The system is intended for:

- Cashiers who log in with a PIN, open tables, create orders, apply discounts, assign customers, accept cash or card payments, and complete sales.
- Managers or administrators who maintain products, categories, add-ons, inventory, currency settings, users, reports, refunds, voids, and register closing.
- A restaurant owner or instructor who needs a small local demonstration system with persistent SQLite data and a readable JavaFX codebase.

The project uses local SQLite storage, so it can run without a network connection or external restaurant service. It supports USD and LBP display/payment configuration and keeps payment exchange rates with each payment record.

## 2. Main technology stack

- Java 25 source target, configured through Maven.
- JavaFX 23.0.1 for windows, scenes, controls, charts, dialogs, animations and layouts.
- SQLite through the Xerial SQLite JDBC driver.
- Maven for building, running and testing.
- JavaFX CSS for the shared purple Hamster theme, light mode, dark mode, rounded cards, controls, tables and scrollbars.
- Java records and simple Java classes for application models.

Run the application with:

```text
mvn -q javafx:run
```

Run the automated test suite with:

```text
mvn -q test
```

## 3. Application flow

`Main` creates the SQLite database and shared application state, then opens the PIN login page. After authentication, the user works inside the same primary JavaFX `Stage`. Navigation replaces the content of the existing scene root, preserving the window size, maximized state and fullscreen state.

The typical restaurant workflow is:

1. The cashier enters a PIN.
2. The cashier selects a floor and table, or starts a fast sale.
3. Products are searched and added to the receipt.
4. Product options and add-ons are selected when required.
5. Discounts and customers can be assigned.
6. The cashier opens the payment popup and selects Cash or Card.
7. The sale is completed and stored in SQLite.
8. Stock is reduced for tracked products and tables are released after payment.
9. Managers can review order history, refunds, voids, register totals and reports.

## 4. Java source files and responsibilities

### Application shell and shared state

| File | Responsibility |
|---|---|
| `Main.java` | JavaFX application entry point. Opens the database, creates `AppState`, shows Login, and closes the clock/database on application shutdown. |
| `AppState.java` | Shared application state. Holds the current user, table, order, cart, customer, discounts, currency settings and dark-mode state. Handles navigation on the existing Stage, the shared clock, order totals and active scene replacement. |
| `Models.java` | Shared records and data objects: users, categories, products, product details, tables, add-ons, customers, sale summaries, sale lines, product sales, stock movements, currency settings, order state and mutable cart items. |
| `ScreenUtil.java` | Shared JavaFX helpers for headers, cards, headings, primary buttons, menus, confirmations, error/info dialogs, numeric validation, subtle hover animation, table clipping and common styling hooks. |
| `AppSidebar.java` | Reusable slide-out navigation drawer used by authenticated screens. It contains Register, Administration and System navigation entries, active-page styling, overlay behavior and logout handling. |
| `SectionNavigation.java` | Reusable page-level navigation bar for management sections such as Categories, Products, Add-ons and Inventory. |

### Authentication and navigation pages

| File | Responsibility |
|---|---|
| `LoginPage.java` | PIN login screen with keypad, masked PIN dots, keyboard input, delete, confirm behavior and authentication error feedback. |
| `TablesPage.java` | Floor and table management screen. Shows floors, available/occupied tables, Fast Sales and table opening behavior. Table cards use hover/click interaction and preserve the current order state. |
| `SalesPage.java` | Main sales screen. Displays categories, searchable product cards, out-of-stock styling, cart/receipt lines, quantities, add-ons, discounts, customer assignment, totals, Clear, Discount, Assign, Send/Save Order, Floor and Pay actions. |
| `ProductOptionsPage.java` | Product customization screen for required and optional add-on groups, single-choice and multiple-choice options, and adding the configured product to the cart. |
| `CheckoutPage.java` | Shared payment popup. Supports Cash and Card, USD/LBP currency modes, numeric keypad, quick cash amounts, received amount, automatic change calculation, payment validation and sale completion. |

### Product, category and add-on management

| File | Responsibility |
|---|---|
| `ProductsPage.java` | Product list and product form. Supports search, product details, category, description, barcode, selling/cost price, stock tracking, active status, option-group assignment, image selection/removal, new products and editing existing products. |
| `CategoriesPage.java` | Category management, including category listing, search and category creation/editing/deactivation behavior. |
| `AddOnsPage.java` | Add-on and customization-group management. Uses the modern option-card layout, price modifiers, descriptions, group rules and product assignment support. |
| `CustomizationOptionCard.java` | Reusable visual card for one customization option, including labels, name, price modifier, description and delete action. |
| `CustomizationStore.java` | SQLite operations for customization groups, option descriptions, group rules and add-on metadata. |
| `CustomerDialog.java` | In-app customer selection and creation dialog used during sales. |
| `DiscountDialog.java` | Discount popup for item or entire-order discounts, percentage or fixed amount, keypad entry, clear/cancel/apply actions and validation. |

### Inventory and stock

| File | Responsibility |
|---|---|
| `InventoryPage.java` | Inventory ticket screen. Handles purchase, return and transfer tickets, product selection, quantities, prices, suppliers, locations, ticket totals, settlement and inventory history. |
| `InventoryStore.java` | SQLite storage for stock locations, suppliers, inventory tickets, ticket lines, inventory payments and inventory settlements. It updates stock and distinguishes stock-payment direction. |
| `StockPage.java` | Stock management and stock movement view. Shows current inventory, low-stock state and product movement history. |

### Reports, history and cash management

| File | Responsibility |
|---|---|
| `ReportsPage.java` | Reports navigation container. Provides Dashboard, Sales by Product, Transactions, Refund Summary and Current Stock report sections. |
| `DashboardPage.java` | Daily Dashboard. Reads SQLite transactions and displays Total Sales, Total Orders, Total Customers, Top Selling Products, Sales by Hour, Order Status, Order Breakdown, Sales by Service and recent transactions. Recent transactions open the shared receipt popup. |
| `ProductSalesReportPage.java` | Product-level sales report and product sales totals. |
| `ReportDateFilter.java` | Shared date-filter representation/helper for report date ranges. |
| `TransactionsPage.java` | Transaction reporting page for browsing sales transactions and related records. |
| `TransactionsStore.java` | Data access for transaction report queries and transaction summaries. |
| `EditSalesPage.java` | Order History page. Supports responsive order-card grid and TableView modes, search, date filters, receipt icons, order details, refunds, voids, reprint and shared receipt popup behavior. It is also reused by User Wise Details. |
| `UserWiseDetailsPage.java` | Close Cash user/register detail view. Filters tickets by register and user and reuses the Order History TableView, receipt popup, refund and void actions. |
| `CloseCashPage.java` | Register closing and cash report screen. Displays register details, payment summaries, sales/refunds, stock payments, category/product totals, user-wise details, previous register search, print and close-register operations. |
| `RegisterStore.java` | Register session persistence and calculations. Stores register opening/closing, cash/card totals, refunds, stock payment movements, line voids, transaction counts and expected cash. |
| `OrderReversalStore.java` | Stores and applies reversal information for refunded or voided sales, including register impact, payment split and stock restocking state. |
| `SettingsPage.java` | Application settings, including currency enablement, USD/LBP exchange rate, opening cash and other restaurant configuration values. |

## 5. Database and persistence

The database is created at `data/restaurant-pos.db`. `Database.java` enables SQLite foreign keys and WAL mode, creates the base tables, adds missing columns during upgrades, seeds demonstration data and initializes inventory, customization and register stores.

The main database tables are:

- `users`: user name, role, salted PIN hash and active state.
- `categories`: product categories, active state and display order.
- `products`: product name, category, price, cost, barcode, description, stock, low-stock threshold, stock tracking, active state and image path.
- `addons`: add-on group, name, price, required flag and active state.
- `product_addons`: many-to-many relationship between products and add-ons.
- `customization_groups`: single-choice/multiple-choice, description and required rules.
- `option_descriptions`: descriptions for individual add-ons.
- `dining_tables`: floor, table name, seats, occupied state and open order reference.
- `orders`: cashier, table, creation/completion timestamps, subtotal, discounts, total, payment method, received amount, payment amount, change, status, customer and register.
- `order_items`: product snapshot, quantity, unit price, add-on text and item discount.
- `sale_payments`: individual Cash/Card payment rows, currency, amount, base USD amount and exchange rate.
- `refunds`: refunded order, amount, timestamp, reason, register and user.
- `order_reversals`: reversal type and register/payment/stock impact for safe refunds or voids.
- `ticket_revisions`: audit record for paid-ticket corrections.
- `ticket_revision_lines`: corrected line snapshots for ticket revisions.
- `customers`: customer name, phone and active state.
- `inventory_movements`: stock increases/decreases with product, reason and timestamp.
- `stock_locations`: inventory locations.
- `location_stock`: quantity of each product at each location.
- `suppliers`: supplier records.
- `inventory_tickets`: purchase, return or transfer ticket header.
- `inventory_ticket_lines`: products and quantities belonging to an inventory ticket.
- `inventory_payments`: payments associated with inventory tickets.
- `inventory_settlements`: stock payment direction, register relationship, cash effect and total.
- `register_sessions`: register number, opening/closing times, opening balances, sales, cash, card, refunds, stock amounts and transaction counts.
- `ticket_line_voids`: line-level void audit entries.
- `cash_closes`: legacy/register close summaries retained by the application.
- `settings`: key/value application configuration, including currencies, exchange rate, restaurant name and opening cash.

Payments are recorded as individual rows so mixed Cash/Card and USD/LBP payments can be calculated correctly. Stock payments are connected to inventory tickets and are kept separate from sales payments and sales reports.

## 6. User interface design

The application uses a dark charcoal header, purple Hamster branding, light surfaces, rounded cards, lavender selected states and responsive layouts. `style.css` contains the shared light theme. `dark.css` overrides surfaces, text, borders and chart/table colors for dark mode.

Shared visual behavior includes:

- Reusable header and hamburger navigation.
- Animated slide-out sidebar.
- Purple focus borders for text fields, text areas and combo boxes.
- Purple dropdown selection and hover styling.
- Rounded TableViews with clipped content and subtle row separators.
- Thin rounded purple scrollbars.
- Shared modal overlays and in-app confirmation dialogs.
- Purple product cards, disabled/faded out-of-stock cards and responsive order cards.
- Purple circular keypads for PIN, discount and payment entry.

## 7. Safety and business rules implemented

- PIN values are masked and validated against stored salted hashes.
- Cash payments cannot complete below the amount due.
- Card payments default to the full amount due and cannot create cash change.
- Currency conversion uses the configured exchange rate and stores the historical rate on each payment.
- Stock decreases only for products with stock tracking enabled.
- Out-of-stock products remain visible but cannot be added to the cart.
- Refund and void actions require confirmation and preserve audit information.
- Paid ticket corrections are stored as revisions. The original payment and closed-register totals remain unchanged. A correction that changes the paid total is rejected and must be handled through refund/new-sale flow.
- Navigation reuses the existing Stage, preserving maximized/fullscreen/windowed state.
- Database operations use prepared statements for user values and transactions for multi-step updates.

## 8. Verification status

The project test suite passes with `mvn -q test`. Manual checks cover payment persistence, inventory persistence, order history filters and views, receipt popup actions, User Wise Details actions, ticket corrections and responsive layouts.

The latest Dashboard implementation compiles and is connected to SQLite. For a complete visual review, create transactions dated today and inspect the Dashboard in both light and dark modes at windowed and fullscreen sizes.


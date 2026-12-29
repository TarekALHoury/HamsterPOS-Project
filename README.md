# Hamster POS

Hamster POS is a point-of-sale desktop app for restaurants, built as a CSC320 university project. It covers a restaurant's daily work in one place: taking orders, getting paid, keeping track of stock and seeing how the business is doing.

## What it is built for

It is made for the people who run a restaurant:

- **Cashiers** open tables, take orders, send them and collect payment.
- **Admins** manage the menu, the stock, the floor plan and the users, and read the reports.

Everyone signs in with a PIN, and each role only sees the screens it is allowed to open.

## What it does

**Selling**
- Table service with floors, where a table turns red once its order is sent
- Fast sales without a table, which can be put on hold and retrieved later
- Product options and add-ons, discounts and saved customers
- Payment by cash or card, in US dollars or Lebanese pounds

**After the sale**
- Order history with corrections, refunds and voids
- Closing the cash register and a summary per user

**Stock**
- Categories, products and option groups
- Purchases, returns and transfers between stock locations

**Reports**
- A dashboard, profit per product, all transactions and current stock

**Setup**
- Business settings, users and roles, cancel reasons
- A floor plan where tables are arranged by dragging them

## How it is built

Java with JavaFX for the screens, SQLite for the data and Maven to build it. All data is stored locally on the computer, so the app works without an internet connection.

To find your way around the code, see [CODE_GUIDE.md](CODE_GUIDE.md).

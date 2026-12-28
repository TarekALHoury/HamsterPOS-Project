# Hamster POS — New Chat Handoff

## Project

- JavaFX 23 + Maven + SQLite application.
- Repository: `HamsterPOS Project`
- Main package: `edu.csc320.pos`
- Run with: `mvn -q javafx:run`
- Test with: `mvn -q test`
- Current pushed branch: `modernize/java-20261228093109`
- Latest commit: `ccb3cf2`

## Current state

The application includes:

- PIN login and shared Hamster header/sidebar.
- Tables, Sales, Products, Categories, Add-ons, Inventory, Reports and Close Cash pages.
- Purple themed shared CSS, rounded controls, modern scrollbars and table styling.
- Responsive Order History grid/table views.
- Shared Receipt and Order Details popups for Order History and Close Cash User Wise Details.
- Receipt preview, Reprint via JavaFX printer dialog, refund and void confirmations.
- Safe paid-ticket correction revisions that preserve original payments and closed register totals. Corrections must keep the same paid total; price changes require refund/new sale.
- Cash/Card payments, USD/LBP support, stock payments and register summaries.
- Product out-of-stock appearance and interaction handling.

## Latest feature

Reports now uses a Dashboard page (`DashboardPage.java`) for the first report section. It includes:

- Total Sales, Total Orders and Total Customers cards.
- Top Selling Products by quantity.
- Sales by Hour line chart using completed transaction timestamps.
- Order Status donut chart for Completed, Held, Table Opened, Voided and Refunded.
- Payment breakdown for active Cash/Card activity.
- Sales by Service for table and fast sales.
- Recent transactions opening the shared receipt popup.
- Responsive layout and light/dark CSS styling.

The other Reports sections remain available.

## Important verification note

`mvn -q test` passes. The current local database may have no transactions for today, so Dashboard charts can appear empty until today’s sales are created. The Dashboard should still be visually checked in the running app at windowed and fullscreen sizes.

## Recommended prompt for a new chat

> Continue work on the existing Hamster POS JavaFX project at `/Users/tarek/Desktop/CODING/HamsterPOS Project`. Read `PROJECT_HANDOFF.md` first. Inspect the current source before changing anything. Preserve the existing purple theme, SQLite data, shared components and navigation. Run `mvn -q test` after changes and run the app with `mvn -q javafx:run` when requested.


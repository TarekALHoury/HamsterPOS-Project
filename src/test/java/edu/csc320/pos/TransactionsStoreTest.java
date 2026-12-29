package edu.csc320.pos;

import static org.junit.jupiter.api.Assertions.*;

import edu.csc320.pos.common.ReportDateFilter;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.reports.TransactionsStore;

import org.junit.jupiter.api.Test;

import java.sql.DriverManager;
import java.time.LocalDate;

class TransactionsStoreTest {
    @Test
    void receiptItemsUseTicketIdAndLatestCorrection() throws Exception {
        try (var db = DriverManager.getConnection("jdbc:sqlite::memory:");
                var s = db.createStatement()) {
            s.execute(
                    "CREATE TABLE"
                        + " order_items(order_id,product_id,product_name,quantity,unit_price,discount,options,option_prices,unit_cost)");
            s.execute("CREATE TABLE ticket_revisions(id,order_id)");
            s.execute(
                    "CREATE TABLE ticket_revision_lines(revision_id,product_id,product_name,"
                            + "quantity,unit_price,discount,options,option_prices,unit_cost)");
            s.execute(Database.CURRENT_ITEMS_VIEW);
            s.execute(
                    "INSERT INTO order_items VALUES"
                            + "(1,10,'Original',2,8,1,'Sauce, Crunch','1.25;0.75',3),"
                            + "(2,20,'Other',1,5,0,'',NULL,1)");
            var store = new TransactionsStore(db);
            assertEquals(15, store.items(1).getFirst().net());
            var addOns = store.items(1).getFirst().addOns();
            assertEquals("Crunch", addOns.get(1).name());
            assertEquals(0.75, addOns.get(1).price());
            s.execute("INSERT INTO ticket_revisions VALUES(1,1),(2,1)");
            s.execute(
                    "INSERT INTO ticket_revision_lines"
                        + " VALUES(1,11,'Earlier',1,15,0,'','',NULL),(2,12,'Corrected',3,6,3,'','',NULL)");
            var items = store.items(1);
            assertEquals(1, items.size());
            assertEquals("Corrected", items.getFirst().product());
            assertEquals(3, items.getFirst().quantity());
            assertEquals(15, items.getFirst().net());
            assertTrue(store.items(99).isEmpty());
        }
    }

    @Test
    void filtersAndTotalsDoNotMultiplySplitTenders() throws Exception {
        try (var db = DriverManager.getConnection("jdbc:sqlite::memory:");
                var s = db.createStatement()) {
            s.execute(
                    "CREATE TABLE"
                        + " orders(id,user_id,table_id,customer_id,created_at,completed_at,total,status,payment_method,discount)");
            s.execute("CREATE TABLE users(id,name)");
            s.execute("CREATE TABLE customers(id,name,phone)");
            s.execute("CREATE TABLE dining_tables(id,name,floor)");
            s.execute(
                    "CREATE TABLE order_items(order_id,product_id,product_name,quantity,"
                            + "unit_price,discount,options,option_prices,unit_cost)");
            s.execute("CREATE TABLE ticket_revisions(id,order_id,corrected_discount)");
            s.execute(
                    "CREATE TABLE ticket_revision_lines(revision_id,product_id,product_name,"
                            + "quantity,unit_price,discount,options,option_prices,unit_cost)");
            s.execute(Database.CURRENT_ITEMS_VIEW);
            s.execute("CREATE TABLE sale_payments(order_id,method)");
            s.execute("INSERT INTO users VALUES(1,'Cashier')");
            s.execute("INSERT INTO customers VALUES(1,'Test Customer','123456')");
            s.execute(
                    "INSERT INTO orders"
                        + " VALUES(1,1,NULL,1,'2026-12-28T10:00:00','2026-12-28T23:59:59',30,'COMPLETED','MIXED',2),(2,1,NULL,NULL,'2026-12-28T12:00:00',NULL,50,'OPEN',NULL,0),(3,1,NULL,NULL,'2026-12-28T12:00:00','2026-12-28T12:01:00',20,'REFUNDED','CASH',0),(4,1,NULL,NULL,'2026-12-29T00:00:00','2026-12-29T00:00:00',40,'COMPLETED','CASH',0)");
            s.execute("INSERT INTO sale_payments VALUES(1,'CASH'),(1,'CASH'),(1,'CARD')");
            s.execute("INSERT INTO order_items(order_id,quantity,discount) VALUES(1,2,3)");
            var store = new TransactionsStore(db);
            var date = LocalDate.of(2026, 12, 28);
            var period = new ReportDateFilter.Period(date, date);
            var all =
                    store.rows(
                            new TransactionsStore.Filter(period, "", null, null, null, null, null));
            assertEquals(3, all.size());
            var totals = TransactionsStore.summarize(all);
            assertEquals(1, totals.count());
            assertEquals(1, totals.active());
            assertEquals(30, totals.sales());
            assertEquals(5, totals.discounts());
            var filtered =
                    store.rows(
                            new TransactionsStore.Filter(
                                    period, "123456", 1, "COMPLETED", "CASH", "Fast Sales", 1));
            assertEquals(1, filtered.size());
            assertEquals(2, filtered.getFirst().items());
            assertEquals(30, TransactionsStore.summarize(filtered).sales());
            assertTrue(
                    store.rows(
                                    new TransactionsStore.Filter(
                                            period, "missing", null, null, null, null, null))
                            .isEmpty());
        }
    }
}

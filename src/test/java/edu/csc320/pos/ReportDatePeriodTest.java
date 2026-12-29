package edu.csc320.pos;

import static org.junit.jupiter.api.Assertions.*;

import edu.csc320.pos.common.ReportDateFilter;

import org.junit.jupiter.api.Test;

import java.sql.DriverManager;
import java.time.LocalDate;

class ReportDatePeriodTest {
    @Test
    void inclusiveSqlIncludesLastSecondButExcludesNextDay() throws Exception {
        var range =
                new ReportDateFilter.Period(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 28));
        try (var db = DriverManager.getConnection("jdbc:sqlite::memory:");
                var statement = db.createStatement()) {
            try (var rows =
                    statement.executeQuery(
                            "WITH orders(completed_at) AS (VALUES"
                                + " ('2026-11-30T23:59:59'),('2026-12-01T00:00:00'),('2026-12-28T23:59:59'),('2026-12-29T00:00:00'))"
                                + " SELECT COUNT(*) FROM orders WHERE "
                                    + range.sql("completed_at"))) {
                assertTrue(rows.next());
                assertEquals(2, rows.getInt(1));
            }
        }
    }

    @Test
    void invalidRangesAreRejected() {
        var date = LocalDate.of(2026, 12, 28);
        assertThrows(
                IllegalArgumentException.class,
                () -> new ReportDateFilter.Period(date, date.minusDays(1)));
        assertThrows(IllegalArgumentException.class, () -> new ReportDateFilter.Period(null, date));
        assertTrue(new ReportDateFilter.Period(date, date).contains(date));
    }
}

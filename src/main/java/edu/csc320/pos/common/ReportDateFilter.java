package edu.csc320.pos.common;

import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.function.Consumer;

/** The date drop-down used by the reports: Today, This week, a custom range and so on. */
public final class ReportDateFilter extends MenuButton {
    /** A range of days. */
    public record Period(LocalDate start, LocalDate end) {
        public Period {
            if (start == null || end == null || end.isBefore(start))
                throw new IllegalArgumentException(
                        "Choose an end date on or after the start date.");
        }

        /** Whether a day is inside the range. */
        public boolean contains(LocalDate date) {
            return !date.isBefore(start) && !date.isAfter(end);
        }

        /** Text such as "Dec 1 – Dec 29". */
        public String label() {
            var format = DateTimeFormatter.ofPattern("MMM d, yyyy");
            return start.equals(end)
                    ? start.format(format)
                    : start.format(format) + " – " + end.format(format);
        }

        /** The SQL condition that keeps only rows in the range. */
        public String sql(String expression) {
            return "substr(" + expression + ",1,10) BETWEEN '" + start + "' AND '" + end + "'";
        }
    }

    private Period period;

    /** With the usual choices. */
    public ReportDateFilter(String selection, Period period, Consumer<ReportDateFilter> changed) {
        this(
                selection,
                period,
                changed,
                new String[] {
                    "Today",
                    "Yesterday",
                    "This Week",
                    "Last Week",
                    "This Month",
                    "Last Month",
                    "Custom Date Range"
                });
    }

    /** With a chosen list of choices. */
    public ReportDateFilter(
            String selection, Period period, Consumer<ReportDateFilter> changed, String[] presets) {
        super(selection);
        this.period = period;
        getStyleClass().add("report-date-filter");
        for (String name : presets) {
            MenuItem item = new MenuItem(name);
            item.setOnAction(
                    event -> {
                        Consumer<Period> apply =
                                next -> {
                                    this.period = next;
                                    setText(name);
                                    changed.accept(this);
                                };
                        if (name.startsWith("Custom")) custom(period.start(), period.end(), apply);
                        else apply.accept(preset(name, LocalDate.now()));
                    });
            getItems().add(item);
        }
    }

    /** The selected range. */
    public Period period() {
        return period;
    }

    /** Turns a choice such as "Last Month" into dates. */
    public static Period preset(String name, LocalDate today) {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate month = today.withDayOfMonth(1);
        return switch (name) {
            case "Today" -> new Period(today, today);
            case "Yesterday" -> new Period(today.minusDays(1), today.minusDays(1));
            case "This Week" -> new Period(monday, monday.plusDays(6));
            case "Last Week" -> new Period(monday.minusWeeks(1), monday.minusDays(1));
            case "This Month" -> new Period(month, month.plusMonths(1).minusDays(1));
            case "This Year" ->
                    new Period(today.withDayOfYear(1), LocalDate.of(today.getYear(), 12, 31));
            case "Last Month" -> new Period(month.minusMonths(1), month.minusDays(1));
            default -> throw new IllegalArgumentException("Unknown date preset: " + name);
        };
    }

    /** Popup to pick a start and end date. */
    private void custom(LocalDate from, LocalDate to, Consumer<Period> chosen) {
        Dialog<LocalDate[]> dialog = new Dialog<>();
        dialog.setTitle("Custom Date Range");
        dialog.initOwner(getScene().getWindow());
        dialog.getDialogPane().getStylesheets().setAll(getScene().getStylesheets());
        DatePicker start = new DatePicker(from), end = new DatePicker(to);
        for (DatePicker picker : new DatePicker[] {start, end}) {
            picker.getStyleClass().add("report-range-date");
            picker.setMinWidth(280);
            picker.setPrefWidth(320);
            picker.setMaxWidth(Double.MAX_VALUE);
            picker.setMinHeight(42);
        }
        start.setEditable(false);
        end.setEditable(false);
        VBox content = new VBox(10, new Label("Start Date"), start, new Label("End Date"), end);
        content.setPadding(new Insets(16));
        dialog.getDialogPane().setContent(content);
        ButtonType apply = new ButtonType("Apply", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(apply, ButtonType.CANCEL);
        dialog.setResultConverter(
                button ->
                        button == apply
                                ? new LocalDate[] {start.getValue(), end.getValue()}
                                : null);
        dialog.showAndWait()
                .ifPresent(
                        dates -> {
                            Period next;
                            try {
                                next = new Period(dates[0], dates[1]);
                            } catch (IllegalArgumentException ex) {
                                ScreenUtil.error(
                                        "Invalid date range",
                                        ex.getMessage(),
                                        () -> custom(dates[0], dates[1], chosen));
                                return;
                            }
                            chosen.accept(next);
                        });
    }
}

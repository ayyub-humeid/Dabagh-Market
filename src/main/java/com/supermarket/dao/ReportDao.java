package com.supermarket.dao;

import com.supermarket.util.DbValues;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;

/** Totals for a period. "from" is inclusive, "to" is exclusive, null means open ended. */
public class ReportDao {

    public record Split(BigDecimal cash, BigDecimal electronic) {
        public BigDecimal total() {
            return cash.add(electronic);
        }
    }

    public record Sales(int count, BigDecimal total, BigDecimal credit) {
    }

    private static final String IN_PERIOD = "(? IS NULL OR %1$s >= ?) AND (? IS NULL OR %1$s < ?)";
    private static final String NOT_PENDING = "id NOT IN (SELECT invoice_id FROM invoice_pending)";
    private static final String NOT_PENDING_I = "i.id NOT IN (SELECT invoice_id FROM invoice_pending)";

    /** Completed active invoices dated in the period. Pending ones are excluded. */
    public Sales sales(Connection c, LocalDateTime from, LocalDateTime to) throws SQLException {
        return Sql.one(c, """
                SELECT COUNT(*) AS n, COALESCE(SUM(total_agorot), 0) AS total,
                       COALESCE(SUM(remaining_agorot), 0) AS credit
                FROM invoice WHERE status = 'active' AND\s""" + NOT_PENDING + " AND "
                        + IN_PERIOD.formatted("date_time"),
                row -> new Sales(row.getInt("n"), DbValues.fromAgorot(row.getLong("total")),
                        DbValues.fromAgorot(row.getLong("credit"))),
                from, from, to, to).orElseThrow();
    }

    /** What those same completed invoices were paid with, net of what was given back on them. */
    public Split salesPaid(Connection c, LocalDateTime from, LocalDateTime to) throws SQLException {
        return split(c, """
                SELECT p.method, p.amount_agorot AS amount
                FROM invoice_payment p JOIN invoice i ON i.id = p.invoice_id
                WHERE p.status = 'active' AND i.status = 'active' AND\s""" + NOT_PENDING_I
                        + " AND " + IN_PERIOD.formatted("i.date_time") + """

                UNION ALL
                SELECT r.method, -r.amount_agorot
                FROM refund r JOIN invoice i ON i.id = r.source_id
                WHERE r.source_type = 'invoice' AND i.status = 'active' AND\s""" + NOT_PENDING_I
                        + " AND " + IN_PERIOD.formatted("i.date_time"),
                from, from, to, to, from, from, to, to);
    }

    /** Money received on invoices during the period, whatever happened to them later. */
    public Split invoiceMoney(Connection c, LocalDateTime from, LocalDateTime to) throws SQLException {
        return split(c, "SELECT method, amount_agorot AS amount FROM invoice_payment WHERE status = 'active' AND "
                + IN_PERIOD.formatted("date_time"), from, from, to, to);
    }

    public Split debtCollections(Connection c, LocalDateTime from, LocalDateTime to) throws SQLException {
        return split(c, "SELECT method, amount_agorot AS amount FROM debt_payment WHERE status = 'active' AND "
                + IN_PERIOD.formatted("date_time"), from, from, to, to);
    }

    public Split refunds(Connection c, LocalDateTime from, LocalDateTime to) throws SQLException {
        return split(c, "SELECT method, amount_agorot AS amount FROM refund WHERE " + IN_PERIOD.formatted("date_time"),
                from, from, to, to);
    }

    /** Paid to suppliers in the period, less what they gave back. */
    public Split supplierMoney(Connection c, LocalDateTime from, LocalDateTime to) throws SQLException {
        return split(c, "SELECT method, amount_agorot AS amount FROM purchase_payment WHERE "
                + IN_PERIOD.formatted("date_time")
                + " UNION ALL SELECT method, -amount_agorot FROM purchase_return WHERE "
                + IN_PERIOD.formatted("date_time"), from, from, to, to, from, from, to, to);
    }

    /** Cost of goods sold for completed active invoices in the period.
     *  Uses invoice_cost when available, falls back to the product's current purchase price. */
    public record Cogs(BigDecimal total, boolean approximate) {
    }

    public Cogs cogs(Connection c, LocalDateTime from, LocalDateTime to) throws SQLException {
        return Sql.one(c, """
                SELECT COALESCE(SUM(
                    CASE WHEN ic.purchase_price_agorot IS NOT NULL
                         THEN CAST(l.quantity_milli AS REAL) / 1000.0 * ic.purchase_price_agorot
                         ELSE CAST(l.quantity_milli AS REAL) / 1000.0 * p.purchase_price_agorot
                    END), 0) AS cost,
                    SUM(CASE WHEN COALESCE(ic.purchase_price_agorot, 0) = 0 THEN 1 ELSE 0 END) AS approx
                FROM invoice_line l
                JOIN invoice i ON i.id = l.invoice_id
                LEFT JOIN invoice_cost ic ON ic.invoice_id = l.invoice_id AND ic.product_id = l.product_id
                LEFT JOIN product p ON p.id = l.product_id
                WHERE i.status = 'active' AND\s""" + NOT_PENDING_I + " AND " + IN_PERIOD.formatted("i.date_time"),
                row -> new Cogs(DbValues.fromAgorot(Math.round(row.getDouble("cost"))),
                        row.getInt("approx") > 0),
                from, from, to, to).orElseThrow();
    }

    /** Total expenses in the period. */
    public record Expenses(BigDecimal daily, BigDecimal monthly, BigDecimal total) {
    }

    public Expenses expenses(Connection c, LocalDateTime from, LocalDateTime to) throws SQLException {
        BigDecimal daily = Sql.one(c, """
                SELECT COALESCE(SUM(amount_agorot), 0) AS daily FROM expense
                WHERE id NOT IN (SELECT expense_id FROM expense_monthly) AND\s""" + IN_PERIOD.formatted("date_time"),
                row -> DbValues.fromAgorot(row.getLong("daily")), from, from, to, to).orElseThrow();
        BigDecimal monthly = monthlyShares(c).entrySet().stream()
                .filter(e -> (from == null || !e.getKey().isBefore(from.toLocalDate()))
                        && (to == null || e.getKey().isBefore(to.toLocalDate())))
                .map(java.util.Map.Entry::getValue)
                .reduce(new BigDecimal("0.00"), BigDecimal::add);
        return new Expenses(daily, monthly, daily.add(monthly));
    }

    /**
     * A paid monthly expense counts a share on each day of the month it pays for, up to today, so
     * one day does not carry the whole rent. The shares of a finished month add up to the amount.
     */
    private java.util.Map<LocalDate, BigDecimal> monthlyShares(Connection c) throws SQLException {
        java.util.Map<LocalDate, BigDecimal> result = new java.util.HashMap<>();
        LocalDate today = LocalDate.now();
        for (Object[] paid : Sql.list(c, """
                SELECT m.month, e.amount_agorot FROM expense_monthly m JOIN expense e ON e.id = m.expense_id""",
                row -> new Object[] {row.getString("month"), row.getLong("amount_agorot")})) {
            YearMonth month = YearMonth.parse((String) paid[0]);
            long amount = (Long) paid[1];
            int length = month.lengthOfMonth();
            long counted = 0;
            for (int day = 1; day <= length && !month.atDay(day).isAfter(today); day++) {
                long upTo = Math.round((double) amount * day / length);
                result.merge(month.atDay(day), DbValues.fromAgorot(upTo - counted), BigDecimal::add);
                counted = upTo;
            }
        }
        return result;
    }

    /** Top selling products by revenue in the period. */
    public record ProductSales(long productId, String productName, BigDecimal revenue, BigDecimal quantity, String unit) {
    }

    public java.util.List<ProductSales> topSellers(Connection c, LocalDateTime from, LocalDateTime to, int limit) throws SQLException {
        return Sql.list(c, """
                SELECT l.product_id, l.product_name, l.unit,
                       SUM(l.line_total_agorot) AS revenue, SUM(l.quantity_milli) AS qty
                FROM invoice_line l JOIN invoice i ON i.id = l.invoice_id
                WHERE i.status = 'active' AND\s""" + NOT_PENDING_I + " AND " + IN_PERIOD.formatted("i.date_time") + """

                GROUP BY l.product_id ORDER BY revenue DESC LIMIT ?""",
                row -> new ProductSales(row.getLong("product_id"), row.getString("product_name"),
                        DbValues.fromAgorot(row.getLong("revenue")), DbValues.fromMilli(row.getLong("qty")),
                        row.getString("unit")),
                from, from, to, to, limit);
    }

    /** Most profitable products by (revenue - cost) in the period. */
    public record ProductProfit(long productId, String productName, BigDecimal profit, BigDecimal revenue, BigDecimal cost) {
    }

    public java.util.List<ProductProfit> mostProfitable(Connection c, LocalDateTime from, LocalDateTime to, int limit) throws SQLException {
        return Sql.list(c, """
                SELECT l.product_id, l.product_name,
                       SUM(l.line_total_agorot) AS revenue,
                       SUM(CAST(l.quantity_milli AS REAL) / 1000.0 *
                           COALESCE(ic.purchase_price_agorot, p.purchase_price_agorot)) AS cost
                FROM invoice_line l JOIN invoice i ON i.id = l.invoice_id
                LEFT JOIN invoice_cost ic ON ic.invoice_id = l.invoice_id AND ic.product_id = l.product_id
                LEFT JOIN product p ON p.id = l.product_id
                WHERE i.status = 'active' AND\s""" + NOT_PENDING_I + " AND " + IN_PERIOD.formatted("i.date_time") + """

                GROUP BY l.product_id ORDER BY (revenue - cost) DESC LIMIT ?""",
                row -> {
                    BigDecimal rev = DbValues.fromAgorot(row.getLong("revenue"));
                    BigDecimal c2 = DbValues.fromAgorot(Math.round(row.getDouble("cost")));
                    return new ProductProfit(row.getLong("product_id"), row.getString("product_name"),
                            rev.subtract(c2), rev, c2);
                },
                from, from, to, to, limit);
    }

    /** Products not sold in the period. */
    public java.util.List<ProductSales> slowMoving(Connection c, LocalDateTime from, LocalDateTime to, int limit) throws SQLException {
        return Sql.list(c, """
                SELECT p.id AS product_id, p.name AS product_name, p.unit,
                       COALESCE(s.revenue, 0) AS revenue, COALESCE(s.qty, 0) AS qty
                FROM product p LEFT JOIN (
                    SELECT l.product_id, SUM(l.line_total_agorot) AS revenue, SUM(l.quantity_milli) AS qty
                    FROM invoice_line l JOIN invoice i ON i.id = l.invoice_id
                    WHERE i.status = 'active' AND\s""" + NOT_PENDING_I + " AND " + IN_PERIOD.formatted("i.date_time") + """

                    GROUP BY l.product_id) s ON s.product_id = p.id
                WHERE COALESCE(s.qty, 0) = 0
                ORDER BY p.name LIMIT ?""",
                row -> new ProductSales(row.getLong("product_id"), row.getString("product_name"),
                        DbValues.fromAgorot(row.getLong("revenue")), DbValues.fromMilli(row.getLong("qty")),
                        row.getString("unit")),
                from, from, to, to, limit);
    }

    /** One calendar day: net profit is sales less cost of goods less expenses. */
    public record Day(String date, BigDecimal sales, BigDecimal cost, BigDecimal expenses, boolean approximate) {
        public BigDecimal profit() {
            return sales.subtract(cost).subtract(expenses);
        }
    }

    /** Every day that had a completed sale or an expense, newest first. */
    public java.util.List<Day> days(Connection c) throws SQLException {
        java.util.Map<String, Day> byDay = new java.util.TreeMap<>(java.util.Comparator.reverseOrder());
        for (Day day : Sql.list(c, """
                SELECT day, SUM(sales) AS sales, SUM(cost) AS cost, SUM(spent) AS spent, MAX(approx) AS approx
                FROM (
                    SELECT substr(date_time, 1, 10) AS day, total_agorot AS sales, 0 AS cost, 0 AS spent, 0 AS approx
                    FROM invoice WHERE status = 'active' AND\s""" + NOT_PENDING + """

                    UNION ALL
                    SELECT substr(i.date_time, 1, 10), 0,
                           l.quantity_milli / 1000.0 * COALESCE(ic.purchase_price_agorot, p.purchase_price_agorot), 0,
                           (COALESCE(ic.purchase_price_agorot, 0) = 0)
                    FROM invoice_line l
                    JOIN invoice i ON i.id = l.invoice_id
                    JOIN product p ON p.id = l.product_id
                    LEFT JOIN invoice_cost ic ON ic.invoice_id = l.invoice_id AND ic.product_id = l.product_id
                    WHERE i.status = 'active' AND\s""" + NOT_PENDING_I + """

                    UNION ALL
                    SELECT substr(date_time, 1, 10), 0, 0, amount_agorot, 0 FROM expense
                    WHERE id NOT IN (SELECT expense_id FROM expense_monthly)
                )
                GROUP BY day""",
                row -> new Day(row.getString("day"), DbValues.fromAgorot(row.getLong("sales")),
                        DbValues.fromAgorot(Math.round(row.getDouble("cost"))),
                        DbValues.fromAgorot(row.getLong("spent")), row.getInt("approx") > 0))) {
            byDay.put(day.date(), day);
        }
        BigDecimal none = new BigDecimal("0.00");
        monthlyShares(c).forEach((date, share) -> byDay.merge(date.toString(),
                new Day(date.toString(), none, none, share, false),
                (a, b) -> new Day(a.date(), a.sales(), a.cost(), a.expenses().add(b.expenses()), a.approximate())));
        return java.util.List.copyOf(byDay.values());
    }

    /** One line of a product's movement: quantity is positive for goods in, negative for goods out. */
    public record Movement(LocalDateTime dateTime, String type, long number, BigDecimal quantity) {
    }

    /** Completed sales, standing purchases and stock counts of one product, newest first. A count has number 0. */
    public java.util.List<Movement> productMovement(Connection c, long productId, LocalDateTime from,
                                                    LocalDateTime to) throws SQLException {
        return Sql.list(c, """
                SELECT i.date_time AS at, 'بيع' AS type, i.invoice_number AS number, -l.quantity_milli AS qty
                FROM invoice_line l JOIN invoice i ON i.id = l.invoice_id
                WHERE l.product_id = ? AND i.status = 'active' AND\s""" + NOT_PENDING_I + " AND "
                        + IN_PERIOD.formatted("i.date_time") + """

                UNION ALL
                SELECT p.date_time, 'شراء', p.invoice_number, l.quantity_milli
                FROM purchase_line l JOIN purchase_invoice p ON p.id = l.purchase_invoice_id
                WHERE l.product_id = ? AND p.id NOT IN (SELECT purchase_invoice_id FROM purchase_cancel) AND\s"""
                        + IN_PERIOD.formatted("p.date_time") + """

                UNION ALL
                SELECT date_time, 'جرد: ' || reason, 0, after_milli - before_milli
                FROM stock_adjustment WHERE product_id = ? AND\s""" + IN_PERIOD.formatted("date_time") + """

                ORDER BY at DESC""",
                row -> new Movement(DbValues.toDateTime(row.getString("at")), row.getString("type"),
                        row.getLong("number"), DbValues.fromMilli(row.getLong("qty"))),
                productId, from, from, to, to, productId, from, from, to, to, productId, from, from, to, to);
    }

    private Split split(Connection c, String rows, Object... values) throws SQLException {
        return Sql.one(c, "SELECT SUM(CASE WHEN method = 'cash' THEN amount ELSE 0 END) AS cash, "
                        + "SUM(CASE WHEN method = 'electronic' THEN amount ELSE 0 END) AS electronic FROM (" + rows + ")",
                row -> new Split(DbValues.fromAgorot(row.getLong("cash")),
                        DbValues.fromAgorot(row.getLong("electronic"))),
                values).orElseThrow();
    }
}

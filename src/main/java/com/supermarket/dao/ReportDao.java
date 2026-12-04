package com.supermarket.dao;

import com.supermarket.util.DbValues;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;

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
                    SUM(CASE WHEN ic.purchase_price_agorot IS NULL OR p.purchase_price_agorot = 0 THEN 1 ELSE 0 END) AS approx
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
        return Sql.one(c, """
                SELECT COALESCE(SUM(CASE WHEN m.template_id IS NULL THEN e.amount_agorot ELSE 0 END), 0) AS daily,
                       COALESCE(SUM(CASE WHEN m.template_id IS NOT NULL THEN e.amount_agorot ELSE 0 END), 0) AS monthly
                FROM expense e LEFT JOIN expense_monthly m ON m.expense_id = e.id
                WHERE\s""" + IN_PERIOD.formatted("e.date_time"),
                row -> {
                    BigDecimal d = DbValues.fromAgorot(row.getLong("daily"));
                    BigDecimal m = DbValues.fromAgorot(row.getLong("monthly"));
                    return new Expenses(d, m, d.add(m));
                }, from, from, to, to).orElseThrow();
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
        return Sql.list(c, """
                SELECT day, SUM(sales) AS sales, SUM(cost) AS cost, SUM(spent) AS spent, MAX(approx) AS approx
                FROM (
                    SELECT substr(date_time, 1, 10) AS day, total_agorot AS sales, 0 AS cost, 0 AS spent, 0 AS approx
                    FROM invoice WHERE status = 'active' AND\s""" + NOT_PENDING + """

                    UNION ALL
                    SELECT substr(i.date_time, 1, 10), 0,
                           l.quantity_milli / 1000.0 * COALESCE(ic.purchase_price_agorot, p.purchase_price_agorot), 0,
                           (ic.purchase_price_agorot IS NULL OR p.purchase_price_agorot = 0)
                    FROM invoice_line l
                    JOIN invoice i ON i.id = l.invoice_id
                    JOIN product p ON p.id = l.product_id
                    LEFT JOIN invoice_cost ic ON ic.invoice_id = l.invoice_id AND ic.product_id = l.product_id
                    WHERE i.status = 'active' AND\s""" + NOT_PENDING_I + """

                    UNION ALL
                    SELECT substr(date_time, 1, 10), 0, 0, amount_agorot, 0 FROM expense
                )
                GROUP BY day ORDER BY day DESC""",
                row -> new Day(row.getString("day"), DbValues.fromAgorot(row.getLong("sales")),
                        DbValues.fromAgorot(Math.round(row.getDouble("cost"))),
                        DbValues.fromAgorot(row.getLong("spent")), row.getInt("approx") > 0));
    }

    private Split split(Connection c, String rows, Object... values) throws SQLException {
        return Sql.one(c, "SELECT SUM(CASE WHEN method = 'cash' THEN amount ELSE 0 END) AS cash, "
                        + "SUM(CASE WHEN method = 'electronic' THEN amount ELSE 0 END) AS electronic FROM (" + rows + ")",
                row -> new Split(DbValues.fromAgorot(row.getLong("cash")),
                        DbValues.fromAgorot(row.getLong("electronic"))),
                values).orElseThrow();
    }
}

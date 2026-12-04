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

    private Split split(Connection c, String rows, Object... values) throws SQLException {
        return Sql.one(c, "SELECT SUM(CASE WHEN method = 'cash' THEN amount ELSE 0 END) AS cash, "
                        + "SUM(CASE WHEN method = 'electronic' THEN amount ELSE 0 END) AS electronic FROM (" + rows + ")",
                row -> new Split(DbValues.fromAgorot(row.getLong("cash")),
                        DbValues.fromAgorot(row.getLong("electronic"))),
                values).orElseThrow();
    }
}

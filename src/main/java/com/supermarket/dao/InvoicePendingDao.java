package com.supermarket.dao;

import com.supermarket.util.DbValues;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/** Tracks which active invoices are pending (not counted as sales). Absent row = completed. */
public class InvoicePendingDao {

    public boolean isPending(Connection c, long invoiceId) throws SQLException {
        return Sql.one(c, "SELECT 1 FROM invoice_pending WHERE invoice_id = ?",
                row -> true, invoiceId).isPresent();
    }

    public void markPending(Connection c, long invoiceId, LocalDateTime when) throws SQLException {
        Sql.execute(c, "INSERT OR IGNORE INTO invoice_pending (invoice_id, marked_at) VALUES (?, ?)",
                invoiceId, when);
    }

    public void unmark(Connection c, long invoiceId) throws SQLException {
        Sql.execute(c, "DELETE FROM invoice_pending WHERE invoice_id = ?", invoiceId);
    }

    public List<Long> allPending(Connection c) throws SQLException {
        return Sql.list(c, "SELECT invoice_id FROM invoice_pending", row -> row.getLong(1));
    }

    /** Cash or electronic money held on pending invoices, less what was given back on them. */
    public BigDecimal held(Connection c, String method) throws SQLException {
        return Sql.one(c, """
                SELECT COALESCE((SELECT SUM(p.amount_agorot) FROM invoice_payment p
                        JOIN invoice_pending ip ON ip.invoice_id = p.invoice_id
                        WHERE p.status = 'active' AND p.method = ?), 0)
                    - COALESCE((SELECT SUM(r.amount_agorot) FROM refund r
                        JOIN invoice_pending ip ON ip.invoice_id = r.source_id
                        WHERE r.source_type = 'invoice' AND r.method = ?), 0) AS t""",
                row -> DbValues.fromAgorot(row.getLong("t")), method, method).orElseThrow();
    }
}

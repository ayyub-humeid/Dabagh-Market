package com.supermarket.dao;

import com.supermarket.model.InvoicePayment;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.PaymentStatus;
import com.supermarket.util.DbValues;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public class InvoicePaymentDao {

    public long insert(Connection c, InvoicePayment p) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO invoice_payment (invoice_id, amount_agorot, method, account_id, date_time,
                    reference, notes, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                p.invoiceId(), DbValues.toAgorot(p.amount()), p.method().dbValue(), p.accountId(), p.dateTime(),
                p.reference(), p.notes(), p.status().dbValue());
    }

    public void setStatus(Connection c, long id, PaymentStatus status) throws SQLException {
        Sql.executeOne(c, "UPDATE invoice_payment SET status = ? WHERE id = ?", status.dbValue(), id);
    }

    /** For electronic payments only: the table refuses an account on cash. */
    public void setAccount(Connection c, long id, long accountId) throws SQLException {
        Sql.executeOne(c, "UPDATE invoice_payment SET account_id = ? WHERE id = ?", accountId, id);
    }

    /** Includes corrected payments; check the status before summing. */
    public List<InvoicePayment> findByInvoice(Connection c, long invoiceId) throws SQLException {
        return Sql.list(c, "SELECT * FROM invoice_payment WHERE invoice_id = ? ORDER BY date_time, id",
                InvoicePaymentDao::map, invoiceId);
    }

    /** Active payments only. */
    public List<InvoicePayment> findByAccount(Connection c, long accountId) throws SQLException {
        return Sql.list(c, "SELECT * FROM invoice_payment WHERE account_id = ? AND status = 'active'",
                InvoicePaymentDao::map, accountId);
    }

    private static InvoicePayment map(ResultSet row) throws SQLException {
        return new InvoicePayment(row.getLong("id"), row.getLong("invoice_id"),
                DbValues.fromAgorot(row.getLong("amount_agorot")), PaymentMethod.fromDb(row.getString("method")),
                Sql.nullableLong(row, "account_id"), DbValues.toDateTime(row.getString("date_time")),
                row.getString("reference"), row.getString("notes"), PaymentStatus.fromDb(row.getString("status")));
    }
}

package com.supermarket.dao;

import com.supermarket.model.Invoice;
import com.supermarket.model.InvoiceLine;
import com.supermarket.model.RecordStatus;
import com.supermarket.util.DbValues;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** Invoices are never removed from the database: cancel and delete only change the status. */
public class InvoiceDao {

    private final InvoicePaymentDao payments = new InvoicePaymentDao();

    /** Call inside the same transaction as insert, so two invoices cannot get one number. */
    public long nextNumber(Connection c) throws SQLException {
        return Sql.one(c, "SELECT COALESCE(MAX(invoice_number), 0) + 1 FROM invoice", row -> row.getLong(1))
                .orElseThrow();
    }

    /** Saves the header only. Lines and payments are saved separately. */
    public long insert(Connection c, Invoice i) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO invoice (invoice_number, date_time, customer_id, total_agorot, paid_agorot,
                    remaining_agorot, status, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                i.invoiceNumber(), i.dateTime(), i.customerId(), DbValues.toAgorot(i.total()),
                DbValues.toAgorot(i.paid()), DbValues.toAgorot(i.remaining()), i.status().dbValue(), i.notes());
    }

    public void update(Connection c, Invoice i) throws SQLException {
        Sql.executeOne(c, """
                UPDATE invoice SET customer_id = ?, total_agorot = ?, paid_agorot = ?, remaining_agorot = ?,
                    notes = ?
                WHERE id = ?""",
                i.customerId(), DbValues.toAgorot(i.total()), DbValues.toAgorot(i.paid()),
                DbValues.toAgorot(i.remaining()), i.notes(), i.id());
    }

    public void setStatus(Connection c, long id, RecordStatus status) throws SQLException {
        Sql.executeOne(c, "UPDATE invoice SET status = ? WHERE id = ?", status.dbValue(), id);
    }

    public void insertLine(Connection c, long invoiceId, InvoiceLine line) throws SQLException {
        Sql.insert(c, """
                INSERT INTO invoice_line (invoice_id, product_id, product_name, quantity_milli, unit,
                    unit_price_agorot, line_total_agorot)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                invoiceId, line.productId(), line.productName(), DbValues.toMilli(line.quantity()), line.unit(),
                DbValues.toAgorot(line.unitPrice()), DbValues.toAgorot(line.lineTotal()));
    }

    public void deleteLines(Connection c, long invoiceId) throws SQLException {
        Sql.execute(c, "DELETE FROM invoice_line WHERE invoice_id = ?", invoiceId);
    }

    /** Includes lines and payments. */
    public Optional<Invoice> findByNumber(Connection c, long number) throws SQLException {
        Optional<Long> id = Sql.one(c, "SELECT id FROM invoice WHERE invoice_number = ?", row -> row.getLong("id"),
                number);
        return id.isEmpty() ? Optional.empty() : findById(c, id.get());
    }

    public Optional<Invoice> findById(Connection c, long id) throws SQLException {
        Optional<Invoice> header = Sql.one(c, "SELECT * FROM invoice WHERE id = ?", InvoiceDao::map, id);
        if (header.isEmpty()) {
            return header;
        }
        Invoice i = header.get();
        List<InvoiceLine> lines = Sql.list(c, "SELECT * FROM invoice_line WHERE invoice_id = ? ORDER BY id",
                InvoiceDao::mapLine, id);
        return Optional.of(new Invoice(i.id(), i.invoiceNumber(), i.dateTime(), i.customerId(), i.total(),
                i.paid(), i.remaining(), i.status(), i.notes(), lines, payments.findByInvoice(c, id)));
    }

    /** Headers only. "from" is inclusive, "to" is exclusive. A null filter is ignored. */
    public List<Invoice> search(Connection c, LocalDateTime from, LocalDateTime to, Long customerId,
                                RecordStatus status) throws SQLException {
        String statusValue = status == null ? null : status.dbValue();
        return Sql.list(c, """
                SELECT * FROM invoice
                WHERE (? IS NULL OR date_time >= ?) AND (? IS NULL OR date_time < ?)
                    AND (? IS NULL OR customer_id = ?) AND (? IS NULL OR status = ?)
                ORDER BY date_time DESC, id DESC""",
                InvoiceDao::map, from, from, to, to, customerId, customerId, statusValue, statusValue);
    }

    private static Invoice map(ResultSet row) throws SQLException {
        return new Invoice(row.getLong("id"), row.getLong("invoice_number"),
                DbValues.toDateTime(row.getString("date_time")), Sql.nullableLong(row, "customer_id"),
                DbValues.fromAgorot(row.getLong("total_agorot")),
                DbValues.fromAgorot(row.getLong("paid_agorot")),
                DbValues.fromAgorot(row.getLong("remaining_agorot")),
                RecordStatus.fromDb(row.getString("status")), row.getString("notes"), List.of(), List.of());
    }

    private static InvoiceLine mapLine(ResultSet row) throws SQLException {
        return new InvoiceLine(row.getLong("id"), row.getLong("invoice_id"), row.getLong("product_id"),
                row.getString("product_name"), DbValues.fromMilli(row.getLong("quantity_milli")),
                row.getString("unit"), DbValues.fromAgorot(row.getLong("unit_price_agorot")),
                DbValues.fromAgorot(row.getLong("line_total_agorot")));
    }
}

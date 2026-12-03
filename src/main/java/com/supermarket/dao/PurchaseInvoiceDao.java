package com.supermarket.dao;

import com.supermarket.model.PaymentMethod;
import com.supermarket.model.PurchaseInvoice;
import com.supermarket.model.PurchaseLine;
import com.supermarket.model.PurchasePayment;
import com.supermarket.util.DbValues;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class PurchaseInvoiceDao {

    public long nextNumber(Connection c) throws SQLException {
        return Sql.one(c, "SELECT COALESCE(MAX(invoice_number), 0) + 1 FROM purchase_invoice", row -> row.getLong(1))
                .orElseThrow();
    }

    /** Saves the header only. Lines and payments are saved separately. */
    public long insert(Connection c, PurchaseInvoice i) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO purchase_invoice (invoice_number, supplier_id, date_time, total_agorot, paid_agorot,
                    remaining_agorot, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                i.invoiceNumber(), i.supplierId(), i.dateTime(), DbValues.toAgorot(i.total()),
                DbValues.toAgorot(i.paid()), DbValues.toAgorot(i.remaining()), i.notes());
    }

    public void insertLine(Connection c, long purchaseInvoiceId, PurchaseLine line) throws SQLException {
        Sql.insert(c, """
                INSERT INTO purchase_line (purchase_invoice_id, product_id, product_name, quantity_milli, unit,
                    unit_price_agorot, line_total_agorot)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                purchaseInvoiceId, line.productId(), line.productName(), DbValues.toMilli(line.quantity()),
                line.unit(), DbValues.toAgorot(line.unitPrice()), DbValues.toAgorot(line.lineTotal()));
    }

    public long insertPayment(Connection c, PurchasePayment p) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO purchase_payment (purchase_invoice_id, amount_agorot, method, account_id, date_time,
                    reference, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                p.purchaseInvoiceId(), DbValues.toAgorot(p.amount()), p.method().dbValue(), p.accountId(),
                p.dateTime(), p.reference(), p.notes());
    }

    public void setPaid(Connection c, long id, BigDecimal paid, BigDecimal remaining) throws SQLException {
        Sql.executeOne(c, "UPDATE purchase_invoice SET paid_agorot = ?, remaining_agorot = ? WHERE id = ?",
                DbValues.toAgorot(paid), DbValues.toAgorot(remaining), id);
    }

    /** Includes lines and payments. */
    public Optional<PurchaseInvoice> findById(Connection c, long id) throws SQLException {
        Optional<PurchaseInvoice> header = Sql.one(c, "SELECT * FROM purchase_invoice WHERE id = ?",
                PurchaseInvoiceDao::map, id);
        if (header.isEmpty()) {
            return header;
        }
        PurchaseInvoice i = header.get();
        List<PurchaseLine> lines = Sql.list(c, "SELECT * FROM purchase_line WHERE purchase_invoice_id = ? ORDER BY id",
                PurchaseInvoiceDao::mapLine, id);
        List<PurchasePayment> payments = Sql.list(c,
                "SELECT * FROM purchase_payment WHERE purchase_invoice_id = ? ORDER BY date_time, id",
                PurchaseInvoiceDao::mapPayment, id);
        return Optional.of(new PurchaseInvoice(i.id(), i.invoiceNumber(), i.supplierId(), i.dateTime(), i.total(),
                i.paid(), i.remaining(), i.notes(), lines, payments));
    }

    /** Headers only. */
    public List<PurchaseInvoice> findBySupplier(Connection c, long supplierId) throws SQLException {
        return Sql.list(c, "SELECT * FROM purchase_invoice WHERE supplier_id = ? ORDER BY date_time, id",
                PurchaseInvoiceDao::map, supplierId);
    }

    private static PurchaseInvoice map(ResultSet row) throws SQLException {
        return new PurchaseInvoice(row.getLong("id"), row.getLong("invoice_number"), row.getLong("supplier_id"),
                DbValues.toDateTime(row.getString("date_time")),
                DbValues.fromAgorot(row.getLong("total_agorot")),
                DbValues.fromAgorot(row.getLong("paid_agorot")),
                DbValues.fromAgorot(row.getLong("remaining_agorot")), row.getString("notes"), List.of(), List.of());
    }

    private static PurchaseLine mapLine(ResultSet row) throws SQLException {
        return new PurchaseLine(row.getLong("id"), row.getLong("purchase_invoice_id"), row.getLong("product_id"),
                row.getString("product_name"), DbValues.fromMilli(row.getLong("quantity_milli")),
                row.getString("unit"), DbValues.fromAgorot(row.getLong("unit_price_agorot")),
                DbValues.fromAgorot(row.getLong("line_total_agorot")));
    }

    private static PurchasePayment mapPayment(ResultSet row) throws SQLException {
        return new PurchasePayment(row.getLong("id"), row.getLong("purchase_invoice_id"),
                DbValues.fromAgorot(row.getLong("amount_agorot")), PaymentMethod.fromDb(row.getString("method")),
                Sql.nullableLong(row, "account_id"), DbValues.toDateTime(row.getString("date_time")),
                row.getString("reference"), row.getString("notes"));
    }
}

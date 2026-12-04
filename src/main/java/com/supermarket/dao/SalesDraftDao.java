package com.supermarket.dao;

import com.supermarket.model.InvoiceLine;
import com.supermarket.model.SalesDraft;
import com.supermarket.util.DbValues;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class SalesDraftDao {

    public long insert(Connection c, SalesDraft d) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO sales_draft (customer_id, cash_agorot, electronic_agorot, account_id,
                    payment_method, credit_mode, target_invoice_id, tab_order, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                d.customerId(), DbValues.toAgorot(d.cash()), DbValues.toAgorot(d.electronic()),
                d.accountId(), d.paymentMethod(), d.creditMode() ? 1 : 0, d.targetInvoiceId(),
                d.tabOrder(), d.createdAt());
    }

    public void updateHeader(Connection c, long id, Long customerId, BigDecimal cash, BigDecimal electronic,
                             Long accountId, String paymentMethod, boolean creditMode) throws SQLException {
        Sql.executeOne(c, """
                UPDATE sales_draft SET customer_id = ?, cash_agorot = ?, electronic_agorot = ?, account_id = ?,
                    payment_method = ?, credit_mode = ? WHERE id = ?""",
                customerId, DbValues.toAgorot(cash), DbValues.toAgorot(electronic), accountId,
                paymentMethod, creditMode ? 1 : 0, id);
    }

    public void updateOrder(Connection c, long id, int order) throws SQLException {
        Sql.executeOne(c, "UPDATE sales_draft SET tab_order = ? WHERE id = ?", order, id);
    }

    public void delete(Connection c, long id) throws SQLException {
        Sql.execute(c, "DELETE FROM sales_draft_line WHERE draft_id = ?", id);
        Sql.executeOne(c, "DELETE FROM sales_draft WHERE id = ?", id);
    }

    /** All drafts with lines, oldest tab first. */
    public List<SalesDraft> all(Connection c) throws SQLException {
        List<SalesDraft> result = new ArrayList<>();
        List<Long> ids = Sql.list(c, "SELECT id FROM sales_draft ORDER BY tab_order, id", row -> row.getLong(1));
        for (long id : ids) {
            findById(c, id).ifPresent(result::add);
        }
        return result;
    }

    public Optional<SalesDraft> findById(Connection c, long id) throws SQLException {
        Optional<SalesDraft> header = Sql.one(c, "SELECT * FROM sales_draft WHERE id = ?",
                SalesDraftDao::map, id);
        if (header.isEmpty()) {
            return header;
        }
        List<InvoiceLine> lines = Sql.list(c, """
                SELECT * FROM sales_draft_line WHERE draft_id = ? ORDER BY id""",
                SalesDraftDao::mapLine, id);
        SalesDraft h = header.get();
        return Optional.of(new SalesDraft(h.id(), h.customerId(), h.cash(), h.electronic(), h.accountId(),
                h.paymentMethod(), h.creditMode(), h.targetInvoiceId(), h.tabOrder(), h.createdAt(), lines));
    }

    public long insertLine(Connection c, long draftId, InvoiceLine line) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO sales_draft_line (draft_id, product_id, product_name, quantity_milli, unit,
                    unit_price_agorot, line_total_agorot)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                draftId, line.productId(), line.productName(), DbValues.toMilli(line.quantity()), line.unit(),
                DbValues.toAgorot(line.unitPrice()), DbValues.toAgorot(line.lineTotal()));
    }

    public void deleteLines(Connection c, long draftId) throws SQLException {
        Sql.execute(c, "DELETE FROM sales_draft_line WHERE draft_id = ?", draftId);
    }

    private static SalesDraft map(ResultSet row) throws SQLException {
        return new SalesDraft(row.getLong("id"), Sql.nullableLong(row, "customer_id"),
                DbValues.fromAgorot(row.getLong("cash_agorot")),
                DbValues.fromAgorot(row.getLong("electronic_agorot")),
                Sql.nullableLong(row, "account_id"), row.getString("payment_method"),
                row.getInt("credit_mode") == 1, Sql.nullableLong(row, "target_invoice_id"),
                row.getInt("tab_order"), DbValues.toDateTime(row.getString("created_at")), List.of());
    }

    private static InvoiceLine mapLine(ResultSet row) throws SQLException {
        return new InvoiceLine(row.getLong("id"), 0, row.getLong("product_id"),
                row.getString("product_name"), DbValues.fromMilli(row.getLong("quantity_milli")),
                row.getString("unit"), DbValues.fromAgorot(row.getLong("unit_price_agorot")),
                DbValues.fromAgorot(row.getLong("line_total_agorot")));
    }
}

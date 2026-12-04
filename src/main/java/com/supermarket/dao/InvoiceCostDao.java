package com.supermarket.dao;

import com.supermarket.util.DbValues;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

public class InvoiceCostDao {

    public void insert(Connection c, long invoiceId, long productId, BigDecimal purchasePrice) throws SQLException {
        Sql.execute(c, "INSERT OR REPLACE INTO invoice_cost (invoice_id, product_id, purchase_price_agorot) VALUES (?, ?, ?)",
                invoiceId, productId, DbValues.toAgorot(purchasePrice));
    }

    public void deleteByInvoice(Connection c, long invoiceId) throws SQLException {
        Sql.execute(c, "DELETE FROM invoice_cost WHERE invoice_id = ?", invoiceId);
    }

    /** Product id to purchase price for one invoice. */
    public Map<Long, BigDecimal> forInvoice(Connection c, long invoiceId) throws SQLException {
        Map<Long, BigDecimal> result = new HashMap<>();
        for (var row : Sql.list(c, "SELECT product_id, purchase_price_agorot FROM invoice_cost WHERE invoice_id = ?",
                r -> new long[]{r.getLong("product_id"), r.getLong("purchase_price_agorot")}, invoiceId)) {
            result.put(row[0], DbValues.fromAgorot(row[1]));
        }
        return result;
    }

    /** True if the invoice has at least one cost row recorded. */
    public boolean hasCosts(Connection c, long invoiceId) throws SQLException {
        return Sql.one(c, "SELECT 1 FROM invoice_cost WHERE invoice_id = ? LIMIT 1",
                r -> true, invoiceId).isPresent();
    }
}

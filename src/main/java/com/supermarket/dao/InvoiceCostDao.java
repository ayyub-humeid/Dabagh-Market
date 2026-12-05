package com.supermarket.dao;

import com.supermarket.util.DbValues;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

public class InvoiceCostDao {

    /**
     * Records the cost only if this product has none on the invoice yet. An edit must never restate
     * the cost of goods already sold: that would move the profit of a day already reported.
     */
    public void insertIfAbsent(Connection c, long invoiceId, long productId, BigDecimal purchasePrice)
            throws SQLException {
        Sql.execute(c, "INSERT OR IGNORE INTO invoice_cost (invoice_id, product_id, purchase_price_agorot) "
                + "VALUES (?, ?, ?)", invoiceId, productId, DbValues.toAgorot(purchasePrice));
    }

    /** Drops the costs of products the invoice no longer has a line for. */
    public void keepOnly(Connection c, long invoiceId, java.util.Collection<Long> productIds) throws SQLException {
        StringBuilder keep = new StringBuilder();
        for (Long id : productIds) {
            keep.append(keep.isEmpty() ? "" : ",").append(id.longValue());
        }
        Sql.execute(c, "DELETE FROM invoice_cost WHERE invoice_id = ? AND product_id NOT IN ("
                + (keep.isEmpty() ? "0" : keep) + ")", invoiceId);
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

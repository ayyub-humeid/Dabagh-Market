package com.supermarket.dao;

import com.supermarket.model.Product;
import com.supermarket.util.DbValues;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class ProductDao {

    public long insert(Connection c, Product p) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO product (barcode, name, category_id, purchase_price_agorot,
                    sale_price_agorot, quantity_milli, unit)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                p.barcode(), p.name(), p.categoryId(), DbValues.toAgorot(p.purchasePrice()),
                DbValues.toAgorot(p.salePrice()), DbValues.toMilli(p.quantity()), p.unit());
    }

    /** Does not touch the quantity: stock changes only through adjustQuantity. */
    public void update(Connection c, Product p) throws SQLException {
        Sql.executeOne(c, """
                UPDATE product SET barcode = ?, name = ?, category_id = ?, purchase_price_agorot = ?,
                    sale_price_agorot = ?, unit = ?
                WHERE id = ?""",
                p.barcode(), p.name(), p.categoryId(), DbValues.toAgorot(p.purchasePrice()),
                DbValues.toAgorot(p.salePrice()), p.unit(), p.id());
    }

    public void adjustQuantity(Connection c, long productId, BigDecimal change) throws SQLException {
        Sql.executeOne(c, "UPDATE product SET quantity_milli = quantity_milli + ? WHERE id = ?",
                DbValues.toMilli(change), productId);
    }

    public void logAdjustment(Connection c, long productId, BigDecimal before, BigDecimal after, String reason,
                              java.time.LocalDateTime when) throws SQLException {
        Sql.insert(c, "INSERT INTO stock_adjustment (product_id, before_milli, after_milli, reason, date_time) "
                        + "VALUES (?, ?, ?, ?, ?)",
                productId, DbValues.toMilli(before), DbValues.toMilli(after), reason, when);
    }

    public void delete(Connection c, long id) throws SQLException {
        // A refused delete rolls this back with it.
        Sql.execute(c, "DELETE FROM stock_adjustment WHERE product_id = ?", id);
        Sql.executeOne(c, "DELETE FROM product WHERE id = ?", id);
    }

    public Optional<Product> findById(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT * FROM product WHERE id = ?", ProductDao::map, id);
    }

    public Optional<Product> findByBarcode(Connection c, String barcode) throws SQLException {
        return Sql.one(c, "SELECT * FROM product WHERE barcode = ?", ProductDao::map, barcode);
    }

    /** Empty text and null category mean "no filter". */
    public List<Product> search(Connection c, String text, Long categoryId) throws SQLException {
        String like = Sql.contains(text);
        return Sql.list(c, """
                SELECT * FROM product
                WHERE (name LIKE ? ESCAPE '\\' OR barcode LIKE ? ESCAPE '\\')
                    AND (? IS NULL OR category_id = ?)
                ORDER BY name""",
                ProductDao::map, like, like, categoryId, categoryId);
    }

    /** The products on the most active invoices first; never sold ones fill the remaining places by name. */
    public List<Product> mostSold(Connection c, int limit) throws SQLException {
        return Sql.list(c, """
                SELECT p.* FROM product p
                LEFT JOIN (SELECT l.product_id, COUNT(DISTINCT l.invoice_id) AS times
                           FROM invoice_line l JOIN invoice i ON i.id = l.invoice_id
                           WHERE i.status = 'active' AND i.id NOT IN (SELECT invoice_id FROM invoice_pending)
                           GROUP BY l.product_id) s ON s.product_id = p.id
                ORDER BY COALESCE(s.times, 0) DESC, p.name
                LIMIT ?""",
                ProductDao::map, limit);
    }

    private static Product map(ResultSet row) throws SQLException {
        return new Product(row.getLong("id"), row.getString("barcode"), row.getString("name"),
                Sql.nullableLong(row, "category_id"),
                DbValues.fromAgorot(row.getLong("purchase_price_agorot")),
                DbValues.fromAgorot(row.getLong("sale_price_agorot")),
                DbValues.fromMilli(row.getLong("quantity_milli")), row.getString("unit"));
    }
}

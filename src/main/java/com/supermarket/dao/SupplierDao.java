package com.supermarket.dao;

import com.supermarket.model.Supplier;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class SupplierDao {

    public long insert(Connection c, Supplier supplier) throws SQLException {
        return Sql.insert(c, "INSERT INTO supplier (name, phone, notes) VALUES (?, ?, ?)",
                supplier.name(), supplier.phone(), supplier.notes());
    }

    public void update(Connection c, Supplier supplier) throws SQLException {
        Sql.executeOne(c, "UPDATE supplier SET name = ?, phone = ?, notes = ? WHERE id = ?",
                supplier.name(), supplier.phone(), supplier.notes(), supplier.id());
    }

    public void delete(Connection c, long id) throws SQLException {
        Sql.executeOne(c, "DELETE FROM supplier WHERE id = ?", id);
    }

    public Optional<Supplier> findById(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT * FROM supplier WHERE id = ?", SupplierDao::map, id);
    }

    public List<Supplier> search(Connection c, String text) throws SQLException {
        String like = Sql.contains(text);
        return Sql.list(c, """
                SELECT * FROM supplier
                WHERE name LIKE ? ESCAPE '\\' OR phone LIKE ? ESCAPE '\\'
                ORDER BY name""",
                SupplierDao::map, like, like);
    }

    private static Supplier map(ResultSet row) throws SQLException {
        return new Supplier(row.getLong("id"), row.getString("name"), row.getString("phone"), row.getString("notes"));
    }
}

package com.supermarket.dao;

import com.supermarket.model.Customer;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class CustomerDao {

    public long insert(Connection c, Customer customer) throws SQLException {
        return Sql.insert(c, "INSERT INTO customer (name, phone, notes) VALUES (?, ?, ?)",
                customer.name(), customer.phone(), customer.notes());
    }

    public void update(Connection c, Customer customer) throws SQLException {
        Sql.executeOne(c, "UPDATE customer SET name = ?, phone = ?, notes = ? WHERE id = ?",
                customer.name(), customer.phone(), customer.notes(), customer.id());
    }

    public void delete(Connection c, long id) throws SQLException {
        Sql.executeOne(c, "DELETE FROM customer WHERE id = ?", id);
    }

    public Optional<Customer> findById(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT * FROM customer WHERE id = ?", CustomerDao::map, id);
    }

    public List<Customer> search(Connection c, String text) throws SQLException {
        String like = Sql.contains(text);
        return Sql.list(c, """
                SELECT * FROM customer
                WHERE name LIKE ? ESCAPE '\\' OR phone LIKE ? ESCAPE '\\'
                ORDER BY name""",
                CustomerDao::map, like, like);
    }

    private static Customer map(ResultSet row) throws SQLException {
        return new Customer(row.getLong("id"), row.getString("name"), row.getString("phone"), row.getString("notes"));
    }
}

package com.supermarket.dao;

import com.supermarket.model.Category;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class CategoryDao {

    public long insert(Connection c, Category category) throws SQLException {
        return Sql.insert(c, "INSERT INTO category (name) VALUES (?)", category.name());
    }

    public void update(Connection c, Category category) throws SQLException {
        Sql.executeOne(c, "UPDATE category SET name = ? WHERE id = ?", category.name(), category.id());
    }

    public void delete(Connection c, long id) throws SQLException {
        Sql.executeOne(c, "DELETE FROM category WHERE id = ?", id);
    }

    public Optional<Category> findById(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT * FROM category WHERE id = ?", CategoryDao::map, id);
    }

    public List<Category> findAll(Connection c) throws SQLException {
        return Sql.list(c, "SELECT * FROM category ORDER BY name", CategoryDao::map);
    }

    private static Category map(ResultSet row) throws SQLException {
        return new Category(row.getLong("id"), row.getString("name"));
    }
}

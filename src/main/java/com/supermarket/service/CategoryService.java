package com.supermarket.service;

import com.supermarket.dao.CategoryDao;
import com.supermarket.dao.ProductDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.Category;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public class CategoryService {

    private final DatabaseManager database;
    private final CategoryDao categories = new CategoryDao();
    private final ProductDao products = new ProductDao();

    public CategoryService(DatabaseManager database) {
        this.database = database;
    }

    public List<Category> findAll() throws SQLException {
        try (Connection c = database.getConnection()) {
            return categories.findAll(c);
        }
    }

    public void add(String name) throws SQLException {
        database.inTransaction(c -> categories.insert(c, new Category(0, validName(c, name, 0))));
    }

    public void rename(long id, String name) throws SQLException {
        database.inTransaction(c -> {
            categories.update(c, new Category(id, validName(c, name, id)));
            return null;
        });
    }

    public void delete(long id) throws SQLException {
        database.inTransaction(c -> {
            if (!products.search(c, "", id).isEmpty()) {
                throw new BusinessException("لا يمكن حذف تصنيف فيه منتجات.");
            }
            categories.delete(c, id);
            return null;
        });
    }

    private String validName(Connection c, String name, long ownId) throws SQLException {
        String trimmed = name.strip();
        if (trimmed.isEmpty()) {
            throw new BusinessException("اكتب اسم التصنيف.");
        }
        boolean taken = categories.findAll(c).stream()
                .anyMatch(other -> other.id() != ownId && other.name().equalsIgnoreCase(trimmed));
        if (taken) {
            throw new BusinessException("يوجد تصنيف بهذا الاسم.");
        }
        return trimmed;
    }
}

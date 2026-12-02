package com.supermarket.dao;

import com.supermarket.model.Account;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class AccountDao {

    public long insert(Connection c, Account a) throws SQLException {
        return Sql.insert(c, "INSERT INTO account (name, owner, notes) VALUES (?, ?, ?)",
                a.name(), a.owner(), a.notes());
    }

    public void update(Connection c, Account a) throws SQLException {
        Sql.executeOne(c, "UPDATE account SET name = ?, owner = ?, notes = ? WHERE id = ?",
                a.name(), a.owner(), a.notes(), a.id());
    }

    public void delete(Connection c, long id) throws SQLException {
        Sql.executeOne(c, "DELETE FROM account WHERE id = ?", id);
    }

    public Optional<Account> findById(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT * FROM account WHERE id = ?", AccountDao::map, id);
    }

    public List<Account> findAll(Connection c) throws SQLException {
        return Sql.list(c, "SELECT * FROM account ORDER BY owner, name", AccountDao::map);
    }

    private static Account map(ResultSet row) throws SQLException {
        return new Account(row.getLong("id"), row.getString("name"), row.getString("owner"), row.getString("notes"));
    }
}

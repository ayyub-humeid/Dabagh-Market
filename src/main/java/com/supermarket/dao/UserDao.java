package com.supermarket.dao;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

public class UserDao {

    public boolean any(Connection c) throws SQLException {
        return Sql.one(c, "SELECT 1 AS found FROM user LIMIT 1", row -> true).isPresent();
    }

    public Optional<String> username(Connection c) throws SQLException {
        return Sql.one(c, "SELECT username FROM user LIMIT 1", row -> row.getString("username"));
    }

    /** There is only the owner, so every row is theirs. */
    public void setPassword(Connection c, String passwordHash) throws SQLException {
        Sql.executeOne(c, "UPDATE user SET password_hash = ?", passwordHash);
    }

    public Optional<String> passwordHash(Connection c, String username) throws SQLException {
        return Sql.one(c, "SELECT password_hash FROM user WHERE username = ?",
                row -> row.getString("password_hash"), username);
    }

    public void insert(Connection c, String username, String passwordHash) throws SQLException {
        Sql.insert(c, "INSERT INTO user (username, password_hash) VALUES (?, ?)", username, passwordHash);
    }
}

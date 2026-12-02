package com.supermarket.dao;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

public class SettingsDao {

    public Optional<String> find(Connection c, String key) throws SQLException {
        return Sql.one(c, "SELECT value FROM app_settings WHERE key = ?", row -> row.getString(1), key);
    }

    public void save(Connection c, String key, String value) throws SQLException {
        Sql.execute(c, """
                INSERT INTO app_settings (key, value) VALUES (?, ?)
                ON CONFLICT (key) DO UPDATE SET value = excluded.value""",
                key, value);
    }
}

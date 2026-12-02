package com.supermarket.service;

import com.supermarket.dao.SettingsDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.util.Theme;

import java.sql.Connection;
import java.sql.SQLException;

public class SettingsService {

    private static final String THEME = "theme";

    private final DatabaseManager database;
    private final SettingsDao settings = new SettingsDao();

    public SettingsService(DatabaseManager database) {
        this.database = database;
    }

    public Theme loadTheme() throws SQLException {
        try (Connection c = database.getConnection()) {
            return settings.find(c, THEME).filter(Theme.DARK.name()::equals).isPresent() ? Theme.DARK : Theme.LIGHT;
        }
    }

    public void saveTheme(Theme theme) throws SQLException {
        database.inTransaction(c -> {
            settings.save(c, THEME, theme.name());
            return null;
        });
    }
}

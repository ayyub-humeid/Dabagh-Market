package com.supermarket.database;

import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.stream.Collectors;

public class DatabaseManager {

    @FunctionalInterface
    public interface TransactionWork<T> {
        T execute(Connection connection) throws SQLException;
    }

    private final Path databaseFile;

    public DatabaseManager(Path databaseFile) {
        this.databaseFile = databaseFile;
    }

    public static Path defaultDatabaseFile() {
        return Path.of(System.getProperty("user.home"), ".supermarket-pos", "supermarket.db");
    }

    public Path databaseFile() {
        return databaseFile;
    }

    public Connection getConnection() throws SQLException {
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(5000);
        // Take the write lock at the start, so a read-then-write transaction cannot fail halfway.
        config.setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE);
        return config.createConnection("jdbc:sqlite:" + databaseFile);
    }

    public <T> T inTransaction(TransactionWork<T> work) throws SQLException {
        try (Connection connection = getConnection()) {
            connection.setAutoCommit(false);
            boolean committed = false;
            try {
                T result = work.execute(connection);
                connection.commit();
                committed = true;
                return result;
            } finally {
                if (!committed) {
                    connection.rollback();
                }
            }
        }
    }

    public void initialize() throws SQLException, IOException {
        Files.createDirectories(databaseFile.toAbsolutePath().getParent());
        String schema = readSchema();
        inTransaction(connection -> {
            try (Statement statement = connection.createStatement()) {
                for (String sql : schema.split(";")) {
                    if (!sql.isBlank()) {
                        statement.execute(sql);
                    }
                }
            }
            return null;
        });
    }

    private String readSchema() throws IOException {
        try (InputStream in = DatabaseManager.class.getResourceAsStream("/db/schema.sql")) {
            if (in == null) {
                throw new IOException("Missing resource /db/schema.sql");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.startsWith("--"))
                    .collect(Collectors.joining("\n"));
        }
    }
}

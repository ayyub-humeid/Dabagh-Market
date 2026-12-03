package com.supermarket.service;

import com.supermarket.database.DatabaseManager;
import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class BackupService {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS");

    private final DatabaseManager database;

    public BackupService(DatabaseManager database) {
        this.database = database;
    }

    /** Writes a complete, consistent copy of the data into the folder and returns it. */
    public Path backup(Path folder) throws SQLException {
        Path file = folder.resolve("supermarket-" + LocalDateTime.now().format(STAMP) + ".db");
        try {
            write(file);
        } catch (SQLException e) {
            throw new BusinessException("تعذر حفظ النسخة. تأكد أن القرص موصول وفيه مساحة.");
        }
        return file;
    }

    /**
     * Replaces all current data with the backup. The data being replaced is first saved next to the
     * database, and that copy's path is returned. The application must be restarted afterwards.
     */
    public Path restore(Path backup) throws SQLException, IOException {
        Path current = database.databaseFile().toAbsolutePath();
        if (Files.isSameFile(backup, current)) {
            throw new BusinessException("هذا هو ملف البيانات الحالي، وليس نسخة احتياطية.");
        }
        verify(backup);
        Path safety = current.resolveSibling("before-restore-" + LocalDateTime.now().format(STAMP) + ".db");
        write(safety);
        // Copied beside the database first, so a failed copy leaves the current data untouched.
        Path incoming = current.resolveSibling("restoring.db");
        Files.copy(backup, incoming, StandardCopyOption.REPLACE_EXISTING);
        Files.move(incoming, current, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        database.initialize();
        return safety;
    }

    private void write(Path file) throws SQLException {
        try (Connection c = database.getConnection();
             PreparedStatement statement = c.prepareStatement("VACUUM INTO ?")) {
            statement.setString(1, file.toAbsolutePath().toString());
            statement.execute();
        }
    }

    private static void verify(Path file) {
        SQLiteConfig config = new SQLiteConfig();
        config.setReadOnly(true);
        try (Connection c = config.createConnection("jdbc:sqlite:" + file.toAbsolutePath());
             Statement statement = c.createStatement()) {
            try (var result = statement.executeQuery("PRAGMA integrity_check")) {
                if (!result.next() || !"ok".equals(result.getString(1))) {
                    throw new BusinessException("ملف النسخة تالف.");
                }
            }
            try (var result = statement.executeQuery("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' "
                    + "AND name IN ('product', 'invoice', 'customer', 'debt', 'debt_payment', 'user')")) {
                result.next();
                if (result.getInt(1) != 6) {
                    throw new BusinessException("هذا الملف ليس نسخة احتياطية لهذا البرنامج.");
                }
            }
        } catch (SQLException e) {
            throw new BusinessException("تعذرت قراءة الملف. اختر ملف نسخة احتياطية صحيحاً.");
        }
    }
}

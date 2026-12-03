package com.supermarket.service;

import com.supermarket.dao.SettingsDao;
import com.supermarket.dao.UserDao;
import com.supermarket.database.DatabaseManager;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Base64;
import java.util.Locale;

/** The single owner account. Only a salted PBKDF2 hash of the password is stored. */
public class LoginService {

    private static final int ITERATIONS = 600_000;
    private static final int MIN_PASSWORD = 4;
    private static final String RECOVERY = "recovery_hash";
    // No 0/O or 1/I, which are easy to confuse on paper.
    private static final String CODE_LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final DatabaseManager database;
    private final UserDao users = new UserDao();
    private final SettingsDao settings = new SettingsDao();

    public LoginService(DatabaseManager database) {
        this.database = database;
    }

    public boolean hasOwner() throws SQLException {
        try (Connection c = database.getConnection()) {
            return users.any(c);
        }
    }

    /** Returns the recovery code, which is shown once and never stored as text. */
    public String createOwner(String username, String password, String repeated) throws SQLException {
        String name = username.strip();
        if (name.isEmpty()) {
            throw new BusinessException("اكتب اسم المستخدم.");
        }
        check(password, repeated);
        String stored = seal(password);
        String code = randomCode();
        String sealedCode = seal(plain(code));
        database.inTransaction(c -> {
            if (users.any(c)) {
                throw new BusinessException("حساب المالك موجود.");
            }
            users.insert(c, name, stored);
            settings.save(c, RECOVERY, sealedCode);
            return null;
        });
        return code;
    }

    public boolean login(String username, String password) throws SQLException {
        try (Connection c = database.getConnection()) {
            return users.passwordHash(c, username.strip()).filter(stored -> matches(password, stored)).isPresent();
        }
    }

    public String ownerName() throws SQLException {
        try (Connection c = database.getConnection()) {
            return users.username(c).orElse("");
        }
    }

    public boolean hasRecoveryCode() throws SQLException {
        try (Connection c = database.getConnection()) {
            return settings.find(c, RECOVERY).isPresent();
        }
    }

    /** For an owner created before recovery codes existed. Call only after signing in. */
    public String newRecoveryCode() throws SQLException {
        String code = randomCode();
        String sealedCode = seal(plain(code));
        database.inTransaction(c -> {
            settings.save(c, RECOVERY, sealedCode);
            return null;
        });
        return code;
    }

    /** Replaces the password. The used code stops working and the new one is returned. */
    public String reset(String code, String password, String repeated) throws SQLException {
        check(password, repeated);
        String stored = seal(password);
        String next = randomCode();
        String sealedNext = seal(plain(next));
        database.inTransaction(c -> {
            if (settings.find(c, RECOVERY).filter(old -> matches(plain(code), old)).isEmpty()) {
                throw new BusinessException("رمز الاسترداد غير صحيح.");
            }
            users.setPassword(c, stored);
            settings.save(c, RECOVERY, sealedNext);
            return null;
        });
        return next;
    }

    private static void check(String password, String repeated) {
        if (password.length() < MIN_PASSWORD) {
            throw new BusinessException("كلمة المرور أربعة أحرف أو أرقام على الأقل.");
        }
        if (!password.equals(repeated)) {
            throw new BusinessException("كلمتا المرور غير متطابقتين.");
        }
    }

    private static String randomCode() {
        SecureRandom random = new SecureRandom();
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) {
                code.append('-');
            }
            code.append(CODE_LETTERS.charAt(random.nextInt(CODE_LETTERS.length())));
        }
        return code.toString();
    }

    /** Dashes, spaces and letter case do not matter when the code is typed back. */
    private static String plain(String code) {
        return code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    private static String seal(String secret) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return ITERATIONS + ":" + Base64.getEncoder().encodeToString(salt) + ":"
                + Base64.getEncoder().encodeToString(hash(secret, salt, ITERATIONS));
    }

    private static boolean matches(String secret, String stored) {
        String[] parts = stored.split(":");
        return MessageDigest.isEqual(Base64.getDecoder().decode(parts[2]),
                hash(secret, Base64.getDecoder().decode(parts[1]), Integer.parseInt(parts[0])));
    }

    private static byte[] hash(String password, byte[] salt, int iterations) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(new PBEKeySpec(password.toCharArray(), salt, iterations, 256))
                    .getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}

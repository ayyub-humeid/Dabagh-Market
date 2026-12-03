package com.supermarket.service;

import com.supermarket.dao.AccountDao;
import com.supermarket.dao.AccountMovementDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.Account;
import com.supermarket.model.Movement;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

public class AccountService {

    private final DatabaseManager database;
    private final AccountDao accounts = new AccountDao();
    private final AccountMovementDao movements = new AccountMovementDao();

    public AccountService(DatabaseManager database) {
        this.database = database;
    }

    public List<Account> all() throws SQLException {
        try (Connection c = database.getConnection()) {
            return accounts.findAll(c);
        }
    }

    /** id 0 adds a new account. */
    public void save(long id, String name, String owner, String notes) throws SQLException {
        String accountName = name.strip();
        String accountOwner = owner.strip();
        if (accountName.isEmpty() || accountOwner.isEmpty()) {
            throw new BusinessException("اكتب اسم الحساب واسم صاحبه.");
        }
        database.inTransaction(c -> {
            if (accounts.findAll(c).stream().anyMatch(a -> a.id() != id && a.name().equals(accountName)
                    && a.owner().equals(accountOwner))) {
                throw new BusinessException("هذا الحساب موجود.");
            }
            Account account = new Account(id, accountName, accountOwner, Checks.optional(notes));
            if (id == 0) {
                accounts.insert(c, account);
            } else {
                accounts.update(c, account);
            }
            return null;
        });
    }

    /** An account with any transaction stays. */
    public void delete(long id) throws SQLException {
        try {
            database.inTransaction(c -> {
                accounts.delete(c, id);
                return null;
            });
        } catch (SQLException e) {
            if (String.valueOf(e.getMessage()).contains("FOREIGN KEY")) {
                throw new BusinessException("لا يمكن حذف حساب له حركات.");
            }
            throw e;
        }
    }

    /** Both days are included; null means no limit. */
    public List<Movement> movements(long accountId, LocalDate from, LocalDate to) throws SQLException {
        try (Connection c = database.getConnection()) {
            return movements.find(c, accountId, from == null ? null : from.atStartOfDay(),
                    to == null ? null : to.plusDays(1).atStartOfDay());
        }
    }
}

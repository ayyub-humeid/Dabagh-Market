package com.supermarket.service;

import com.supermarket.dao.ExpenseDao;
import com.supermarket.dao.HistoryDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.Expense;
import com.supermarket.model.History;
import com.supermarket.model.HistoryAction;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

public class ExpenseService {

    private final DatabaseManager database;
    private final ExpenseDao expenses = new ExpenseDao();
    private final HistoryDao history = new HistoryDao();

    public ExpenseService(DatabaseManager database) {
        this.database = database;
    }

    /** Both days are included; a null filter is ignored. Newest first. */
    public List<Expense> search(LocalDate from, LocalDate to, String category) throws SQLException {
        try (Connection c = database.getConnection()) {
            return expenses.search(c, from == null ? null : from.atStartOfDay(),
                    to == null ? null : to.plusDays(1).atStartOfDay(), category);
        }
    }

    public List<String> categories() throws SQLException {
        return search(null, null, null).stream().map(Expense::category).distinct().sorted().toList();
    }

    /** id 0 adds a new expense. An edit keeps the old values in history. */
    public void save(long id, BigDecimal amount, String category, LocalDate date, String notes) throws SQLException {
        Checks.money(amount, false, "مبلغ المصروف غير صحيح.");
        if (category == null || category.isBlank()) {
            throw new BusinessException("اكتب نوع المصروف.");
        }
        if (date == null || date.isAfter(LocalDate.now())) {
            throw new BusinessException("التاريخ غير صحيح.");
        }
        database.inTransaction(c -> {
            LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
            LocalTime time = now.toLocalTime();
            if (id != 0) {
                Expense old = existing(c, id);
                time = old.dateTime().toLocalTime();
                history.insert(c, new History(0, "expense", id, HistoryAction.EDIT, old.toString(), null, now));
            }
            Expense expense = new Expense(id, amount, category.strip(), date.atTime(time), Checks.optional(notes));
            if (id == 0) {
                expenses.insert(c, expense);
            } else {
                expenses.update(c, expense);
            }
            return null;
        });
    }

    public void delete(long id) throws SQLException {
        database.inTransaction(c -> {
            history.insert(c, new History(0, "expense", id, HistoryAction.DELETE, existing(c, id).toString(), null,
                    LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)));
            expenses.delete(c, id);
            return null;
        });
    }

    private Expense existing(Connection c, long id) throws SQLException {
        return expenses.findById(c, id).orElseThrow(() -> new BusinessException("المصروف غير موجود."));
    }
}

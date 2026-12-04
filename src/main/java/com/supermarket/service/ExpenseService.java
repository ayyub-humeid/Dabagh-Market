package com.supermarket.service;

import com.supermarket.dao.ExpenseDao;
import com.supermarket.dao.HistoryDao;
import com.supermarket.dao.MonthlyExpenseDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.Expense;
import com.supermarket.model.History;
import com.supermarket.model.HistoryAction;
import com.supermarket.model.MonthlyExpense;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

public class ExpenseService {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy-MM");

    /** A monthly template with the current month's state: paid or not, and the expense if paid. */
    public record Recurring(MonthlyExpense template, boolean paidThisMonth, Expense payment) {
    }

    private final DatabaseManager database;
    private final ExpenseDao expenses = new ExpenseDao();
    private final MonthlyExpenseDao monthly = new MonthlyExpenseDao();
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
            Expense expense = new Expense(id, amount, category.strip(), date.atTime(time), Checks.optional(notes),
                    null);
            if (id == 0) {
                expenses.insert(c, expense);
            } else {
                expenses.update(c, expense);
            }
            return null;
        });
    }

    /** All monthly templates, newest active first. */
    public List<MonthlyExpense> monthlyTemplates() throws SQLException {
        try (Connection c = database.getConnection()) {
            return monthly.all(c);
        }
    }

    /** Monthly templates with this month's state, active ones first. */
    public List<Recurring> monthlyThisMonth() throws SQLException {
        String month = YearMonth.now().format(MONTH);
        try (Connection c = database.getConnection()) {
            List<Recurring> result = new ArrayList<>();
            for (MonthlyExpense template : monthly.all(c)) {
                Expense paid = null;
                for (Expense e : expenses.search(c, YearMonth.now().atDay(1).atStartOfDay(),
                        YearMonth.now().atEndOfMonth().plusDays(1).atStartOfDay(), null)) {
                    if (e.monthlyTemplateId() != null && e.monthlyTemplateId() == template.id()) {
                        paid = e;
                        break;
                    }
                }
                result.add(new Recurring(template, paid != null, paid));
            }
            return result;
        }
    }

    /** Due but unpaid monthly expenses whose day-of-month has arrived. */
    public List<Recurring> dueNow() throws SQLException {
        int today = LocalDate.now().getDayOfMonth();
        return monthlyThisMonth().stream()
                .filter(r -> r.template().active() && !r.paidThisMonth() && r.template().dayOfMonth() <= today)
                .toList();
    }

    public void saveTemplate(long id, String category, BigDecimal amount, int dayOfMonth, boolean active,
                             String notes) throws SQLException {
        Checks.money(amount, false, "المبلغ غير صحيح.");
        if (category == null || category.isBlank()) {
            throw new BusinessException("اكتب نوع المصروف.");
        }
        if (dayOfMonth < 1 || dayOfMonth > 28) {
            throw new BusinessException("اليوم من الشهر بين 1 و 28.");
        }
        MonthlyExpense template = new MonthlyExpense(id, category.strip(), amount, dayOfMonth, active,
                Checks.optional(notes));
        database.inTransaction(c -> {
            if (id == 0) {
                monthly.insert(c, template);
            } else {
                monthly.update(c, template);
            }
            return null;
        });
    }

    public void deleteTemplate(long id) throws SQLException {
        try {
            database.inTransaction(c -> {
                monthly.delete(c, id);
                return null;
            });
        } catch (SQLException e) {
            // The link rows reference the template.
            if (String.valueOf(e.getMessage()).contains("FOREIGN KEY")) {
                throw new BusinessException("لا يمكن حذف قالب دُفع عليه من قبل. يمكنك إيقافه بدلاً من ذلك.");
            }
            throw e;
        }
    }

    /** Pays a monthly template for the current month: records the expense and links it to the template. */
    public void payMonthly(long templateId) throws SQLException {
        String month = YearMonth.now().format(MONTH);
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        database.inTransaction(c -> {
            MonthlyExpense template = monthly.findById(c, templateId)
                    .orElseThrow(() -> new BusinessException("القالب غير موجود."));
            if (monthly.paidIn(c, templateId, month)) {
                throw new BusinessException("دُفع هذا الشهر بالفعل.");
            }
            long expenseId = expenses.insert(c, new Expense(0, template.amount(), template.category(), now,
                    template.notes(), templateId));
            monthly.linkPayment(c, expenseId, templateId, month);
            return null;
        });
    }

    public void delete(long id) throws SQLException {
        database.inTransaction(c -> {
            history.insert(c, new History(0, "expense", id, HistoryAction.DELETE, existing(c, id).toString(), null,
                    LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)));
            monthly.unlink(c, id);
            expenses.delete(c, id);
            return null;
        });
    }

    private Expense existing(Connection c, long id) throws SQLException {
        return expenses.findById(c, id).orElseThrow(() -> new BusinessException("المصروف غير موجود."));
    }
}

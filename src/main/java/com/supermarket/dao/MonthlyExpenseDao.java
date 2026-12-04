package com.supermarket.dao;

import com.supermarket.model.MonthlyExpense;
import com.supermarket.util.DbValues;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class MonthlyExpenseDao {

    public long insert(Connection c, MonthlyExpense m) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO monthly_expense (category, amount_agorot, day_of_month, active, notes)
                VALUES (?, ?, ?, ?, ?)""",
                m.category(), DbValues.toAgorot(m.amount()), m.dayOfMonth(), m.active() ? 1 : 0, m.notes());
    }

    public void update(Connection c, MonthlyExpense m) throws SQLException {
        Sql.executeOne(c, """
                UPDATE monthly_expense SET category = ?, amount_agorot = ?, day_of_month = ?, active = ?, notes = ?
                WHERE id = ?""",
                m.category(), DbValues.toAgorot(m.amount()), m.dayOfMonth(), m.active() ? 1 : 0, m.notes(), m.id());
    }

    public void delete(Connection c, long id) throws SQLException {
        Sql.executeOne(c, "DELETE FROM monthly_expense WHERE id = ?", id);
    }

    public Optional<MonthlyExpense> findById(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT * FROM monthly_expense WHERE id = ?", MonthlyExpenseDao::map, id);
    }

    /** Active templates first, ordered by day-of-month. */
    public List<MonthlyExpense> all(Connection c) throws SQLException {
        return Sql.list(c, "SELECT * FROM monthly_expense ORDER BY active DESC, day_of_month, category",
                MonthlyExpenseDao::map);
    }

    /** Was this template paid for the given YYYY-MM month? */
    public boolean paidIn(Connection c, long templateId, String month) throws SQLException {
        return Sql.one(c, "SELECT 1 FROM expense_monthly WHERE template_id = ? AND month = ?",
                row -> true, templateId, month).isPresent();
    }

    public void linkPayment(Connection c, long expenseId, long templateId, String month) throws SQLException {
        Sql.execute(c, "INSERT INTO expense_monthly (expense_id, template_id, month) VALUES (?, ?, ?)",
                expenseId, templateId, month);
    }

    public void unlink(Connection c, long expenseId) throws SQLException {
        Sql.execute(c, "DELETE FROM expense_monthly WHERE expense_id = ?", expenseId);
    }

    private static MonthlyExpense map(ResultSet row) throws SQLException {
        return new MonthlyExpense(row.getLong("id"), row.getString("category"),
                DbValues.fromAgorot(row.getLong("amount_agorot")), row.getInt("day_of_month"),
                row.getInt("active") == 1, row.getString("notes"));
    }
}

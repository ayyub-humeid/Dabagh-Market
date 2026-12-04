package com.supermarket.dao;

import com.supermarket.model.Expense;
import com.supermarket.util.DbValues;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public class ExpenseDao {

    public long insert(Connection c, Expense e) throws SQLException {
        return Sql.insert(c, "INSERT INTO expense (amount_agorot, category, date_time, notes) VALUES (?, ?, ?, ?)",
                DbValues.toAgorot(e.amount()), e.category(), e.dateTime(), e.notes());
    }

    public void update(Connection c, Expense e) throws SQLException {
        Sql.executeOne(c, "UPDATE expense SET amount_agorot = ?, category = ?, date_time = ?, notes = ? WHERE id = ?",
                DbValues.toAgorot(e.amount()), e.category(), e.dateTime(), e.notes(), e.id());
    }

    public void delete(Connection c, long id) throws SQLException {
        Sql.executeOne(c, "DELETE FROM expense WHERE id = ?", id);
    }

    public Optional<Expense> findById(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT e.*, m.template_id AS monthly_template_id FROM expense e "
                + "LEFT JOIN expense_monthly m ON m.expense_id = e.id WHERE e.id = ?", ExpenseDao::map, id);
    }

    /** "from" is inclusive, "to" is exclusive. A null filter is ignored. */
    public List<Expense> search(Connection c, LocalDateTime from, LocalDateTime to, String category)
            throws SQLException {
        return Sql.list(c, """
                SELECT e.*, m.template_id AS monthly_template_id FROM expense e
                LEFT JOIN expense_monthly m ON m.expense_id = e.id
                WHERE (? IS NULL OR e.date_time >= ?) AND (? IS NULL OR e.date_time < ?)
                    AND (? IS NULL OR e.category = ?)
                ORDER BY e.date_time DESC, e.id DESC""",
                ExpenseDao::map, from, from, to, to, category, category);
    }

    private static Expense map(ResultSet row) throws SQLException {
        return new Expense(row.getLong("id"), DbValues.fromAgorot(row.getLong("amount_agorot")),
                row.getString("category"), DbValues.toDateTime(row.getString("date_time")), row.getString("notes"),
                Sql.nullableLong(row, "monthly_template_id"));
    }
}

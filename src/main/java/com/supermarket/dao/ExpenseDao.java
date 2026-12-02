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
        return Sql.one(c, "SELECT * FROM expense WHERE id = ?", ExpenseDao::map, id);
    }

    /** "from" is inclusive, "to" is exclusive. A null filter is ignored. */
    public List<Expense> search(Connection c, LocalDateTime from, LocalDateTime to, String category)
            throws SQLException {
        return Sql.list(c, """
                SELECT * FROM expense
                WHERE (? IS NULL OR date_time >= ?) AND (? IS NULL OR date_time < ?)
                    AND (? IS NULL OR category = ?)
                ORDER BY date_time DESC, id DESC""",
                ExpenseDao::map, from, from, to, to, category, category);
    }

    private static Expense map(ResultSet row) throws SQLException {
        return new Expense(row.getLong("id"), DbValues.fromAgorot(row.getLong("amount_agorot")),
                row.getString("category"), DbValues.toDateTime(row.getString("date_time")), row.getString("notes"));
    }
}

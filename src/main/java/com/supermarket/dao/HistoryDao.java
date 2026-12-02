package com.supermarket.dao;

import com.supermarket.model.History;
import com.supermarket.model.HistoryAction;
import com.supermarket.util.DbValues;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** History is append-only. */
public class HistoryDao {

    public long insert(Connection c, History h) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO history (table_name, record_id, action, old_values, new_values, date_time)
                VALUES (?, ?, ?, ?, ?, ?)""",
                h.tableName(), h.recordId(), h.action().dbValue(), h.oldValues(), h.newValues(), h.dateTime());
    }

    public List<History> findByRecord(Connection c, String tableName, long recordId) throws SQLException {
        return Sql.list(c, "SELECT * FROM history WHERE table_name = ? AND record_id = ? ORDER BY date_time, id",
                HistoryDao::map, tableName, recordId);
    }

    private static History map(ResultSet row) throws SQLException {
        return new History(row.getLong("id"), row.getString("table_name"), row.getLong("record_id"),
                HistoryAction.fromDb(row.getString("action")), row.getString("old_values"),
                row.getString("new_values"), DbValues.toDateTime(row.getString("date_time")));
    }
}

package com.supermarket.dao;

import com.supermarket.model.Debt;
import com.supermarket.model.RecordStatus;
import com.supermarket.util.DbValues;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Debts are never removed from the database: cancel and delete only change the status. */
public class DebtDao {

    public long insert(Connection c, Debt d) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO debt (customer_id, invoice_id, amount_agorot, date_time, description, status)
                VALUES (?, ?, ?, ?, ?, ?)""",
                d.customerId(), d.invoiceId(), DbValues.toAgorot(d.amount()), d.dateTime(), d.description(),
                d.status().dbValue());
    }

    public void update(Connection c, Debt d) throws SQLException {
        Sql.executeOne(c, """
                UPDATE debt SET customer_id = ?, amount_agorot = ?, date_time = ?, description = ?
                WHERE id = ?""",
                d.customerId(), DbValues.toAgorot(d.amount()), d.dateTime(), d.description(), d.id());
    }

    public void setStatus(Connection c, long id, RecordStatus status) throws SQLException {
        Sql.executeOne(c, "UPDATE debt SET status = ? WHERE id = ?", status.dbValue(), id);
    }

    public Optional<Debt> findById(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT * FROM debt WHERE id = ?", DebtDao::map, id);
    }

    public Optional<Debt> findActiveByInvoice(Connection c, long invoiceId) throws SQLException {
        return Sql.one(c, "SELECT * FROM debt WHERE invoice_id = ? AND status = 'active'", DebtDao::map, invoiceId);
    }

    /** Includes cancelled and deleted debts; check the status before summing. */
    public List<Debt> findByCustomer(Connection c, long customerId) throws SQLException {
        return Sql.list(c, "SELECT * FROM debt WHERE customer_id = ? ORDER BY date_time, id",
                DebtDao::map, customerId);
    }

    private static Debt map(ResultSet row) throws SQLException {
        return new Debt(row.getLong("id"), row.getLong("customer_id"), Sql.nullableLong(row, "invoice_id"),
                DbValues.fromAgorot(row.getLong("amount_agorot")), DbValues.toDateTime(row.getString("date_time")),
                row.getString("description"), RecordStatus.fromDb(row.getString("status")));
    }
}

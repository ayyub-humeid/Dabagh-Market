package com.supermarket.dao;

import com.supermarket.model.DebtPayment;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.PaymentStatus;
import com.supermarket.util.DbValues;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class DebtPaymentDao {

    public long insert(Connection c, DebtPayment p) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO debt_payment (customer_id, debt_id, amount_agorot, method, account_id, date_time,
                    reference, notes, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                p.customerId(), p.debtId(), DbValues.toAgorot(p.amount()), p.method().dbValue(), p.accountId(),
                p.dateTime(), p.reference(), p.notes(), p.status().dbValue());
    }

    public void setStatus(Connection c, long id, PaymentStatus status) throws SQLException {
        Sql.executeOne(c, "UPDATE debt_payment SET status = ? WHERE id = ?", status.dbValue(), id);
    }

    public Optional<DebtPayment> findById(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT * FROM debt_payment WHERE id = ?", DebtPaymentDao::map, id);
    }

    /** Includes corrected payments; check the status before summing. */
    public List<DebtPayment> findByCustomer(Connection c, long customerId) throws SQLException {
        return Sql.list(c, "SELECT * FROM debt_payment WHERE customer_id = ? ORDER BY date_time, id",
                DebtPaymentDao::map, customerId);
    }

    private static DebtPayment map(ResultSet row) throws SQLException {
        return new DebtPayment(row.getLong("id"), row.getLong("customer_id"), Sql.nullableLong(row, "debt_id"),
                DbValues.fromAgorot(row.getLong("amount_agorot")), PaymentMethod.fromDb(row.getString("method")),
                Sql.nullableLong(row, "account_id"), DbValues.toDateTime(row.getString("date_time")),
                row.getString("reference"), row.getString("notes"), PaymentStatus.fromDb(row.getString("status")));
    }
}

package com.supermarket.dao;

import com.supermarket.model.PaymentMethod;
import com.supermarket.model.Refund;
import com.supermarket.model.RefundSource;
import com.supermarket.util.DbValues;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public class RefundDao {

    public long insert(Connection c, Refund r) throws SQLException {
        return Sql.insert(c, """
                INSERT INTO refund (source_type, source_id, customer_id, amount_agorot, method, account_id,
                    date_time, reference, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                r.sourceType().dbValue(), r.sourceId(), r.customerId(), DbValues.toAgorot(r.amount()),
                r.method().dbValue(), r.accountId(), r.dateTime(), r.reference(), r.notes());
    }

    public List<Refund> findBySource(Connection c, RefundSource source, long sourceId) throws SQLException {
        return Sql.list(c, "SELECT * FROM refund WHERE source_type = ? AND source_id = ? ORDER BY date_time, id",
                RefundDao::map, source.dbValue(), sourceId);
    }

    public List<Refund> findByCustomer(Connection c, long customerId) throws SQLException {
        return Sql.list(c, "SELECT * FROM refund WHERE customer_id = ? ORDER BY date_time, id",
                RefundDao::map, customerId);
    }

    private static Refund map(ResultSet row) throws SQLException {
        return new Refund(row.getLong("id"), RefundSource.fromDb(row.getString("source_type")),
                row.getLong("source_id"), Sql.nullableLong(row, "customer_id"),
                DbValues.fromAgorot(row.getLong("amount_agorot")), PaymentMethod.fromDb(row.getString("method")),
                Sql.nullableLong(row, "account_id"), DbValues.toDateTime(row.getString("date_time")),
                row.getString("reference"), row.getString("notes"));
    }
}

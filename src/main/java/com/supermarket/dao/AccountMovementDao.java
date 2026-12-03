package com.supermarket.dao;

import com.supermarket.model.Movement;
import com.supermarket.util.DbValues;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Everything that went through one account, read from where each payment is stored, so nothing is
 * counted twice. Payments of cancelled invoices stay in, next to the refund that gave them back.
 * Corrected payments are left out: that money never arrived.
 */
public class AccountMovementDao {

    /** "from" is inclusive, "to" is exclusive. A null filter is ignored. Newest first. */
    public List<Movement> find(Connection c, long accountId, LocalDateTime from, LocalDateTime to)
            throws SQLException {
        return Sql.list(c, """
                SELECT * FROM (
                    SELECT p.date_time, 'بيع' AS type, 'فاتورة رقم ' || i.invoice_number
                        || COALESCE(' - ' || cu.name, '') AS details, p.amount_agorot AS amount, p.account_id
                    FROM invoice_payment p JOIN invoice i ON i.id = p.invoice_id
                        LEFT JOIN customer cu ON cu.id = i.customer_id
                    WHERE p.status = 'active'
                    UNION ALL
                    SELECT p.date_time, 'تحصيل دين', cu.name, p.amount_agorot, p.account_id
                    FROM debt_payment p JOIN customer cu ON cu.id = p.customer_id
                    WHERE p.status = 'active'
                    UNION ALL
                    SELECT r.date_time, 'إرجاع لزبون', TRIM(COALESCE(cu.name, '') || ' ' || COALESCE(r.notes, '')),
                        -r.amount_agorot, r.account_id
                    FROM refund r LEFT JOIN customer cu ON cu.id = r.customer_id
                    UNION ALL
                    SELECT p.date_time, 'دفع لمورد', s.name || ' - فاتورة شراء رقم ' || i.invoice_number,
                        -p.amount_agorot, p.account_id
                    FROM purchase_payment p JOIN purchase_invoice i ON i.id = p.purchase_invoice_id
                        JOIN supplier s ON s.id = i.supplier_id
                    UNION ALL
                    SELECT r.date_time, 'إرجاع من مورد', s.name || ' - فاتورة شراء رقم ' || i.invoice_number,
                        r.amount_agorot, r.account_id
                    FROM purchase_return r JOIN purchase_invoice i ON i.id = r.purchase_invoice_id
                        JOIN supplier s ON s.id = i.supplier_id
                )
                WHERE account_id = ? AND (? IS NULL OR date_time >= ?) AND (? IS NULL OR date_time < ?)
                ORDER BY date_time DESC""",
                row -> new Movement(DbValues.toDateTime(row.getString("date_time")), row.getString("type"),
                        row.getString("details"), DbValues.fromAgorot(row.getLong("amount"))),
                accountId, from, from, to, to);
    }
}

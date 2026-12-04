package com.supermarket.service;

import com.supermarket.dao.SalesDraftDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.InvoiceLine;
import com.supermarket.model.SalesDraft;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * Drafts hold the in-progress baskets on the sales screen: a tab that survives a crash or a close.
 * Every change on a draft is written straight through, so the owner never loses typed work.
 */
public class SalesDraftService {

    private final DatabaseManager database;
    private final SalesDraftDao drafts = new SalesDraftDao();

    public SalesDraftService(DatabaseManager database) {
        this.database = database;
    }

    public List<SalesDraft> all() throws SQLException {
        try (Connection c = database.getConnection()) {
            return drafts.all(c);
        }
    }

    public Optional<SalesDraft> find(long id) throws SQLException {
        try (Connection c = database.getConnection()) {
            return drafts.findById(c, id);
        }
    }

    public long createEmpty(int tabOrder, Long targetInvoiceId) throws SQLException {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        return database.inTransaction(c -> drafts.insert(c, new SalesDraft(0, null, BigDecimal.ZERO,
                BigDecimal.ZERO, null, "electronic", false, targetInvoiceId, tabOrder, now, List.of())));
    }

    /** Replaces the whole draft: header fields and all its lines. */
    public void save(long id, Long customerId, BigDecimal cash, BigDecimal electronic, Long accountId,
                     String paymentMethod, boolean creditMode, List<InvoiceLine> lines) throws SQLException {
        database.inTransaction(c -> {
            drafts.updateHeader(c, id, customerId, cash, electronic, accountId, paymentMethod, creditMode);
            drafts.deleteLines(c, id);
            for (InvoiceLine line : lines) {
                drafts.insertLine(c, id, line);
            }
            return null;
        });
    }

    public void delete(long id) throws SQLException {
        database.inTransaction(c -> {
            drafts.delete(c, id);
            return null;
        });
    }

    public void reorder(List<Long> ids) throws SQLException {
        database.inTransaction(c -> {
            for (int i = 0; i < ids.size(); i++) {
                drafts.updateOrder(c, ids.get(i), i);
            }
            return null;
        });
    }
}

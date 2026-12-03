package com.supermarket.service;

import com.supermarket.dao.AccountDao;
import com.supermarket.dao.CustomerDao;
import com.supermarket.dao.DebtDao;
import com.supermarket.dao.HistoryDao;
import com.supermarket.dao.RefundDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.Account;
import com.supermarket.model.Customer;
import com.supermarket.model.Debt;
import com.supermarket.model.History;
import com.supermarket.model.HistoryAction;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.RecordStatus;
import com.supermarket.model.Refund;
import com.supermarket.model.RefundSource;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Debts typed in directly, without an invoice: old balances and agreed amounts. */
public class DebtService {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000");

    /** How money given back to a customer is paid. */
    public record RefundBy(PaymentMethod method, Long accountId) {
    }

    private final DatabaseManager database;
    private final DebtDao debts = new DebtDao();
    private final CustomerDao customerDao = new CustomerDao();
    private final HistoryDao history = new HistoryDao();
    private final RefundDao refunds = new RefundDao();
    private final AccountDao accounts = new AccountDao();
    private final CustomerService customers;

    public DebtService(DatabaseManager database) {
        this.database = database;
        this.customers = new CustomerService(database);
    }

    /** Active debts, oldest first, including those that came from invoices. */
    public List<Debt> debtsOf(long customerId) throws SQLException {
        try (Connection c = database.getConnection()) {
            return debts.findByCustomer(c, customerId).stream()
                    .filter(debt -> debt.status() == RecordStatus.ACTIVE)
                    .toList();
        }
    }

    /** A debt together with who owes it. */
    public record Entry(Debt debt, Customer customer) {
    }

    /** Every customer's active debts, newest first. */
    public List<Entry> all() throws SQLException {
        try (Connection c = database.getConnection()) {
            List<Entry> result = new ArrayList<>();
            for (Customer customer : customerDao.search(c, "")) {
                for (Debt debt : debts.findByCustomer(c, customer.id())) {
                    if (debt.status() == RecordStatus.ACTIVE) {
                        result.add(new Entry(debt, customer));
                    }
                }
            }
            result.sort(Comparator.comparing((Entry entry) -> entry.debt().dateTime()).reversed());
            return result;
        }
    }

    public BigDecimal balance(long customerId) throws SQLException {
        try (Connection c = database.getConnection()) {
            return customers.balance(c, customerId);
        }
    }

    public List<Account> accounts() throws SQLException {
        try (Connection c = database.getConnection()) {
            return accounts.findAll(c);
        }
    }

    public void add(long customerId, BigDecimal amount, LocalDate date, String description) throws SQLException {
        check(amount, date);
        database.inTransaction(c -> debts.insert(c, new Debt(0, customerId, null, amount,
                date.atTime(LocalTime.now().truncatedTo(ChronoUnit.SECONDS)), clean(description),
                RecordStatus.ACTIVE)));
    }

    /**
     * What must be given back if this debt became newAmount (zero for a delete): only the part of
     * the customer's payments that would then exceed all their debts.
     */
    public BigDecimal refundNeeded(long debtId, BigDecimal newAmount) throws SQLException {
        try (Connection c = database.getConnection()) {
            Debt debt = directDebt(c, debtId);
            return customers.balance(c, debt.customerId()).subtract(debt.amount()).add(newAmount)
                    .negate().max(BigDecimal.ZERO);
        }
    }

    public void edit(long debtId, BigDecimal amount, LocalDate date, String description, RefundBy refundBy)
            throws SQLException {
        check(amount, date);
        database.inTransaction(c -> {
            Debt old = directDebt(c, debtId);
            LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
            history.insert(c, new History(0, "debt", debtId, HistoryAction.EDIT, old.toString(), null, now));
            debts.update(c, new Debt(debtId, old.customerId(), null, amount,
                    date.atTime(old.dateTime().toLocalTime()), clean(description), RecordStatus.ACTIVE));
            giveBack(c, old, refundBy, now);
            return null;
        });
    }

    public void delete(long debtId, RefundBy refundBy) throws SQLException {
        database.inTransaction(c -> {
            Debt old = directDebt(c, debtId);
            LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
            history.insert(c, new History(0, "debt", debtId, HistoryAction.DELETE, old.toString(), null, now));
            debts.setStatus(c, debtId, RecordStatus.DELETED);
            giveBack(c, old, refundBy, now);
            return null;
        });
    }

    /** Runs after the change, so a negative balance is exactly what is owed back. */
    private void giveBack(Connection c, Debt debt, RefundBy refundBy, LocalDateTime now) throws SQLException {
        BigDecimal refund = customers.balance(c, debt.customerId()).negate();
        if (refund.signum() <= 0) {
            return;
        }
        if (refundBy == null) {
            throw new BusinessException("يجب تحديد طريقة إرجاع المبلغ للزبون.");
        }
        if (refundBy.method() == PaymentMethod.ELECTRONIC && refundBy.accountId() == null) {
            throw new BusinessException("اختر الحساب الذي خرج منه المبلغ.");
        }
        refunds.insert(c, new Refund(0, RefundSource.DEBT, debt.id(), debt.customerId(), refund, refundBy.method(),
                refundBy.method() == PaymentMethod.ELECTRONIC ? refundBy.accountId() : null, now, null, null));
    }

    private Debt directDebt(Connection c, long debtId) throws SQLException {
        Debt debt = debts.findById(c, debtId)
                .filter(found -> found.status() == RecordStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException("الدين غير موجود."));
        if (debt.invoiceId() != null) {
            throw new BusinessException("هذا دين فاتورة. عدّله من صفحة الفواتير.");
        }
        return debt;
    }

    private static void check(BigDecimal amount, LocalDate date) {
        if (amount.signum() <= 0 || amount.compareTo(MAX_AMOUNT) > 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new BusinessException("مبلغ الدين غير صحيح.");
        }
        if (date == null || date.isAfter(LocalDate.now())) {
            throw new BusinessException("تاريخ الدين غير صحيح.");
        }
    }

    private static String clean(String text) {
        return text.isBlank() ? null : text.strip();
    }
}

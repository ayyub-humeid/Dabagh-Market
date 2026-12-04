package com.supermarket.service;

import com.supermarket.dao.AccountDao;
import com.supermarket.dao.CustomerDao;
import com.supermarket.dao.DebtDao;
import com.supermarket.dao.HistoryDao;
import com.supermarket.dao.RefundDao;
import com.supermarket.dao.DebtPaymentDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.Account;
import com.supermarket.model.Customer;
import com.supermarket.model.Debt;
import com.supermarket.model.History;
import com.supermarket.model.HistoryAction;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.RecordStatus;
import com.supermarket.model.DebtPayment;
import com.supermarket.model.PaymentStatus;
import com.supermarket.model.Refund;
import com.supermarket.model.RefundSource;
import com.supermarket.util.DbValues;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
    private final DebtPaymentDao payments = new DebtPaymentDao();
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
            customers.giveBackExcess(c, old.customerId(), old.id(), refundBy, now);
            return null;
        });
    }

    public void delete(long debtId, RefundBy refundBy) throws SQLException {
        database.inTransaction(c -> {
            Debt old = directDebt(c, debtId);
            LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
            history.insert(c, new History(0, "debt", debtId, HistoryAction.DELETE, old.toString(), null, now));
            debts.setStatus(c, debtId, RecordStatus.DELETED);
            customers.giveBackExcess(c, old.customerId(), old.id(), refundBy, now);
            return null;
        });
    }

    /** What has been paid against particular debts: debt id to amount. */
    public Map<Long, BigDecimal> paidOn(long customerId) throws SQLException {
        try (Connection c = database.getConnection()) {
            return paidOn(c, customerId);
        }
    }

    private Map<Long, BigDecimal> paidOn(Connection c, long customerId) throws SQLException {
        Map<Long, BigDecimal> result = new HashMap<>();
        for (DebtPayment payment : payments.findByCustomer(c, customerId)) {
            if (payment.status() == PaymentStatus.ACTIVE && payment.debtId() != null) {
                result.merge(payment.debtId(), payment.amount(), BigDecimal::add);
            }
        }
        return result;
    }

    /**
     * Money received from a customer, against one invoice's debt or, with a null debtId, against the
     * total balance. Never more than is owed: there is no customer credit.
     */
    public void collect(long customerId, Long debtId, BigDecimal amount, PaymentMethod method, Long accountId,
                        String notes) throws SQLException {
        if (amount.signum() <= 0 || amount.compareTo(MAX_AMOUNT) > 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new BusinessException("مبلغ الدفعة غير صحيح.");
        }
        if (method == PaymentMethod.ELECTRONIC && accountId == null) {
            throw new BusinessException("اختر الحساب الذي وصل إليه المبلغ.");
        }
        database.inTransaction(c -> {
            BigDecimal owed = customers.balance(c, customerId);
            if (debtId != null) {
                Debt debt = debts.findById(c, debtId)
                        .filter(found -> found.status() == RecordStatus.ACTIVE && found.customerId() == customerId
                                && found.invoiceId() != null)
                        .orElseThrow(() -> new BusinessException("دين الفاتورة غير موجود."));
                owed = owed.min(debt.amount().subtract(
                        paidOn(c, customerId).getOrDefault(debtId, BigDecimal.ZERO)));
            }
            if (amount.compareTo(owed) > 0) {
                throw new BusinessException("المبلغ أكبر من المطلوب (" + DbValues.formatPrice(
                        owed.max(BigDecimal.ZERO)) + " شيكل).");
            }
            payments.insert(c, new DebtPayment(0, customerId, debtId, amount, method,
                    method == PaymentMethod.ELECTRONIC ? accountId : null,
                    LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS), null, clean(notes), PaymentStatus.ACTIVE));
            return null;
        });
    }

    /**
     * One line of a statement. debit raises what is owed (a debt, or money returned), credit lowers
     * it (a payment). A corrected payment is listed but counts for nothing. paymentId is set only
     * on payments.
     */
    public record Movement(LocalDateTime dateTime, String type, String details, BigDecimal debit,
                           BigDecimal credit, BigDecimal before, BigDecimal after, Long paymentId,
                           boolean corrected, Long invoiceId) {
    }

    /** The customer's active debts, payments and returned money, oldest first, with running balance. */
    public List<Movement> statement(long customerId) throws SQLException {
        try (Connection c = database.getConnection()) {
            Map<Long, String> accountNames = new HashMap<>();
            accounts.findAll(c).forEach(a -> accountNames.put(a.id(), a.owner() + " - " + a.name()));
            Map<Long, Debt> byId = new HashMap<>();
            List<Movement> rows = new ArrayList<>();
            BigDecimal none = BigDecimal.ZERO;
            for (Debt debt : debts.findByCustomer(c, customerId)) {
                byId.put(debt.id(), debt);
                if (debt.status() == RecordStatus.ACTIVE) {
                    rows.add(new Movement(debt.dateTime(), debt.invoiceId() == null ? "دين مباشر" : "دين فاتورة",
                            debt.description() == null ? "" : debt.description(), debt.amount(), none,
                            none, none, null, false, debt.invoiceId()));
                }
            }
            for (DebtPayment p : payments.findByCustomer(c, customerId)) {
                Debt target = p.debtId() == null ? null : byId.get(p.debtId());
                String details = method(p.method(), p.accountId(), accountNames)
                        + (target == null ? "" : "، على " + target.description())
                        + (p.notes() == null ? "" : "، " + p.notes());
                boolean corrected = p.status() == PaymentStatus.CORRECTED;
                rows.add(new Movement(p.dateTime(), corrected ? "دفعة ملغاة (خطأ)" : "دفعة", details, none,
                        p.amount(), none, none, p.id(), corrected, null));
            }
            for (Refund r : refunds.findByCustomer(c, customerId)) {
                if (r.sourceType() == RefundSource.DEBT) {
                    rows.add(new Movement(r.dateTime(), "إرجاع للزبون",
                            method(r.method(), r.accountId(), accountNames), r.amount(), none,
                            none, none, null, false, null));
                }
            }
            // Stable: at the same second a debt stays ahead of the payment made on it.
            rows.sort(Comparator.comparing(Movement::dateTime));
            BigDecimal balance = new BigDecimal("0.00");
            List<Movement> result = new ArrayList<>();
            for (Movement m : rows) {
                BigDecimal after = m.corrected() ? balance : balance.add(m.debit()).subtract(m.credit());
                result.add(new Movement(m.dateTime(), m.type(), m.details(), m.debit(), m.credit(),
                        balance, after, m.paymentId(), m.corrected(), m.invoiceId()));
                balance = after;
            }
            return result;
        }
    }

    /**
     * For a payment typed in although no money was received. It stays on record, marked, and the
     * amount is owed again. Nothing is refunded.
     */
    public void correctPayment(long paymentId) throws SQLException {
        database.inTransaction(c -> {
            DebtPayment payment = payments.findById(c, paymentId)
                    .filter(found -> found.status() == PaymentStatus.ACTIVE)
                    .orElseThrow(() -> new BusinessException("هذه الدفعة غير موجودة أو مصححة من قبل."));
            history.insert(c, new History(0, "debt_payment", paymentId, HistoryAction.CORRECT,
                    payment.toString(), null, LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)));
            payments.setStatus(c, paymentId, PaymentStatus.CORRECTED);
            return null;
        });
    }

    private static String method(PaymentMethod method, Long accountId, Map<Long, String> accountNames) {
        return method == PaymentMethod.CASH ? "نقدي" : "إلكتروني: " + accountNames.get(accountId);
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

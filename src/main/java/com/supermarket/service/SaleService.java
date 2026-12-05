package com.supermarket.service;

import com.supermarket.dao.AccountDao;
import com.supermarket.dao.CustomerDao;
import com.supermarket.dao.DebtDao;
import com.supermarket.dao.DebtPaymentDao;
import com.supermarket.dao.HistoryDao;
import com.supermarket.dao.InvoiceCostDao;
import com.supermarket.dao.InvoiceDao;
import com.supermarket.dao.InvoicePaymentDao;
import com.supermarket.dao.InvoicePendingDao;
import com.supermarket.dao.ProductDao;
import com.supermarket.dao.RefundDao;
import com.supermarket.database.DatabaseManager;
import com.supermarket.model.Account;
import com.supermarket.model.Customer;
import com.supermarket.model.Debt;
import com.supermarket.model.History;
import com.supermarket.model.HistoryAction;
import com.supermarket.model.Invoice;
import com.supermarket.model.InvoiceLine;
import com.supermarket.model.InvoicePayment;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.PaymentStatus;
import com.supermarket.model.Product;
import com.supermarket.model.RecordStatus;
import com.supermarket.model.Refund;
import com.supermarket.model.RefundSource;
import com.supermarket.util.DbValues;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

public class SaleService {

    private final DatabaseManager database;
    private final InvoiceDao invoices = new InvoiceDao();
    private final InvoicePaymentDao payments = new InvoicePaymentDao();
    private final InvoicePendingDao pending = new InvoicePendingDao();
    private final ProductDao products = new ProductDao();
    private final AccountDao accounts = new AccountDao();
    private final CustomerDao customers = new CustomerDao();
    private final DebtDao debts = new DebtDao();
    private final DebtPaymentDao debtPayments = new DebtPaymentDao();
    private final RefundDao refunds = new RefundDao();
    private final InvoiceCostDao costs = new InvoiceCostDao();
    private final HistoryDao history = new HistoryDao();

    /** A saved invoice opened for editing. "held" is what was received for it, minus refunds. */
    public record Editable(Invoice invoice, Customer customer, BigDecimal held) {
    }

    /** What a printed receipt shows. The customer is null for a walk-in. */
    public record Receipt(Invoice invoice, Customer customer) {
    }

    private final CustomerService customerService;

    public SaleService(DatabaseManager database) {
        this.database = database;
        this.customerService = new CustomerService(database);
    }

    public List<Account> accounts() throws SQLException {
        try (Connection c = database.getConnection()) {
            return accounts.findAll(c);
        }
    }

    /** Returns the new account's id. */
    public long addAccount(String name, String owner) throws SQLException {
        String accountName = name.strip();
        String accountOwner = owner.strip();
        if (accountName.isEmpty() || accountOwner.isEmpty()) {
            throw new BusinessException("اكتب اسم الحساب واسم صاحبه.");
        }
        return database.inTransaction(c -> {
            boolean taken = accounts.findAll(c).stream()
                    .anyMatch(a -> a.name().equals(accountName) && a.owner().equals(accountOwner));
            if (taken) {
                throw new BusinessException("هذا الحساب موجود.");
            }
            return accounts.insert(c, new Account(0, accountName, accountOwner, null));
        });
    }

    public List<Customer> searchCustomers(String text) throws SQLException {
        return customerService.search(text);
    }

    public Customer addCustomer(String name, String phone) throws SQLException {
        return customerService.add(name, phone, "");
    }

    /**
     * What the cashier should hear about before the sale goes through: more than the stock, or a
     * price under cost. Neither blocks it. editingId is the completed invoice being edited, whose
     * own quantities have already left the stock, or null.
     */
    public List<String> warnings(List<InvoiceLine> lines, Long editingId) throws SQLException {
        try (Connection c = database.getConnection()) {
            Map<Long, BigDecimal> already = editingId == null ? Map.of()
                    : invoices.findById(c, editingId).map(Invoice::lines).orElse(List.of()).stream()
                            .collect(Collectors.toMap(InvoiceLine::productId, InvoiceLine::quantity, BigDecimal::add));
            List<String> result = new ArrayList<>();
            for (InvoiceLine line : lines) {
                Product product = products.findById(c, line.productId()).orElse(null);
                if (product == null) {
                    continue;
                }
                BigDecimal available = product.quantity()
                        .add(already.getOrDefault(line.productId(), BigDecimal.ZERO));
                if (line.quantity().compareTo(available) > 0) {
                    result.add("الكمية أكبر من المخزون: " + line.productName() + " (المتوفر "
                            + DbValues.formatQuantity(available) + ")");
                }
                if (line.unitPrice().compareTo(product.purchasePrice()) < 0) {
                    result.add("سعر البيع أقل من سعر الشراء: " + line.productName() + " (الشراء "
                            + DbValues.formatPrice(product.purchasePrice()) + ")");
                }
            }
            return result;
        }
    }

    /**
     * Saves a sale: invoice, lines, payments, debt and stock, all or nothing.
     * What is not paid becomes the customer's debt.
     * Returns the invoice number.
     */
    public long save(List<InvoiceLine> lines, BigDecimal cash, BigDecimal electronic, Long accountId,
                     Long customerId) throws SQLException {
        if (lines.isEmpty()) {
            throw new BusinessException("الفاتورة فارغة.");
        }
        BigDecimal total = lines.stream().map(InvoiceLine::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = cash.add(electronic);
        BigDecimal remaining = total.subtract(paid);
        if (cash.signum() < 0 || electronic.signum() < 0 || remaining.signum() < 0) {
            throw new BusinessException("المبلغ المدفوع أكبر من إجمالي الفاتورة أو غير صحيح.");
        }
        if (remaining.signum() > 0 && customerId == null) {
            throw new BusinessException("اختر الزبون لتسجيل الباقي ديناً عليه.");
        }
        if (electronic.signum() > 0 && accountId == null) {
            throw new BusinessException("اختر الحساب الذي وصل إليه التحويل.");
        }
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        return database.inTransaction(c -> {
            long number = invoices.nextNumber(c);
            long invoiceId = invoices.insert(c, new Invoice(0, number, now, customerId, total, paid,
                    remaining, RecordStatus.ACTIVE, null, List.of(), List.of()));
            addLines(c, invoiceId, lines);
            recordCosts(c, invoiceId, List.of(), lines);
            pay(c, invoiceId, cash, PaymentMethod.CASH, null, now);
            pay(c, invoiceId, electronic, PaymentMethod.ELECTRONIC, accountId, now);
            if (remaining.signum() > 0) {
                debts.insert(c, new Debt(0, customerId, invoiceId, remaining, now, "فاتورة رقم " + number,
                        RecordStatus.ACTIVE));
            }
            return number;
        });
    }

    public Receipt receipt(long invoiceNumber) throws SQLException {
        try (Connection c = database.getConnection()) {
            Invoice invoice = invoices.findByNumber(c, invoiceNumber)
                    .orElseThrow(() -> new BusinessException("الفاتورة غير موجودة."));
            Customer customer = invoice.customerId() == null ? null
                    : customers.findById(c, invoice.customerId()).orElse(null);
            return new Receipt(invoice, customer);
        }
    }

    /** Same as receipt() but looks up by the primary-key id rather than the invoice number. */
    public Receipt receiptById(long invoiceId) throws SQLException {
        try (Connection c = database.getConnection()) {
            Invoice invoice = invoices.findById(c, invoiceId)
                    .orElseThrow(() -> new BusinessException("الفاتورة غير موجودة."));
            Customer customer = invoice.customerId() == null ? null
                    : customers.findById(c, invoice.customerId()).orElse(null);
            return new Receipt(invoice, customer);
        }
    }

    /** True if the invoice exists and is currently marked pending (not counted as a sale). */
    public boolean isPending(long invoiceId) throws SQLException {
        try (Connection c = database.getConnection()) {
            return pending.isPending(c, invoiceId);
        }
    }

    /** Money received for an invoice, less what was given back on it. */
    public BigDecimal deposit(long invoiceId) throws SQLException {
        try (Connection c = database.getConnection()) {
            return held(c, activeInvoice(c, invoiceId));
        }
    }

    /**
     * Saves a new pending invoice: lines, payments and header, but no stock change and no debt.
     * Pending means the sale isn't counted; money paid is held as a deposit.
     */
    public long hold(List<InvoiceLine> lines, BigDecimal cash, BigDecimal electronic, Long accountId,
                     Long customerId) throws SQLException {
        if (lines.isEmpty()) {
            throw new BusinessException("الفاتورة فارغة.");
        }
        BigDecimal total = lines.stream().map(InvoiceLine::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = cash.add(electronic);
        if (cash.signum() < 0 || electronic.signum() < 0 || paid.compareTo(total) > 0) {
            throw new BusinessException("المبلغ المدفوع غير صحيح.");
        }
        if (electronic.signum() > 0 && accountId == null) {
            throw new BusinessException("اختر الحساب الذي وصل إليه التحويل.");
        }
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        return database.inTransaction(c -> {
            long number = invoices.nextNumber(c);
            // A pending invoice's header reads paid = total, remaining = 0; the real deposit is the
            // sum of its payment rows. This keeps the "no debt" invariant without needing a customer.
            long invoiceId = invoices.insert(c, new Invoice(0, number, now, customerId, total, total,
                    BigDecimal.ZERO, RecordStatus.ACTIVE, null, List.of(), List.of()));
            for (InvoiceLine line : lines) {
                invoices.insertLine(c, invoiceId, line);
            }
            recordCosts(c, invoiceId, List.of(), lines);
            pay(c, invoiceId, cash, PaymentMethod.CASH, null, now);
            pay(c, invoiceId, electronic, PaymentMethod.ELECTRONIC, accountId, now);
            pending.markPending(c, invoiceId, now);
            return number;
        });
    }

    /**
     * Replaces lines and payments on an existing pending invoice, then marks it completed: stock
     * is deducted and any unpaid remainder becomes the customer's debt. Fails if the invoice is not
     * pending.
     */
    public void completeFromPending(long invoiceId, List<InvoiceLine> lines, BigDecimal cash,
                                    BigDecimal electronic, Long accountId, Long customerId)
            throws SQLException {
        applyToPending(invoiceId, lines, cash, electronic, accountId, customerId, false);
    }

    /** Replaces lines and payments on an existing pending invoice, keeping it pending. */
    public void updatePending(long invoiceId, List<InvoiceLine> lines, BigDecimal cash,
                              BigDecimal electronic, Long accountId, Long customerId) throws SQLException {
        applyToPending(invoiceId, lines, cash, electronic, accountId, customerId, true);
    }

    private void applyToPending(long invoiceId, List<InvoiceLine> lines, BigDecimal cash,
                                BigDecimal electronic, Long accountId, Long customerId,
                                boolean stayPending) throws SQLException {
        if (lines.isEmpty()) {
            throw new BusinessException("الفاتورة فارغة.");
        }
        if (cash.signum() < 0 || electronic.signum() < 0) {
            throw new BusinessException("المبلغ غير صحيح.");
        }
        if (electronic.signum() > 0 && accountId == null) {
            throw new BusinessException("اختر الحساب الذي وصل إليه التحويل.");
        }
        BigDecimal total = lines.stream().map(InvoiceLine::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        database.inTransaction(c -> {
            Invoice old = activeInvoice(c, invoiceId);
            if (!pending.isPending(c, invoiceId)) {
                throw new BusinessException("هذه الفاتورة ليست معلقة.");
            }
            BigDecimal heldSoFar = held(c, old);
            BigDecimal actualPaid = heldSoFar.add(cash).add(electronic);
            if (actualPaid.compareTo(total) > 0) {
                throw new BusinessException("المبلغ المقبوض أكبر من إجمالي الفاتورة.");
            }
            BigDecimal realRemaining = total.subtract(actualPaid);
            if (!stayPending && realRemaining.signum() > 0 && customerId == null) {
                throw new BusinessException("اختر الزبون لتسجيل الباقي ديناً عليه.");
            }
            history.insert(c, new History(0, "invoice", invoiceId, HistoryAction.EDIT, old.toString(), null, now));
            invoices.deleteLines(c, invoiceId);
            for (InvoiceLine line : lines) {
                invoices.insertLine(c, invoiceId, line);
            }
            recordCosts(c, invoiceId, old.lines(), lines);
            // Pending header reads paid=total, remaining=0 so the schema's no-debt-without-customer check
            // is satisfied; the real deposit lives in the payment rows.
            BigDecimal headerPaid = stayPending ? total : actualPaid;
            BigDecimal headerRemaining = stayPending ? BigDecimal.ZERO : realRemaining;
            invoices.update(c, new Invoice(invoiceId, old.invoiceNumber(), old.dateTime(), customerId, total,
                    headerPaid, headerRemaining, old.status(), old.notes(), List.of(), List.of()));
            pay(c, invoiceId, cash, PaymentMethod.CASH, null, now);
            pay(c, invoiceId, electronic, PaymentMethod.ELECTRONIC, accountId, now);
            if (stayPending) {
                return null;
            }
            // Completing: deduct stock and record debt.
            for (InvoiceLine line : lines) {
                if (products.findById(c, line.productId()).isEmpty()) {
                    throw new BusinessException("المنتج \"" + line.productName() + "\" لم يعد موجوداً.");
                }
                products.adjustQuantity(c, line.productId(), line.quantity().negate());
            }
            if (realRemaining.signum() > 0) {
                debts.insert(c, new Debt(0, customerId, invoiceId, realRemaining, now,
                        "فاتورة رقم " + old.invoiceNumber(), RecordStatus.ACTIVE));
            }
            pending.unmark(c, invoiceId);
            return null;
        });
    }

    /**
     * Flips a completed invoice to pending: products return to stock and any unpaid amount leaves
     * the customer's debts. Money already paid stays recorded, now held as a deposit.
     */
    public void toPending(long invoiceId, DebtService.RefundBy refundBy) throws SQLException {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        database.inTransaction(c -> {
            Invoice old = activeInvoice(c, invoiceId);
            if (pending.isPending(c, invoiceId)) {
                throw new BusinessException("الفاتورة معلقة من قبل.");
            }
            history.insert(c, new History(0, "invoice", invoiceId, HistoryAction.EDIT,
                    "state=completed", "state=pending", now));
            for (InvoiceLine line : old.lines()) {
                products.adjustQuantity(c, line.productId(), line.quantity());
            }
            Debt debt = debts.findActiveByInvoice(c, invoiceId).orElse(null);
            if (debt != null) {
                debts.setStatus(c, debt.id(), RecordStatus.CANCELLED);
                customerService.giveBackExcess(c, debt.customerId(), debt.id(), refundBy, now);
            }
            // Flip header to the "pending" shape: paid = total, remaining = 0 (real deposit stays in payment rows).
            invoices.update(c, new Invoice(invoiceId, old.invoiceNumber(), old.dateTime(), old.customerId(),
                    old.total(), old.total(), BigDecimal.ZERO, old.status(), old.notes(), List.of(), List.of()));
            pending.markPending(c, invoiceId, now);
            return null;
        });
    }

    /**
     * Flips a pending invoice to completed: stock is deducted and any unpaid remainder becomes the
     * customer's debt.
     */
    public void toCompleted(long invoiceId) throws SQLException {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        database.inTransaction(c -> {
            Invoice old = activeInvoice(c, invoiceId);
            if (!pending.isPending(c, invoiceId)) {
                throw new BusinessException("الفاتورة ليست معلقة.");
            }
            // The real deposit is in the payment rows; the header had paid=total, remaining=0 while pending.
            BigDecimal actualPaid = held(c, old);
            BigDecimal realRemaining = old.total().subtract(actualPaid);
            if (realRemaining.signum() > 0 && old.customerId() == null) {
                throw new BusinessException("أضف الزبون أولاً لتسجيل الباقي ديناً عليه.");
            }
            history.insert(c, new History(0, "invoice", invoiceId, HistoryAction.EDIT,
                    "state=pending", "state=completed", now));
            for (InvoiceLine line : old.lines()) {
                if (products.findById(c, line.productId()).isEmpty()) {
                    throw new BusinessException("المنتج \"" + line.productName() + "\" لم يعد موجوداً.");
                }
                products.adjustQuantity(c, line.productId(), line.quantity().negate());
            }
            invoices.update(c, new Invoice(invoiceId, old.invoiceNumber(), old.dateTime(), old.customerId(),
                    old.total(), actualPaid, realRemaining, old.status(), old.notes(), List.of(), List.of()));
            if (realRemaining.signum() > 0) {
                debts.insert(c, new Debt(0, old.customerId(), invoiceId, realRemaining, now,
                        "فاتورة رقم " + old.invoiceNumber(), RecordStatus.ACTIVE));
            }
            pending.unmark(c, invoiceId);
            return null;
        });
    }

    /** Deletes a pending invoice entirely: payments and lines are removed. Money paid must be returned first. */
    public void discardPending(long invoiceId, PaymentMethod refundMethod, Long accountId) throws SQLException {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        database.inTransaction(c -> {
            Invoice old = activeInvoice(c, invoiceId);
            if (!pending.isPending(c, invoiceId)) {
                throw new BusinessException("الفاتورة ليست معلقة.");
            }
            BigDecimal refund = held(c, old);
            if (refund.signum() > 0 && refundMethod == null) {
                throw new BusinessException("حدد طريقة إرجاع المبلغ المحجوز.");
            }
            if (refund.signum() > 0 && refundMethod == PaymentMethod.ELECTRONIC && accountId == null) {
                throw new BusinessException("اختر الحساب الذي خرج منه المبلغ.");
            }
            history.insert(c, new History(0, "invoice", invoiceId, HistoryAction.DELETE, old.toString(), null, now));
            if (refund.signum() > 0) {
                refunds.insert(c, new Refund(0, RefundSource.INVOICE, invoiceId, old.customerId(), refund,
                        refundMethod, refundMethod == PaymentMethod.ELECTRONIC ? accountId : null, now, null,
                        "إلغاء فاتورة معلقة رقم " + old.invoiceNumber()));
            }
            pending.unmark(c, invoiceId);
            invoices.setStatus(c, invoiceId, RecordStatus.DELETED);
            return null;
        });
    }

    public Editable openForEdit(long invoiceId) throws SQLException {
        try (Connection c = database.getConnection()) {
            Invoice invoice = activeInvoice(c, invoiceId);
            Customer customer = invoice.customerId() == null ? null
                    : customers.findById(c, invoice.customerId()).orElse(null);
            return new Editable(invoice, customer, held(c, invoice));
        }
    }

    /**
     * Replaces an invoice's contents, all or nothing. If the new total is below what was received,
     * cash/electronic is the refund given back. Otherwise it is money received now, and what is
     * still unpaid becomes the customer's debt. newAccounts moves earlier electronic payments
     * (payment id to account id) to the account the money really went to.
     */
    public void edit(long invoiceId, List<InvoiceLine> lines, BigDecimal cash, BigDecimal electronic,
                     Long accountId, Long customerId, Map<Long, Long> newAccounts) throws SQLException {
        edit(invoiceId, lines, cash, electronic, accountId, customerId, newAccounts, null);
    }

    /** debtRefund says how to return debt payments that the new invoice no longer covers. */
    public void edit(long invoiceId, List<InvoiceLine> lines, BigDecimal cash, BigDecimal electronic,
                     Long accountId, Long customerId, Map<Long, Long> newAccounts,
                     DebtService.RefundBy debtRefund) throws SQLException {
        if (lines.isEmpty()) {
            throw new BusinessException("الفاتورة فارغة.");
        }
        if (cash.signum() < 0 || electronic.signum() < 0) {
            throw new BusinessException("المبلغ غير صحيح.");
        }
        if (electronic.signum() > 0 && accountId == null) {
            throw new BusinessException("اختر الحساب.");
        }
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        database.inTransaction(c -> {
            Invoice old = activeInvoice(c, invoiceId);
            if (pending.isPending(c, invoiceId)) {
                throw new BusinessException("الفاتورة معلقة. استخدم متابعة الشراء.");
            }
            BigDecimal total = lines.stream().map(InvoiceLine::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal held = held(c, old);
            BigDecimal moved = cash.add(electronic);
            BigDecimal refund = held.subtract(total).max(BigDecimal.ZERO);
            BigDecimal paid;
            if (refund.signum() > 0) {
                // One refund has one method.
                if (moved.compareTo(refund) != 0 || cash.signum() > 0 && electronic.signum() > 0) {
                    throw new BusinessException("المبلغ المرجع يجب أن يساوي الفرق، نقدياً أو إلكترونياً.");
                }
                paid = total;
            } else {
                paid = held.add(moved);
                if (paid.compareTo(total) > 0) {
                    throw new BusinessException("المبلغ المقبوض أكبر من المطلوب.");
                }
            }
            BigDecimal remaining = total.subtract(paid);
            if (remaining.signum() > 0 && customerId == null) {
                throw new BusinessException("اختر الزبون لتسجيل الباقي ديناً عليه.");
            }

            history.insert(c, new History(0, "invoice", invoiceId, HistoryAction.EDIT, old.toString(), null, now));
            for (InvoicePayment payment : old.payments()) {
                Long account = newAccounts.get(payment.id());
                if (account != null && payment.method() == PaymentMethod.ELECTRONIC) {
                    payments.setAccount(c, payment.id(), account);
                }
            }
            for (InvoiceLine line : old.lines()) {
                products.adjustQuantity(c, line.productId(), line.quantity());
            }
            invoices.deleteLines(c, invoiceId);
            addLines(c, invoiceId, lines);
            recordCosts(c, invoiceId, old.lines(), lines);
            invoices.update(c, new Invoice(invoiceId, old.invoiceNumber(), old.dateTime(), customerId, total, paid,
                    remaining, old.status(), old.notes(), List.of(), List.of()));

            if (refund.signum() > 0) {
                PaymentMethod how = cash.signum() > 0 ? PaymentMethod.CASH : PaymentMethod.ELECTRONIC;
                refunds.insert(c, new Refund(0, RefundSource.INVOICE, invoiceId, customerId, refund, how,
                        how == PaymentMethod.ELECTRONIC ? accountId : null, now, null,
                        "تعديل فاتورة رقم " + old.invoiceNumber()));
            } else {
                pay(c, invoiceId, cash, PaymentMethod.CASH, null, now);
                pay(c, invoiceId, electronic, PaymentMethod.ELECTRONIC, accountId, now);
            }
            Debt before = debts.findActiveByInvoice(c, invoiceId).orElse(null);
            if (before != null && !Objects.equals(customerId, before.customerId())
                    && paymentsOn(c, before)) {
                throw new BusinessException("لا يمكن تغيير الزبون بعد تحصيل دفعة على هذه الفاتورة.");
            }
            updateDebt(c, old, customerId, remaining, now);
            if (before != null) {
                customerService.giveBackExcess(c, before.customerId(), before.id(), debtRefund, now);
            }
            return null;
        });
    }

    /**
     * Cancels or deletes an invoice, all or nothing: stock returns, its debt is removed and the money
     * received for it is recorded as refunded. The invoice and its payments are kept.
     * refundMethod is ignored when nothing was received.
     */
    public void close(long invoiceId, RecordStatus status, PaymentMethod refundMethod, Long accountId)
            throws SQLException {
        if (status == RecordStatus.ACTIVE) {
            throw new IllegalArgumentException("close needs CANCELLED or DELETED");
        }
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        database.inTransaction(c -> {
            Invoice old = activeInvoice(c, invoiceId);
            BigDecimal refund = held(c, old);
            if (refund.signum() > 0 && refundMethod == PaymentMethod.ELECTRONIC && accountId == null) {
                throw new BusinessException("اختر الحساب الذي خرج منه المبلغ.");
            }
            history.insert(c, new History(0, "invoice", invoiceId,
                    status == RecordStatus.CANCELLED ? HistoryAction.CANCEL : HistoryAction.DELETE,
                    old.toString(), null, now));
            if (pending.isPending(c, invoiceId)) {
                pending.unmark(c, invoiceId);
            } else {
                for (InvoiceLine line : old.lines()) {
                    products.adjustQuantity(c, line.productId(), line.quantity());
                }
            }
            Debt debt = debts.findActiveByInvoice(c, invoiceId).orElse(null);
            if (debt != null) {
                debts.setStatus(c, debt.id(), status);
                customerService.giveBackExcess(c, debt.customerId(), debt.id(),
                        new DebtService.RefundBy(refundMethod, accountId), now);
            }
            if (refund.signum() > 0) {
                refunds.insert(c, new Refund(0, RefundSource.INVOICE, invoiceId, old.customerId(), refund,
                        refundMethod, refundMethod == PaymentMethod.ELECTRONIC ? accountId : null, now, null,
                        (status == RecordStatus.CANCELLED ? "إلغاء" : "حذف") + " فاتورة رقم " + old.invoiceNumber()));
            }
            invoices.setStatus(c, invoiceId, status);
            return null;
        });
    }

    /**
     * Money to return because of debt payments, if the invoice's debt were to become newRemaining
     * for customerId (zero and the same customer for a cancel).
     */
    public BigDecimal excessAfter(long invoiceId, Long customerId, BigDecimal newRemaining) throws SQLException {
        try (Connection c = database.getConnection()) {
            Debt debt = debts.findActiveByInvoice(c, invoiceId).orElse(null);
            if (debt == null) {
                return BigDecimal.ZERO;
            }
            BigDecimal balance = customerService.balance(c, debt.customerId()).subtract(debt.amount());
            if (Objects.equals(customerId, debt.customerId())) {
                balance = balance.add(newRemaining);
            }
            return balance.negate().max(BigDecimal.ZERO);
        }
    }

    private Invoice activeInvoice(Connection c, long invoiceId) throws SQLException {
        Invoice invoice = invoices.findById(c, invoiceId)
                .orElseThrow(() -> new BusinessException("الفاتورة غير موجودة."));
        if (invoice.status() != RecordStatus.ACTIVE) {
            throw new BusinessException("هذه الفاتورة ملغاة أو محذوفة.");
        }
        return invoice;
    }

    private BigDecimal held(Connection c, Invoice invoice) throws SQLException {
        BigDecimal received = invoice.payments().stream()
                .filter(p -> p.status() == PaymentStatus.ACTIVE)
                .map(InvoicePayment::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal returned = refunds.findBySource(c, RefundSource.INVOICE, invoice.id()).stream()
                .map(Refund::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return received.subtract(returned);
    }

    private boolean paymentsOn(Connection c, Debt debt) throws SQLException {
        return debtPayments.findByCustomer(c, debt.customerId()).stream()
                .anyMatch(p -> p.status() == PaymentStatus.ACTIVE && Objects.equals(p.debtId(), debt.id()));
    }

    private void updateDebt(Connection c, Invoice old, Long customerId, BigDecimal remaining, LocalDateTime now)
            throws SQLException {
        Debt debt = debts.findActiveByInvoice(c, old.id()).orElse(null);
        if (remaining.signum() == 0) {
            if (debt != null) {
                debts.setStatus(c, debt.id(), RecordStatus.CANCELLED);
            }
        } else if (debt == null) {
            debts.insert(c, new Debt(0, customerId, old.id(), remaining, now,
                    "فاتورة رقم " + old.invoiceNumber(), RecordStatus.ACTIVE));
        } else {
            debts.update(c, new Debt(debt.id(), customerId, old.id(), remaining, debt.dateTime(),
                    debt.description(), debt.status()));
        }
    }

    private void addLines(Connection c, long invoiceId, List<InvoiceLine> lines) throws SQLException {
        for (InvoiceLine line : lines) {
            if (products.findById(c, line.productId()).isEmpty()) {
                throw new BusinessException("المنتج \"" + line.productName() + "\" لم يعد موجوداً.");
            }
            invoices.insertLine(c, invoiceId, line);
            products.adjustQuantity(c, line.productId(), line.quantity().negate());
        }
    }

    private void pay(Connection c, long invoiceId, BigDecimal amount, PaymentMethod method, Long accountId,
                     LocalDateTime when) throws SQLException {
        if (amount.signum() > 0) {
            payments.insert(c, new InvoicePayment(0, invoiceId, amount, method, accountId, when,
                    null, null, PaymentStatus.ACTIVE));
        }
    }

    /**
     * Records today's purchase price for products that are new to the invoice. Products it already
     * had keep their cost, and old invoices without one stay marked approximate.
     */
    private void recordCosts(Connection c, long invoiceId, List<InvoiceLine> before, List<InvoiceLine> lines)
            throws SQLException {
        Set<Long> already = before.stream().map(InvoiceLine::productId).collect(Collectors.toSet());
        costs.keepOnly(c, invoiceId, lines.stream().map(InvoiceLine::productId).toList());
        for (InvoiceLine line : lines) {
            if (already.contains(line.productId())) {
                continue;
            }
            Product product = products.findById(c, line.productId()).orElse(null);
            if (product != null) {
                costs.insertIfAbsent(c, invoiceId, line.productId(), product.purchasePrice());
            }
        }
    }
}
